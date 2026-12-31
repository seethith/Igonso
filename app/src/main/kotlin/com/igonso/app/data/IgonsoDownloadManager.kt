package com.igonso.app.data

import android.graphics.BitmapFactory
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.igonso.app.data.store.AtomicJsonFileStore
import com.igonso.app.data.store.DownloadGalleryTaskDto
import com.igonso.app.data.store.OfflineGalleryDetailDto
import com.igonso.app.data.store.StoreEnvelope
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.pipeline.EhBackgroundPreempted
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhQuotaExceededException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class DownloadStatus(val label: String) {
    QUEUED("排队中"),
    DOWNLOADING("下载中"),
    PAUSED("已暂停"),
    COMPLETED("已完成"),
    FAILED("部分失败"),
}

data class DownloadGalleryTask(
    val gid: Long,
    val token: String,
    val title: String,
    val coverUrl: String,
    val categoryName: String = EhCategory.MISC.name,
    val rating: Float = 0f,
    val language: String = "",
    val totalPages: Int = 0,
    val downloadedPages: Int = 0,
    val failedPages: Int = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val lastError: String = "",
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val progress: Float
        get() = if (totalPages > 0) (downloadedPages.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f) else 0f

    fun toSummary(): GallerySummary = GallerySummary(
        gid = gid,
        token = token,
        title = title,
        coverUrl = coverUrl,
        category = runCatching { EhCategory.valueOf(categoryName) }.getOrDefault(EhCategory.MISC),
        pages = totalPages,
        rating = rating,
        language = language,
    )
}

/**
 * High-efficiency full-gallery offline download manager:
 * - Bounded 2-worker Channel pool (no 500-coroutine fanout) + low-priority `downloadPageLowPriority()`
 * - Gracefully backs off on `EhBackgroundPreempted` instead of counting as failure
 * - Validates image headers on completion & supports corrupted-page self-healing
 * - Persists `detail.json` per gallery so DetailScreen opens seamlessly offline
 * - Zero-compression `.cbz` streaming with progress callbacks & empty-archive guard
 */
class IgonsoDownloadManager(
    private val rootDir: File,
    private val apiClient: EhApiClient,
    private val pipeline: EhReaderPipeline,
    private val onCorruptCachedPage: ((gid: Long, pageIndex: Int) -> Unit)? = null,
    private val onActiveDownloadsStarted: (() -> Unit)? = null,
) {
    private val legacyGson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val indexFile = File(rootDir, "index.json")
    private val indexStore = AtomicJsonFileStore(
        targetFile = indexFile,
        serializer = StoreEnvelope.serializer(ListSerializer(DownloadGalleryTaskDto.serializer())),
    )
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val galleryConcurrencySemaphore = Semaphore(MAX_CONCURRENT_GALLERIES)
    private val taskOpLocks = Array(32) { Mutex() }
    private val persistLock = Any()
    private var pendingPersistJob: Job? = null
    private val initDeferred = CompletableDeferred<Unit>()
    private val cachedDiskBytes = AtomicLong(0L)

    private val _tasks = MutableStateFlow<List<DownloadGalleryTask>>(emptyList())
    val tasks: StateFlow<List<DownloadGalleryTask>> = _tasks.asStateFlow()

    init {
        rootDir.mkdirs()
        // Prevent Android MediaStore from scanning offline manga pages into system Photos/Gallery
        runCatching {
            val nomedia = File(rootDir, ".nomedia")
            if (!nomedia.exists()) nomedia.createNewFile()
        }
        scope.launch {
            try {
                loadPersistedIndex()
                cachedDiskBytes.set(computeDiskBytesSlow())
            } finally {
                initDeferred.complete(Unit)
            }
        }
    }

    suspend fun awaitInitialized() {
        initDeferred.await()
    }

    private fun taskLockFor(gid: Long): Mutex =
        taskOpLocks[(gid.hashCode() and 0x7FFFFFFF) % taskOpLocks.size]

    fun taskFor(gid: Long): DownloadGalleryTask? = _tasks.value.firstOrNull { it.gid == gid }

    fun getDownloadedPageFile(gid: Long, pageIndex: Int): File? {
        val f = File(galleryDir(gid), "p_$pageIndex.img")
        return f.takeIf { it.exists() && it.length() > 64L }
    }

    fun getDownloadedCoverFile(gid: Long): File? {
        val f = File(galleryDir(gid), "cover.img")
        return f.takeIf { it.exists() && it.length() > 64L }
    }

    private fun detailStoreFor(gid: Long): AtomicJsonFileStore<StoreEnvelope<OfflineGalleryDetailDto>> =
        AtomicJsonFileStore(
            targetFile = File(galleryDir(gid), "detail.json"),
            serializer = StoreEnvelope.serializer(OfflineGalleryDetailDto.serializer()),
        )

    suspend fun loadOfflineDetail(gid: Long): GalleryDetail? = withContext(Dispatchers.IO) {
        // Primary: crash-safe AtomicJsonFileStore (checks detail.json + rolling detail.json.bak)
        detailStoreFor(gid).readOrNull()?.data?.toDomain()?.let { return@withContext it }
        // Legacy fallback: v0.5.0/v0.5.1 raw Gson detail.json
        val f = File(galleryDir(gid), "detail.json")
        if (!f.exists() || f.length() <= 16L) return@withContext null
        runCatching { legacyGson.fromJson(f.readText(), GalleryDetail::class.java) }.getOrNull()
    }

    fun markPageCorrupted(gid: Long, pageIndex: Int) {
        // Delete synchronously so immediate retries never re-read the corrupted file!
        val f = File(galleryDir(gid), "p_$pageIndex.img")
        val removedBytes = if (f.exists()) f.length().also { f.delete() } else 0L
        if (removedBytes > 0L) {
            cachedDiskBytes.updateAndGet { cur -> (cur - removedBytes).coerceAtLeast(0L) }
        }
        scope.launch {
            initDeferred.await()
            val existing = taskFor(gid) ?: return@launch
            val actual = countDownloadedPages(galleryDir(gid), existing.totalPages)
            updateTask(gid, flushImmediately = true) { cur ->
                val maxFailed = (cur.totalPages - actual).coerceAtLeast(1)
                cur.copy(
                    downloadedPages = actual,
                    failedPages = (cur.failedPages + 1).coerceIn(1, maxFailed),
                    status = if (cur.status == DownloadStatus.COMPLETED) DownloadStatus.FAILED else cur.status,
                    lastError = "P$pageIndex 离线文件损坏，可重新下载修复",
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
        }
    }

    fun enqueue(detail: GalleryDetail) {
        pipeline.seedGalleryDetail(detail)
        scope.launch {
            initDeferred.await()
            taskLockFor(detail.gid).withLock {
                val existing = taskFor(detail.gid)
                if (existing != null && existing.status == DownloadStatus.DOWNLOADING && activeJobs[detail.gid]?.isActive == true) {
                    return@withLock
                }
                val dir = galleryDir(detail.gid).apply { mkdirs() }
                persistOfflineDetailNow(detail)

                val total = detail.pages.coerceAtLeast(detail.pageTokens.size).coerceAtLeast(1)
                val alreadyHave = countDownloadedPages(dir, total)
                val initialStatus = if (alreadyHave >= total) DownloadStatus.COMPLETED else DownloadStatus.QUEUED
                val task = DownloadGalleryTask(
                    gid = detail.gid,
                    token = detail.token,
                    title = detail.titleJpn.ifBlank { detail.title },
                    coverUrl = detail.coverUrl,
                    categoryName = detail.category.name,
                    rating = detail.rating,
                    language = detail.language,
                    totalPages = total,
                    downloadedPages = alreadyHave,
                    failedPages = 0,
                    status = initialStatus,
                    lastError = "",
                    updatedAtMs = System.currentTimeMillis(),
                )
                upsertTask(task, flushImmediately = true)
                if (initialStatus != DownloadStatus.COMPLETED) {
                    startDownloadJobLocked(task)
                }
            }
        }
    }

    fun pause(gid: Long) {
        scope.launch {
            initDeferred.await()
            taskLockFor(gid).withLock {
                activeJobs.remove(gid)?.cancelAndJoin()
                updateTask(gid, flushImmediately = true) { cur ->
                    if (cur.status == DownloadStatus.COMPLETED) cur
                    else cur.copy(status = DownloadStatus.PAUSED, updatedAtMs = System.currentTimeMillis())
                }
            }
        }
    }

    fun resume(gid: Long) {
        scope.launch {
            initDeferred.await()
            taskLockFor(gid).withLock {
                val task = taskFor(gid) ?: return@withLock
                if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.COMPLETED) return@withLock
                val next = task.copy(status = DownloadStatus.QUEUED, failedPages = 0, lastError = "")
                upsertTask(next, flushImmediately = true)
                startDownloadJobLocked(next)
            }
        }
    }

    /** Pauses all currently queued or active downloads cleanly, optionally recording why (e.g. 509 / timeout). */
    fun pauseAllWithReason(reason: String) {
        scope.launch {
            initDeferred.await()
            val active = _tasks.value.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            active.forEach { t ->
                taskLockFor(t.gid).withLock {
                    activeJobs.remove(t.gid)?.cancelAndJoin()
                    updateTask(t.gid, flushImmediately = false) { cur ->
                        if (cur.status == DownloadStatus.COMPLETED) cur
                        else cur.copy(
                            status = DownloadStatus.PAUSED,
                            lastError = reason.ifBlank { cur.lastError },
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    }
                }
            }
            if (active.isNotEmpty()) persistIndexNow()
        }
    }

    /** Pauses all currently queued or active downloads cleanly. */
    fun pauseAll() {
        pauseAllWithReason("")
    }

    /** Resumes all paused or partially-failed downloads cleanly. */
    fun resumeAll() {
        scope.launch {
            initDeferred.await()
            val resumable = _tasks.value.filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
            resumable.forEach { t ->
                taskLockFor(t.gid).withLock {
                    val cur = taskFor(t.gid) ?: return@withLock
                    if (cur.status == DownloadStatus.DOWNLOADING || cur.status == DownloadStatus.COMPLETED) return@withLock
                    val next = cur.copy(status = DownloadStatus.QUEUED, failedPages = 0, lastError = "")
                    upsertTask(next, flushImmediately = false)
                    startDownloadJobLocked(next, notifyService = false)
                }
            }
            if (resumable.isNotEmpty()) {
                persistIndexNow()
                onActiveDownloadsStarted?.invoke()
            }
        }
    }

    /** Removes the gallery from state immediately and deletes its directory safely off the Main thread. */
    fun delete(gid: Long) {
        scope.launch {
            initDeferred.await()
            taskLockFor(gid).withLock {
                val running = activeJobs.remove(gid)
                _tasks.update { list -> list.filterNot { it.gid == gid } }
                running?.cancelAndJoin()
                val dir = galleryDir(gid)
                val removed = runCatching {
                    dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                }.getOrDefault(0L)
                runCatching { dir.deleteRecursively() }
                if (removed > 0L) {
                    cachedDiskBytes.updateAndGet { cur -> (cur - removed).coerceAtLeast(0L) }
                }
                persistIndexNow()
            }
        }
    }

    /** O(1) cached total offline storage size (never walks the filesystem on Main thread!). */
    fun totalDiskBytes(): Long = cachedDiskBytes.get()

    private fun computeDiskBytesSlow(): Long =
        runCatching { rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)

    /**
     * Packages all downloaded pages of a gallery into a standard `.cbz` ZIP archive using STORE
     * (no redundant DEFLATE on already-compressed JPEG/PNG/WebP/AVIF images -> ~5x faster!).
     */
    suspend fun exportToCbzStream(
        gid: Long,
        output: OutputStream,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): Int = withContext(Dispatchers.IO) {
        initDeferred.await()
        val dir = galleryDir(gid)
        val task = taskFor(gid) ?: throw IOException("未找到该离线画廊任务")
        val existingPages = (1..task.totalPages).mapNotNull { p ->
            val f = File(dir, "p_$p.img")
            if (f.exists() && f.length() > 64L) p to f else null
        }
        if (existingPages.isEmpty()) {
            throw IOException("该画廊尚无已下载的本地图片，无法导出 CBZ")
        }
        val digits = maxOf(4, task.totalPages.toString().length)
        var written = 0
        ZipOutputStream(output).use { zip ->
            zip.setLevel(Deflater.NO_COMPRESSION)
            for ((p, pageFile) in existingPages) {
                ensureActive()
                val ext = detectImageExtension(pageFile)
                val entryName = String.format(Locale.US, "%0${digits}d.%s", p, ext)
                zip.putNextEntry(ZipEntry(entryName))
                pageFile.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                written++
                onProgress?.invoke(written, existingPages.size)
            }
        }
        written
    }

    /**
     * Imports a local `.cbz` or `.zip` comic archive into the Offline Bookshelf so it can be read
     * with Igonso's full OLED hardware-accelerated / Webtoon / Double-Page / Auto-Crop reader!
     * Uses natural numeric filename sorting (`2.jpg < 10.jpg`) and Zip-bomb size/count caps.
     */
    suspend fun importLocalCbz(
        inputStream: InputStream,
        displayTitle: String,
    ): DownloadGalleryTask = withContext(Dispatchers.IO) {
        initDeferred.await()
        val cleanTitle = displayTitle
            .substringBeforeLast('.')
            .trim()
            .ifBlank { "本地漫画 ${System.currentTimeMillis() % 10_000}" }
        val localGid = LOCAL_CBZ_GID_BASE + (System.currentTimeMillis() % 1_000_000_000L)
        val dir = galleryDir(localGid).apply { mkdirs() }
        val staging = File(dir, "_import_staging").apply { mkdirs() }
        val extracted = mutableListOf<Pair<String, File>>()
        try {
            var totalExtractedBytes = 0L
            ZipInputStream(inputStream).use { zis ->
                var seq = 0
                val buf = ByteArray(16 * 1024)
                while (true) {
                    ensureActive()
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.orEmpty()
                    if (!entry.isDirectory && isSupportedArchiveImageName(name)) {
                        if (extracted.size >= MAX_IMPORT_PAGES) break
                        val outFile = File(staging, "s_${seq++}.img")
                        var entryBytes = 0L
                        var overflowed = false
                        FileOutputStream(outFile).use { out ->
                            while (true) {
                                val n = zis.read(buf)
                                if (n < 0) break
                                if (n == 0) continue
                                entryBytes += n
                                if (entryBytes > MAX_IMPORT_ENTRY_BYTES ||
                                    totalExtractedBytes + entryBytes > MAX_IMPORT_TOTAL_BYTES
                                ) {
                                    overflowed = true
                                    break
                                }
                                out.write(buf, 0, n)
                            }
                        }
                        if (!overflowed && entryBytes > 64L && isValidImageFile(outFile)) {
                            totalExtractedBytes += entryBytes
                            extracted += name to outFile
                        } else {
                            outFile.delete()
                            if (totalExtractedBytes + entryBytes > MAX_IMPORT_TOTAL_BYTES) {
                                throw IOException("压缩包解压总大小超过 1.5GB 安全上限")
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
            if (extracted.isEmpty()) {
                dir.deleteRecursively()
                throw IOException("压缩包内未找到有效的漫画图片（支持 JPG / PNG / WebP / GIF / AVIF）")
            }

            // Natural numeric sort so page2.jpg always comes before page10.jpg!
            extracted.sortWith { a, b -> compareNaturalNames(a.first, b.first) }
            var totalAddedBytes = 0L
            extracted.forEachIndexed { idx, (_, tmpFile) ->
                val target = File(dir, "p_${idx + 1}.img")
                if (!tmpFile.renameTo(target)) {
                    tmpFile.copyTo(target, overwrite = true)
                    tmpFile.delete()
                }
                totalAddedBytes += target.length()
            }
            staging.deleteRecursively()

            // First page doubles as the offline bookshelf cover
            val firstPage = File(dir, "p_1.img")
            val coverFile = File(dir, "cover.img")
            if (firstPage.exists()) {
                firstPage.copyTo(coverFile, overwrite = true)
                totalAddedBytes += coverFile.length()
            }
            cachedDiskBytes.addAndGet(totalAddedBytes)

            val total = extracted.size
            val detail = GalleryDetail(
                gid = localGid,
                token = LOCAL_CBZ_TOKEN,
                title = cleanTitle,
                titleJpn = cleanTitle,
                category = EhCategory.MISC,
                coverUrl = "",
                uploader = "本地 CBZ 导入",
                posted = "",
                language = "本地漫画",
                fileSize = "%.1f MB".format(Locale.US, totalAddedBytes / (1024f * 1024f)),
                pages = total,
                rating = 0f,
                ratingCount = 0,
                favoriteCount = 0,
            )
            persistOfflineDetailNow(detail)

            val task = DownloadGalleryTask(
                gid = localGid,
                token = LOCAL_CBZ_TOKEN,
                title = cleanTitle,
                coverUrl = "",
                categoryName = EhCategory.MISC.name,
                rating = 0f,
                language = "本地",
                totalPages = total,
                downloadedPages = total,
                failedPages = 0,
                status = DownloadStatus.COMPLETED,
                lastError = "",
                updatedAtMs = System.currentTimeMillis(),
            )
            upsertTask(task, flushImmediately = true)
            task
        } catch (t: Throwable) {
            dir.deleteRecursively()
            throw t
        }
    }

    private fun startDownloadJobLocked(task: DownloadGalleryTask, notifyService: Boolean = true) {
        activeJobs.remove(task.gid)?.cancel()
        if (notifyService) onActiveDownloadsStarted?.invoke()
        lateinit var currentJob: Job
        currentJob = scope.launch(start = CoroutineStart.LAZY) {
            galleryConcurrencySemaphore.withPermit {
                val dir = galleryDir(task.gid).apply { mkdirs() }
                if (!isActive || activeJobs[task.gid] !== currentJob) return@withPermit
                updateTask(task.gid, flushImmediately = false) { cur ->
                    if (cur.status == DownloadStatus.PAUSED || cur.status == DownloadStatus.COMPLETED) cur
                    else cur.copy(status = DownloadStatus.DOWNLOADING, lastError = "")
                }

                // Save cover locally atomically for offline bookshelf
                val coverFile = File(dir, "cover.img")
                if (task.coverUrl.isNotBlank() && !coverFile.exists()) {
                    try {
                        val coverBytes = apiClient.fetchCoverBytes(task.coverUrl)
                        if (coverBytes.size > 64) {
                            val tmpCover = File(dir, "cover.tmp")
                            tmpCover.writeBytes(coverBytes)
                            if (!tmpCover.renameTo(coverFile)) {
                                tmpCover.copyTo(coverFile, overwrite = true)
                                tmpCover.delete()
                            }
                            cachedDiskBytes.addAndGet(coverFile.length())
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }

                var effectiveTotal = task.totalPages.coerceAtLeast(1)
                var abortedReason: String? = null
                try {
                    try {
                        val existingDetail = loadOfflineDetail(task.gid)
                        val freshDetail = apiClient.fetchGalleryDetail(task.gid, task.token, previewPage = 0)
                        val mergedTokens = LinkedHashMap<Int, com.igonso.eh.model.PageTokenEntry>().apply {
                            existingDetail?.pageTokens?.forEach { put(it.pageIndex, it) }
                            freshDetail.pageTokens.forEach { put(it.pageIndex, it) }
                        }.values.sortedBy { it.pageIndex }
                        val mergedDetail = freshDetail.copy(pageTokens = mergedTokens)
                        pipeline.seedGalleryDetail(mergedDetail)
                        persistOfflineDetailNow(mergedDetail)
                        val freshTotal = mergedDetail.pages.coerceAtLeast(mergedTokens.size)
                        if (freshTotal > effectiveTotal) {
                            effectiveTotal = freshTotal
                            updateTask(task.gid, flushImmediately = false) { it.copy(totalPages = effectiveTotal) }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }

                    val completedCounter = AtomicInteger(countDownloadedPages(dir, effectiveTotal))
                    val failedCounter = AtomicInteger(0)
                    val lastErr = AtomicReference("")
                    val circuitReason = AtomicReference<String?>(null)

                    // Bounded 2-worker channel avoids creating 500 coroutines for huge galleries
                    val queue = Channel<Int>(Channel.UNLIMITED)
                    for (p in 1..effectiveTotal) {
                        val dest = File(dir, "p_$p.img")
                        if (!dest.exists() || dest.length() <= 64L) {
                            queue.trySend(p)
                        }
                    }
                    queue.close()

                    val workers = List(WORKER_COUNT) {
                        launch {
                            for (pageIdx in queue) {
                                if (circuitReason.get() != null) break
                                val dest = File(dir, "p_$pageIdx.img")
                                if (dest.exists() && dest.length() > 64L) continue
                                var preemptRetries = 0
                                var corruptRetries = 0
                                while (true) {
                                    if (circuitReason.get() != null) break
                                    try {
                                        pipeline.downloadPageLowPriority(
                                            gid = task.gid,
                                            galleryToken = task.token,
                                            pageIndex = pageIdx,
                                            destFile = dest,
                                        )
                                        if (!isValidImageFile(dest)) {
                                            dest.delete()
                                            onCorruptCachedPage?.invoke(task.gid, pageIdx)
                                            if (corruptRetries++ < 1) continue
                                            throw IOException("图片文件解码校验失败")
                                        }
                                        cachedDiskBytes.addAndGet(dest.length())
                                        val doneNow = completedCounter.incrementAndGet().coerceAtMost(effectiveTotal)
                                        if (isActive && activeJobs[task.gid] === currentJob) {
                                            updateTask(task.gid, flushImmediately = false) { cur ->
                                                cur.copy(downloadedPages = doneNow, updatedAtMs = System.currentTimeMillis())
                                            }
                                        }
                                        break
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (_: EhBackgroundPreempted) {
                                        // Foreground reading needed the slot: yield politely and retry instead of failing!
                                        if (preemptRetries++ < 6) {
                                            delay(1_500L)
                                            continue
                                        }
                                        val failNow = failedCounter.incrementAndGet()
                                        val errMsg = "P$pageIdx: 前台繁忙让位超时，稍后可续传"
                                        lastErr.set(errMsg)
                                        if (isActive && activeJobs[task.gid] === currentJob) {
                                            updateTask(task.gid, flushImmediately = false) { cur ->
                                                cur.copy(failedPages = failNow, lastError = errMsg)
                                            }
                                        }
                                        break
                                    } catch (quota: EhQuotaExceededException) {
                                        // P0 safety: immediately trip download pause on 509 instead of hammering remaining pages!
                                        val msg = "已触达 509 配额上限，已自动暂停全部下载（可稍后或切代理后一键续传）"
                                        circuitReason.compareAndSet(null, msg)
                                        lastErr.set(msg)
                                        queue.cancel()
                                        break
                                    } catch (ban: EhIpBannedException) {
                                        val msg = "检测到 IP 临时封禁，已自动暂停全部下载：${ban.message?.take(60).orEmpty()}"
                                        circuitReason.compareAndSet(null, msg)
                                        lastErr.set(msg)
                                        queue.cancel()
                                        break
                                    } catch (e: Exception) {
                                        val failNow = failedCounter.incrementAndGet()
                                        val errMsg = "P$pageIdx: ${e.message ?: e::class.java.simpleName}"
                                        lastErr.set(errMsg)
                                        if (isActive && activeJobs[task.gid] === currentJob) {
                                            updateTask(task.gid, flushImmediately = false) { cur ->
                                                cur.copy(failedPages = failNow, lastError = errMsg)
                                            }
                                        }
                                        break
                                    }
                                }
                            }
                        }
                    }
                    workers.forEach { it.join() }

                    abortedReason = circuitReason.get()
                    if (abortedReason != null) {
                        val finalCount = countDownloadedPages(dir, effectiveTotal)
                        updateTask(task.gid, flushImmediately = true) { cur ->
                            cur.copy(
                                totalPages = effectiveTotal,
                                downloadedPages = finalCount,
                                status = DownloadStatus.PAUSED,
                                lastError = abortedReason.orEmpty(),
                                updatedAtMs = System.currentTimeMillis(),
                            )
                        }
                        pauseAllWithReason(abortedReason.orEmpty())
                    } else if (isActive && activeJobs[task.gid] === currentJob) {
                        val finalCount = countDownloadedPages(dir, effectiveTotal)
                        val finalStatus = if (finalCount >= effectiveTotal) DownloadStatus.COMPLETED else DownloadStatus.FAILED
                        updateTask(task.gid, flushImmediately = true) { cur ->
                            cur.copy(
                                totalPages = effectiveTotal,
                                downloadedPages = finalCount,
                                failedPages = (effectiveTotal - finalCount).coerceAtLeast(0),
                                status = finalStatus,
                                lastError = if (finalStatus == DownloadStatus.COMPLETED) "" else lastErr.get(),
                                updatedAtMs = System.currentTimeMillis(),
                            )
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    // Only remove our own job instance so pause->resume cannot race and clear the new job!
                    activeJobs.remove(task.gid, currentJob)
                }
            }
        }
        activeJobs[task.gid] = currentJob
        currentJob.start()
    }

    private fun persistOfflineDetailNow(detail: GalleryDetail) {
        runCatching {
            val dir = galleryDir(detail.gid).apply { mkdirs() }
            val target = File(dir, "detail.json")
            val bak = File(dir, "detail.json.bak")
            val oldSize = (if (target.exists()) target.length() else 0L) +
                (if (bak.exists()) bak.length() else 0L)
            detailStoreFor(detail.gid).write(
                StoreEnvelope(
                    schemaVersion = 1,
                    updatedAtMs = System.currentTimeMillis(),
                    data = OfflineGalleryDetailDto.fromDomain(detail),
                )
            )
            val newSize = (if (target.exists()) target.length() else 0L) +
                (if (bak.exists()) bak.length() else 0L)
            val delta = newSize - oldSize
            if (delta != 0L) {
                cachedDiskBytes.updateAndGet { cur -> (cur + delta).coerceAtLeast(0L) }
            }
        }
    }

    private fun isValidImageFile(file: File): Boolean {
        if (!file.exists() || file.length() <= 64L) return false
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) return true
        // Android BitmapFactory may not report AVIF bounds on some builds; accept valid ISO-BMFF AVIF magic!
        return detectImageExtension(file) == "avif"
    }

    private fun galleryDir(gid: Long): File = File(rootDir, gid.toString())

    private fun countDownloadedPages(dir: File, totalPages: Int): Int {
        var count = 0
        for (p in 1..totalPages) {
            val f = File(dir, "p_$p.img")
            if (f.exists() && f.length() > 64L) count++
        }
        return count
    }

    private fun upsertTask(task: DownloadGalleryTask, flushImmediately: Boolean) {
        _tasks.update { list ->
            val without = list.filterNot { it.gid == task.gid }
            listOf(task) + without
        }
        if (flushImmediately) scheduleImmediatePersist() else scheduleDebouncedPersist()
    }

    private fun updateTask(
        gid: Long,
        flushImmediately: Boolean,
        transform: (DownloadGalleryTask) -> DownloadGalleryTask,
    ) {
        _tasks.update { list ->
            list.map { if (it.gid == gid) transform(it) else it }
        }
        if (flushImmediately) scheduleImmediatePersist() else scheduleDebouncedPersist()
    }

    private fun scheduleImmediatePersist() {
        scope.launch {
            initDeferred.await()
            persistIndexNow(fromDebouncedTimer = false)
        }
    }

    private fun scheduleDebouncedPersist() {
        synchronized(persistLock) {
            if (pendingPersistJob?.isActive == true) return
            pendingPersistJob = scope.launch {
                initDeferred.await()
                delay(PERSIST_DEBOUNCE_MS)
                persistIndexNow(fromDebouncedTimer = true)
            }
        }
    }

    private fun persistIndexNow(fromDebouncedTimer: Boolean = false) {
        synchronized(persistLock) {
            if (!fromDebouncedTimer) {
                pendingPersistJob?.cancel()
            }
            pendingPersistJob = null
            indexStore.write(
                StoreEnvelope(
                    schemaVersion = 1,
                    updatedAtMs = System.currentTimeMillis(),
                    data = _tasks.value.map(DownloadGalleryTaskDto::fromDomain),
                )
            )
        }
    }

    @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS") // Legacy Gson UnsafeAllocator fallback guard
    private fun loadPersistedIndex() {
        // 1. Primary path: crash-safe AtomicJsonFileStore (automatically falls back to index.json.bak!)
        val atomicEnvelope = indexStore.readOrNull()
        if (atomicEnvelope != null) {
            _tasks.value = atomicEnvelope.data.mapNotNull { dto ->
                val domain = dto.toDomain() ?: return@mapNotNull null
                reconcileTaskWithDisk(domain)
            }
            return
        }

        // 2. Seamless lossless migration from pre-v0.5.2 raw Gson JSON array
        val legacyFile = listOf(indexFile, File(rootDir, "index.json.bak"))
            .firstOrNull { it.exists() && it.length() > 2L } ?: return
        runCatching {
            val type = object : TypeToken<List<DownloadGalleryTask>>() {}.type
            val raw: List<DownloadGalleryTask> = legacyGson.fromJson(legacyFile.readText(), type) ?: emptyList()
            val migrated = raw.mapNotNull { t ->
                if (t == null || t.gid == 0L) return@mapNotNull null
                val sanitized = DownloadGalleryTask(
                    gid = t.gid,
                    token = t.token.orEmpty(),
                    title = t.title.orEmpty(),
                    coverUrl = t.coverUrl.orEmpty(),
                    categoryName = t.categoryName.orEmpty().ifBlank { EhCategory.MISC.name },
                    rating = t.rating,
                    language = t.language.orEmpty(),
                    totalPages = t.totalPages.coerceAtLeast(0),
                    downloadedPages = t.downloadedPages.coerceAtLeast(0),
                    failedPages = t.failedPages.coerceAtLeast(0),
                    status = t.status ?: DownloadStatus.PAUSED,
                    lastError = t.lastError.orEmpty(),
                    updatedAtMs = t.updatedAtMs,
                )
                reconcileTaskWithDisk(sanitized)
            }
            _tasks.value = migrated
            if (migrated.isNotEmpty()) {
                persistIndexNow(fromDebouncedTimer = false)
            }
        }
    }

    private fun reconcileTaskWithDisk(t: DownloadGalleryTask): DownloadGalleryTask {
        val safeTotal = t.totalPages.coerceAtLeast(0)
        val actual = countDownloadedPages(galleryDir(t.gid), safeTotal)
        val status = when {
            safeTotal > 0 && actual >= safeTotal -> DownloadStatus.COMPLETED
            t.status == DownloadStatus.DOWNLOADING || t.status == DownloadStatus.QUEUED -> DownloadStatus.PAUSED
            else -> t.status
        }
        return t.copy(
            totalPages = safeTotal,
            downloadedPages = actual,
            failedPages = t.failedPages.coerceAtLeast(0),
            status = status,
        )
    }

    private fun detectImageExtension(file: File): String {
        val header = ByteArray(16)
        val n = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (n >= 4) {
            if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() && header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()) return "png"
            if (header[0] == 0x47.toByte() && header[1] == 0x49.toByte() && header[2] == 0x46.toByte()) return "gif"
            if (n >= 12 &&
                header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() && header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
            ) return "webp"
            if (n >= 12 &&
                header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
            ) {
                val brand = String(header, 8, 4, Charsets.ISO_8859_1).lowercase(Locale.US)
                if (brand == "avif" || brand == "avis") return "avif"
            }
        }
        return "jpg"
    }

    companion object {
        private const val WORKER_COUNT = 2
        private const val MAX_CONCURRENT_GALLERIES = 2
        private const val PERSIST_DEBOUNCE_MS = 1_200L
        const val LOCAL_CBZ_GID_BASE = 9_000_000_000_000L
        const val LOCAL_CBZ_TOKEN = "local_cbz"
        private const val MAX_IMPORT_PAGES = 2_000
        private const val MAX_IMPORT_ENTRY_BYTES = 50L * 1024L * 1024L
        private const val MAX_IMPORT_TOTAL_BYTES = 1_500L * 1024L * 1024L

        fun isLocalCbzGid(gid: Long): Boolean = gid >= LOCAL_CBZ_GID_BASE

        internal fun isSupportedArchiveImageName(rawName: String): Boolean {
            val normalized = rawName.replace('\\', '/')
            if (normalized.contains("__MACOSX/") || normalized.startsWith(".")) return false
            val base = normalized.substringAfterLast('/')
            if (base.isBlank() || base.startsWith(".")) return false
            val ext = base.substringAfterLast('.', "").lowercase(Locale.US)
            return ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "webp" || ext == "gif" || ext == "avif"
        }

        internal fun compareNaturalNames(a: String, b: String): Int {
            var ia = 0
            var ib = 0
            while (ia < a.length && ib < b.length) {
                val ca = a[ia]
                val cb = b[ib]
                if (ca.isDigit() && cb.isDigit()) {
                    var endA = ia
                    while (endA < a.length && a[endA].isDigit()) endA++
                    var endB = ib
                    while (endB < b.length && b[endB].isDigit()) endB++
                    val numA = a.substring(ia, endA).trimStart('0')
                    val numB = b.substring(ib, endB).trimStart('0')
                    if (numA.length != numB.length) return numA.length.compareTo(numB.length)
                    val cmp = numA.compareTo(numB)
                    if (cmp != 0) return cmp
                    ia = endA
                    ib = endB
                } else {
                    val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                    if (cmp != 0) return cmp
                    ia++
                    ib++
                }
            }
            return a.length.compareTo(b.length)
        }
    }
}
