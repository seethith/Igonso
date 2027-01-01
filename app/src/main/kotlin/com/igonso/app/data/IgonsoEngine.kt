package com.igonso.app.data

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.LruCache
import com.igonso.app.data.store.AtomicJsonFileStore
import com.igonso.app.data.store.DynamicIpPoolDto
import com.igonso.app.data.store.StoreEnvelope
import com.igonso.app.service.IgonsoDownloadService
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.SpriteRegion
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDirectMatrixProber
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.network.HathNodeHealthRegistry
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhQuotaExceededException
import com.igonso.eh.tags.EhTagTranslator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Normalized [0f..1f] visible content rect detected after trimming uniform scanner white margins. */
data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val widthFraction: Float get() = (right - left).coerceIn(0.6f, 1f)
    val heightFraction: Float get() = (bottom - top).coerceIn(0.6f, 1f)
    val hasTrim: Boolean get() = left > 0.01f || top > 0.01f || right < 0.99f || bottom < 0.99f
}

/** Breakdown of disk storage usage for the Settings Storage Manager. */
data class StorageUsageStats(
    val coverCacheBytes: Long,
    val readerCacheBytes: Long,
    val offlineDownloadsBytes: Long,
) {
    val totalBytes: Long get() = coverCacheBytes + readerCacheBytes + offlineDownloadsBytes
}

/**
 * Decoded reader page payload supporting:
 * - GPU-resident Hardware Bitmaps (`ALLOCATOR_HARDWARE`, up to 3840px crisp resolution)
 * - Native animated GIF / Animated WebP (`AnimatedImageDrawable`, capped to 1920px)
 * - Full-resolution `BitmapRegionDecoder` tiling for tall webtoons (`height/width > 2.5`) & 4K+ images
 * - Optional normalized auto-crop bounds for trimming uniform scanner white margins
 */
data class DecodedReaderMedia(
    val bitmap: Bitmap?,
    val animatedDrawable: AnimatedImageDrawable? = null,
    val file: File,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val isTallWebtoon: Boolean = false,
    val supportsRegionTiling: Boolean = false,
    val fileLastModified: Long = 0L,
    val fileLength: Long = 0L,
    val cropBounds: NormalizedCropRect? = null,
)

/**
 * Android application engine wiring `:eh-core` with Android 11+ hardware bitmap decoding,
 * animated drawable playback, dynamic heap-aware LruCaches + Android 14+ `onTrimMemory`,
 * 150MB cover disk LRU, zero-double-RAM safe sprite cropping, single-flight decode locking,
 * and corrupted-file self-healing across both cache and offline downloads.
 */
class IgonsoEngine(context: Context) {
    private val appContext = context.applicationContext
    val settings = IgonsoSettingsStore(appContext)

    private val persistExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "igonso-hath-persist").apply { isDaemon = true }
    }
    private val hathHealthFile = File(appContext.filesDir, "hath_health_cache.json")
    private val dynamicIpPoolStore = AtomicJsonFileStore(
        targetFile = File(File(appContext.filesDir, "store"), "dynamic_ip_pool.json"),
        serializer = StoreEnvelope.serializer(DynamicIpPoolDto.serializer()),
    )
    private val lastDynamicIpRefreshMs = AtomicLong(0L)

    val hathHealth: HathNodeHealthRegistry = HathNodeHealthRegistry(
        onStateChanged = { persistHathHealthAsync() },
    )

    /** Optional hook invoked whenever server Set-Cookie or login updates auth cookies. */
    @Volatile
    var onAuthCookieSynced: ((EhAuthCookie) -> Unit)? = null

    val cookieJar = EhCookieJar(
        initialCookie = settings.loadAuthCookie(),
        onCookieUpdated = { updated ->
            settings.saveAuthCookieAsync(updated)
            onAuthCookieSynced?.invoke(updated)
        },
    )

    val transport = EhDualChannelTransport(
        initialConfig = settings.loadNetworkConfig(),
        cookieJar = cookieJar,
        hathHealth = hathHealth,
    )

    val apiClient = EhApiClient(transport)
    val tagTranslator = EhTagTranslator()

    private data class GDataTagSnapshot(
        val tags: List<GalleryTag>,
        val language: String,
        val titleJpn: String,
    )

    private val gdataTagCache = LruCache<Long, GDataTagSnapshot>(500)

    /**
     * Caches full gallery tags resolved from a detail page so subsequent list passes can filter
     * accurately without issuing an extra `gdata` batch request.
     */
    fun cacheCompleteGalleryTags(detail: GalleryDetail) {
        val fullTags = detail.tagsByNamespace.flatMap { (ns, names) ->
            names.map { name -> GalleryTag(ns, name) }
        }
        if (fullTags.isEmpty() && detail.language.isBlank() && detail.titleJpn.isBlank()) return
        gdataTagCache.put(
            detail.gid,
            GDataTagSnapshot(
                tags = fullTags,
                language = detail.language,
                titleJpn = detail.titleJpn,
            ),
        )
    }

    /**
     * Enriches list rows via free official `api.php` `gdata` batch queries (0 Image Limits consumed)
     * when local tag filtering is active:
     * - When [requireCompleteTags] is true (e.g. `POPULAR` / `TOPLIST` where E-Hentai ignores
     *   server-side `f_search` exclusions, or when blocked tags exceed server query capacity),
     *   enriches EVERY uncached row because E-Hentai `dm_e` HTML rows omit overflow/lower-weight
     *   tags like `male:males only`.
     * - Otherwise enriches only tagless rows (`item.tags.isEmpty()`).
     */
    suspend fun enrichGalleryTagsIfNeeded(
        items: List<GallerySummary>,
        forceEnrichTagless: Boolean,
        requireCompleteTags: Boolean = false,
    ): List<GallerySummary> {
        if ((!forceEnrichTagless && !requireCompleteTags) || items.isEmpty()) return items
        val missingNetwork = ArrayList<Pair<Long, String>>()
        for (item in items) {
            val needsFetch = if (requireCompleteTags) {
                gdataTagCache.get(item.gid) == null
            } else {
                item.tags.isEmpty() && gdataTagCache.get(item.gid) == null
            }
            if (needsFetch && item.token.isNotBlank()) {
                missingNetwork.add(item.gid to item.token)
            }
        }
        if (missingNetwork.isNotEmpty()) {
            val fetched = runCatching { apiClient.fetchGDataBatch(missingNetwork) }.getOrNull().orEmpty()
            for (g in fetched) {
                if (g.tags.isNotEmpty() || g.language.isNotBlank() || g.titleJpn.isNotBlank()) {
                    gdataTagCache.put(g.gid, GDataTagSnapshot(g.tags, g.language, g.titleJpn))
                }
            }
        }
        var changed = false
        val merged = items.map { item ->
            val cached = gdataTagCache.get(item.gid)
            if (cached != null && (requireCompleteTags || item.tags.isEmpty() || cached.tags.size > item.tags.size)) {
                changed = true
                val combinedTags = if (item.tags.isEmpty()) {
                    cached.tags
                } else {
                    (cached.tags + item.tags).distinctBy { "${it.namespace.lowercase()}:${it.name.lowercase()}" }
                }
                item.copy(
                    tags = combinedTags,
                    language = item.language.ifBlank { cached.language },
                    titleJpn = item.titleJpn.ifBlank { cached.titleJpn },
                )
            } else {
                item
            }
        }
        return if (changed) merged else items
    }

    private val tagDbFile = File(appContext.filesDir, "ehtag_db_text.json")
    private val readerCacheDir = File(appContext.cacheDir, "eh_reader_pages").apply { mkdirs() }
    private val coverCacheDir = File(appContext.cacheDir, "eh_covers").apply { mkdirs() }
    private val downloadsDir = File(appContext.filesDir, "downloads").apply { mkdirs() }
    private val coverTrimCounter = AtomicInteger()

    /** Hook invoked when a background prefetched page finishes decoding, so Reader UI updates silently. */
    @Volatile
    var onPrefetchedPageReady: ((gid: Long, pageIndex: Int, media: DecodedReaderMedia) -> Unit)? = null

    /** Hook invoked when Stage 1 showpage/HTML metadata resolves exact page dimensions (eliminates Webtoon jump!). */
    @Volatile
    var onPageDimensionsResolved: ((gid: Long, pageIndex: Int, width: Int, height: Int) -> Unit)? = null

    /** Optional hook invoked when global 509 quota or IP Ban trips so UI can notify the user cleanly. */
    @Volatile
    var onQuotaOrBanTriggered: ((String) -> Unit)? = null

    val readerPipeline: EhReaderPipeline = EhReaderPipeline(
        apiClient = apiClient,
        cacheDir = readerCacheDir,
        totalNetworkConcurrency = 6,
        backgroundNetworkConcurrency = 2,
        maxProactiveSkips = 7,
        maxNetworkRetries = 4,
        visibleDelayedRaceMs = 2_200L,
        visibleLoadDeadlineMs = 30_000L,
        metaLookaheadCount = 6,
        imagePrefetchCount = 3,
        onPageCachedToDisk = { gid, pageIndex, file ->
            val media = decodeReaderMedia(gid, pageIndex, file)
            if (media != null) {
                onPrefetchedPageReady?.invoke(gid, pageIndex, media)
            }
        },
        onQuotaOrBanDetected = { err ->
            val msg = when (err) {
                is EhQuotaExceededException -> "已触达 509 配额上限，已自动暂停后台预取与离线下载"
                is EhIpBannedException -> "检测到 IP 临时封禁，已自动暂停后台预取与离线下载"
                else -> err.message.orEmpty()
            }
            if (msg.isNotBlank()) {
                runCatching { downloadManager.pauseAllWithReason(msg) }
                runCatching { onQuotaOrBanTriggered?.invoke(msg) }
            }
        },
        externalLocalFileProvider = { gid, pageIndex ->
            downloadManager.getDownloadedPageFile(gid, pageIndex)
        },
        onPageDimensionsResolved = { gid, pageIndex, width, height ->
            onPageDimensionsResolved?.invoke(gid, pageIndex, width, height)
        },
    )

    val downloadManager: IgonsoDownloadManager = IgonsoDownloadManager(
        rootDir = downloadsDir,
        apiClient = apiClient,
        pipeline = readerPipeline,
        onCorruptCachedPage = { gid, pageIndex ->
            invalidatePageBitmap(gid, pageIndex)
            File(readerCacheDir, "eh_${gid}_p${pageIndex}.img").delete()
        },
        onActiveDownloadsStarted = {
            IgonsoDownloadService.startIfNeeded(appContext)
        },
    )

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastNetworkHandle = AtomicLong(-1L)
    private val lastAutoWarmupMs = AtomicLong(0L)
    @Volatile
    var autoCropMarginsEnabled: Boolean = settings.loadUiPrefs().autoCropMargins

    // Dynamic heap-aware RAM cache budgets based on ActivityManager.memoryClass
    private val coverCacheBudgetBytes: Int
    private val pageCacheBudgetBytes: Int
    private val regionTileCacheBudgetBytes: Int

    // Striped locks prevent 20-way concurrent sprite decode stampede & double page decoding
    private val sheetDecodeLocks = Array(64) { Mutex() }
    private val sheetDownloadLocks = Array(64) { Mutex() }
    private val pageDecodeLocks = Array(32) { Mutex() }
    private val tagSyncMutex = Mutex()
    private val coverDecodeSemaphore = Semaphore(6)
    // Decoupled single-flight cover downloads: survive BrowseScreen unmount on Detail navigation so
    // half-finished covers finish writing to disk and appear instantly when returning to Home!
    private val inFlightCoverDownloads = ConcurrentHashMap<String, Deferred<File?>>()
    private val coverNetworkSemaphore = Semaphore(12)
    private val coverPrewarmSemaphore = Semaphore(4)
    @Volatile
    private var coverPrewarmJob: Job? = null

    init {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val heapMb = (am?.largeMemoryClass ?: am?.memoryClass ?: 256).coerceAtLeast(128)
        coverCacheBudgetBytes = ((heapMb * 1024L * 1024L * 6L) / 100L)
            .coerceIn(16L * 1024L * 1024L, 48L * 1024L * 1024L).toInt()
        pageCacheBudgetBytes = ((heapMb * 1024L * 1024L * 12L) / 100L)
            .coerceIn(32L * 1024L * 1024L, 96L * 1024L * 1024L).toInt()
        regionTileCacheBudgetBytes = ((heapMb * 1024L * 1024L * 4L) / 100L)
            .coerceIn(12L * 1024L * 1024L, 32L * 1024L * 1024L).toInt()

        // Load persisted H@H health, verified dynamic direct IPs & 60,000+ EhTagTranslation DB asynchronously
        persistExecutor.execute {
            runCatching {
                val env = dynamicIpPoolStore.readOrNull()
                if (env != null) {
                    val ageMs = System.currentTimeMillis() - env.data.updatedAtMs
                    if (ageMs in 0L..DYNAMIC_IP_TTL_MS && env.data.hostIps.isNotEmpty()) {
                        EhBuiltinHosts.replaceDynamicIps(env.data.hostIps)
                        lastDynamicIpRefreshMs.set(env.data.updatedAtMs)
                    }
                }
            }
            runCatching {
                if (hathHealthFile.exists() && hathHealthFile.length() > 2L) {
                    hathHealth.importPersistentJson(hathHealthFile.readText())
                }
            }
            if (tagDbFile.exists() && tagDbFile.length() > 1024L) {
                runCatching {
                    tagDbFile.bufferedReader().use { tagTranslator.loadEhTagDatabaseJson(it) }
                }
            }
        }

        // Seamless Wi-Fi <-> 5G auto-heal + silent background direct-IP warmup for fastest ISP routing
        registerNetworkSwitchAutoHeal()
        scheduleSilentIpWarmup(delayMs = 3_500L)
    }

    private fun registerNetworkSwitchAutoHeal() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            // Use registerDefaultNetworkCallback (NOT NetworkRequest) so secondary cellular/VPN networks
            // coming online NEVER flap lastNetworkHandle and kill healthy active connections!
            cm.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        val handle = network.networkHandle
                        val prev = lastNetworkHandle.getAndSet(handle)
                        if (prev != -1L && prev != handle) {
                            persistExecutor.execute {
                                runCatching {
                                    transport.evictAllConnections()
                                    apiClient.multiIpRacer.evictAll()
                                    readerPipeline.resetOriginGpCircuit()
                                    readerPipeline.resetQuotaAndBanCircuits()
                                    // Network transport switched (e.g. Wi-Fi <-> Cellular): clear ISP-specific H@H cooldowns!
                                    hathHealth.clear()
                                    hathHealthFile.delete()
                                }
                            }
                            scheduleSilentIpWarmup(delayMs = 1_200L)
                        }
                    }

                    override fun onLost(network: Network) {
                        if (lastNetworkHandle.get() == network.networkHandle) {
                            persistExecutor.execute {
                                runCatching {
                                    transport.evictAllConnections()
                                    apiClient.multiIpRacer.evictAll()
                                }
                            }
                        }
                    }
                },
            )
        }
    }

    private fun scheduleSilentIpWarmup(delayMs: Long) {
        val cfg = transport.config
        if (cfg.routingMode != EhRoutingMode.DIRECT_DOH || !cfg.useBuiltinHosts) return
        val now = System.currentTimeMillis()
        val prev = lastAutoWarmupMs.get()
        if (now - prev < IP_WARMUP_MIN_INTERVAL_MS) return
        if (!lastAutoWarmupMs.compareAndSet(prev, now)) return
        engineScope.launch {
            delay(delayMs)
            val currentCfg = transport.config
            if (currentCfg.routingMode != EhRoutingMode.DIRECT_DOH || !currentCfg.useBuiltinHosts) return@launch
            runCatching {
                val results = EhDirectMatrixProber.probeAllBuiltinHosts(
                    ranker = transport.ipRanker,
                    sniLess = currentCfg.sniBypassEnabled,
                )
                val deadHosts = results.groupBy { it.host }
                    .filterValues { list -> list.none { it.reachable } }
                    .keys
                    .toList()
                val stalePool = (System.currentTimeMillis() - lastDynamicIpRefreshMs.get()) >= DYNAMIC_IP_REFRESH_INTERVAL_MS
                if (deadHosts.isNotEmpty()) {
                    refreshDynamicDirectIpPool(
                        force = true,
                        targetHosts = deadHosts,
                        replaceVerifiedHosts = true,
                    )
                } else if (stalePool) {
                    refreshDynamicDirectIpPool(force = false)
                }
            }
        }
    }

    /**
     * Discovers fresh candidate IPs via DoH and merges ONLY cryptographically verified (System
     * TrustManager + RFC 6125 SAN + HTTP HEAD) IPs into [EhBuiltinHosts] and atomic disk storage.
     */
    suspend fun refreshDynamicDirectIpPool(
        force: Boolean = false,
        targetHosts: List<String> = listOf("e-hentai.org", "api.e-hentai.org", "ehgt.org", "exhentai.org"),
        replaceVerifiedHosts: Boolean = false,
    ): Int = withContext(Dispatchers.IO) {
        val cfg = transport.config
        if (cfg.routingMode != EhRoutingMode.DIRECT_DOH || !cfg.useBuiltinHosts || !cfg.dohEnabled) return@withContext 0
        val now = System.currentTimeMillis()
        if (!force && (now - lastDynamicIpRefreshMs.get()) < DYNAMIC_IP_REFRESH_INTERVAL_MS) {
            return@withContext 0
        }
        val verified = EhDirectMatrixProber.discoverAndVerifyFreshIps(
            dohDns = transport.dohDns,
            ranker = transport.ipRanker,
            sniLess = cfg.sniBypassEnabled,
            targetHosts = targetHosts,
            replaceExistingForVerifiedHosts = replaceVerifiedHosts,
        )
        val totalVerified = verified.values.sumOf { it.size }
        // If discovery yielded 0 verified IPs (e.g. domestic DoH returned poisoned IPs), only cool
        // down for 1 hour instead of locking out self-healing for a full 24 hours!
        lastDynamicIpRefreshMs.set(
            if (totalVerified > 0) now
            else now - (DYNAMIC_IP_REFRESH_INTERVAL_MS - DYNAMIC_IP_EMPTY_RETRY_MS).coerceAtLeast(0L)
        )
        val snapshot = EhBuiltinHosts.snapshotDynamicIps()
        if (snapshot.isNotEmpty()) {
            dynamicIpPoolStore.write(
                StoreEnvelope(
                    schemaVersion = 1,
                    updatedAtMs = now,
                    data = DynamicIpPoolDto(updatedAtMs = now, hostIps = snapshot),
                )
            )
        }
        totalVerified
    }

    // LruCache for covers & cropped sprite previews (dynamically sized, never double-stores raw sheets)
    private val coverBitmapCache = object : LruCache<String, Bitmap>(coverCacheBudgetBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            if (value.isRecycled) 1 else value.allocationByteCount.coerceAtLeast(1)
    }

    // LruCache for decoded reader media (dynamically sized, hardware bitmaps, Long-safe size calc)
    private val pageMediaCache = object : LruCache<String, DecodedReaderMedia>(pageCacheBudgetBytes) {
        override fun sizeOf(key: String, value: DecodedReaderMedia): Int {
            val bmp = value.bitmap
            if (bmp != null && !bmp.isRecycled) return bmp.allocationByteCount.coerceAtLeast(1)
            val est = value.sourceWidth.toLong() * value.sourceHeight.toLong() * 2L
            return est.coerceIn(64L * 1024L, 16L * 1024L * 1024L).toInt()
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: DecodedReaderMedia,
            newValue: DecodedReaderMedia?,
        ) {
            if (oldValue !== newValue) {
                runCatching { oldValue.animatedDrawable?.stop() }
            }
        }
    }

    // LruCache for decoded tall-webtoon region tiles (bounded RAM + instant scroll-back reuse)
    private val regionTileCache = object : LruCache<String, Bitmap>(regionTileCacheBudgetBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            if (value.isRecycled) 1 else value.allocationByteCount.coerceAtLeast(1)
    }

    // Bounded pool of up to 4 open BitmapRegionDecoders with reference-counted leases & per-file
    // locks so eviction / onTrimMemory NEVER recycles a decoder while another thread is decoding!
    private val regionFileLocks = Array(16) { Any() }
    private val regionDecoderPool = RefCountedLruPool<String, BitmapRegionDecoder>(
        maxEntries = 4,
        isAlive = { !it.isRecycled },
        onRecycle = { decoder -> runCatching { decoder.recycle() } },
    )

    private fun clearRegionDecoders() {
        regionDecoderPool.clear()
    }

    private fun clearRegionDecodersForPrefix(pathMarker: String) {
        regionDecoderPool.removeMatching { key -> key.contains(pathMarker) }
    }

    private fun clearRegionDecodersAsync() {
        persistExecutor.execute { clearRegionDecoders() }
    }

    private fun sheetDecodeLock(sheetUrl: String): Mutex =
        sheetDecodeLocks[(sheetUrl.hashCode() and 0x7FFFFFFF) % sheetDecodeLocks.size]

    private fun sheetDownloadLock(hash: String): Mutex =
        sheetDownloadLocks[(hash.hashCode() and 0x7FFFFFFF) % sheetDownloadLocks.size]

    private fun pageDecodeLock(key: String): Mutex =
        pageDecodeLocks[(key.hashCode() and 0x7FFFFFFF) % pageDecodeLocks.size]

    /**
     * Android 14+ (API 34+) only dispatches TRIM_MEMORY_UI_HIDDEN (20) and TRIM_MEMORY_BACKGROUND (40)
     * in normal lifecycle; trim aggressively at BACKGROUND (40) and evict everything at MODERATE (60+).
     * Region decoder recycling is dispatched off the Main thread to prevent ANR stalls during tile decoding.
     */
    @Suppress("DEPRECATION")
    fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                pageMediaCache.evictAll()
                coverBitmapCache.evictAll()
                regionTileCache.evictAll()
                clearRegionDecodersAsync()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                pageMediaCache.evictAll()
                coverBitmapCache.trimToSize(coverCacheBudgetBytes / 4)
                regionTileCache.evictAll()
                clearRegionDecodersAsync()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                pageMediaCache.trimToSize(pageCacheBudgetBytes / 3)
                coverBitmapCache.trimToSize(coverCacheBudgetBytes / 2)
                regionTileCache.evictAll()
                clearRegionDecodersAsync()
            }
        }
    }

    /** Lazily decodes a single vertical strip of a tall webtoon with shared per-file decoder + LRU tile caching. */
    suspend fun decodeRegionTile(
        file: File,
        rect: Rect,
        sampleSize: Int = 1,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        val mod = file.lastModified()
        val key = "${file.absolutePath}|$mod|${rect.left},${rect.top},${rect.right},${rect.bottom}|$sampleSize"
        regionTileCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }
        val decoderKey = "${file.absolutePath}|$mod"
        val fileLock = regionFileLocks[(decoderKey.hashCode() and 0x7FFFFFFF) % regionFileLocks.size]
        readerPipeline.protectCachedFile(file)
        val decoded = try {
            synchronized(fileLock) {
                regionTileCache.get(key)?.takeIf { !it.isRecycled }?.let { return@synchronized it }
                val lease = regionDecoderPool.acquire(decoderKey) ?: run {
                    val created = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            BitmapRegionDecoder.newInstance(file.absolutePath)
                        } else {
                            @Suppress("DEPRECATION")
                            BitmapRegionDecoder.newInstance(file.absolutePath, false)
                        }
                    }.getOrNull() ?: return@synchronized null
                    regionDecoderPool.putAndAcquire(decoderKey, created)
                }
                lease.use { leased ->
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
                        leased.value.decodeRegion(rect, opts)
                    }.getOrNull()
                }
            }
        } finally {
            readerPipeline.unprotectCachedFile(file)
        }
        if (decoded != null && !decoded.isRecycled) {
            regionTileCache.put(key, decoded)
        }
        decoded
    }

    /**
     * Downloads & installs the official 60,000+ EhTagTranslation Chinese database from fast mirrors.
     * Streams directly to a temp file under [tagSyncMutex] to avoid 140MB+ String heap spikes.
     */
    suspend fun syncTagDatabaseOnline(): Int = tagSyncMutex.withLock {
        withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            val client = transport.controlClient.newBuilder()
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(35, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            for (url in EhTagTranslator.OFFICIAL_DB_URLS) {
                val tmp = File(appContext.filesDir, "ehtag_db_text.tmp")
                try {
                    val req = okhttp3.Request.Builder()
                        .url(url)
                        .get()
                        .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                        .build()
                    var writtenBytes = 0L
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                        FileOutputStream(tmp).use { out ->
                            resp.body.byteStream().use { input ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    if (n == 0) continue
                                    out.write(buf, 0, n)
                                    writtenBytes += n
                                }
                            }
                        }
                    }
                    if (writtenBytes < 50_000L) {
                        tmp.delete()
                        throw java.io.IOException("词库文件不完整 (${writtenBytes}B)")
                    }
                    val count = tmp.bufferedReader().use { tagTranslator.loadEhTagDatabaseJson(it) }
                    if (count > 100) {
                        if (!tmp.renameTo(tagDbFile)) {
                            tmp.copyTo(tagDbFile, overwrite = true)
                            tmp.delete()
                        }
                        settings.saveTagDbUpdatedAtMs(System.currentTimeMillis())
                        return@withContext count
                    }
                    tmp.delete()
                } catch (ce: CancellationException) {
                    tmp.delete()
                    throw ce
                } catch (t: Throwable) {
                    tmp.delete()
                    lastError = t
                }
            }
            throw lastError ?: java.io.IOException("无法连接到 EhTagTranslation 词库镜像")
        }
    }

    fun updateNetworkConfig(config: EhNetworkConfig) {
        val prev = transport.config
        settings.saveNetworkConfig(config)
        transport.updateConfig(config)
        apiClient.multiIpRacer.evictAll()
        apiClient.clearShowkeyCache()
        cancelInFlightCoverDownloads()
        // Flush context-bound metadata & stale browse cache when site or routing mode changes
        readerPipeline.invalidateForContextChange()
        if (prev.site != config.site) {
            settings.clearBrowseSnapshot()
        }
        if (prev.routingMode != config.routingMode) {
            // Avoid direct-ISP blacklisted H@H clusters carrying over into proxy mode (both RAM & disk!)
            hathHealth.clear()
            persistExecutor.execute { runCatching { hathHealthFile.delete() } }
        }
    }

    fun getCachedCoverBitmap(url: String, sprite: SpriteRegion? = null): Bitmap? {
        val sheetUrl = sprite?.sheetUrl ?: url
        if (sheetUrl.isBlank()) return null
        val cacheKey = if (sprite != null) {
            "sp:$sheetUrl:${sprite.x}:${sprite.y}:${sprite.width}:${sprite.height}"
        } else {
            "cv:$sheetUrl"
        }
        return coverBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }
    }

    /** Fast check for whether the cover or sprite sheet is already stored on local disk cache. */
    fun hasDiskCachedCover(url: String, sprite: SpriteRegion? = null): Boolean {
        val sheetUrl = sprite?.sheetUrl ?: url
        if (sheetUrl.isBlank()) return false
        val file = File(coverCacheDir, "${sha1(sheetUrl)}.img")
        return file.exists() && file.length() > 64L
    }

    fun getCachedOfflineCoverBitmap(gid: Long): Bitmap? =
        coverBitmapCache.get("offcv:$gid")?.takeIf { !it.isRecycled }

    suspend fun loadOfflineCoverBitmap(gid: Long): Bitmap? = withContext(Dispatchers.IO) {
        val key = "offcv:$gid"
        coverBitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        val file = downloadManager.getDownloadedCoverFile(gid) ?: return@withContext null
        coverDecodeSemaphore.withPermit {
            coverBitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withPermit it }
            val bmp = decodeCoverFile(file, capMaxSide = true) ?: return@withPermit null
            coverBitmapCache.put(key, bmp)
            bmp
        }
    }

    /** Returns an instant 0ms cached sprite thumbnail bitmap for [gid]/[pageIndex] to use as reader placeholder. */
    fun getSpritePlaceholderBitmap(gid: Long, pageIndex: Int): Bitmap? {
        val sp = readerPipeline.getSpriteForPage(gid, pageIndex) ?: return null
        return getCachedCoverBitmap(sp.sheetUrl, sp)
    }

    private fun persistHathHealthAsync() {
        persistExecutor.execute {
            runCatching {
                val json = hathHealth.exportPersistentJson()
                val tmp = File(appContext.filesDir, "hath_health_cache.tmp")
                tmp.writeText(json)
                if (!tmp.renameTo(hathHealthFile)) {
                    tmp.copyTo(hathHealthFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    fun updateAuthCookie(cookie: EhAuthCookie) {
        val prevMember = cookieJar.authCookie.memberId
        val accountChanged = prevMember != cookie.memberId
        cookieJar.updateAuthCookie(cookie, clearExtraSession = accountChanged)
        apiClient.clearShowkeyCache()
        readerPipeline.invalidateForContextChange()
        if (accountChanged) {
            settings.clearBrowseSnapshot()
        }
    }

    fun getCachedPageMedia(gid: Long, pageIndex: Int): DecodedReaderMedia? =
        pageMediaCache.get("p:$gid:$pageIndex")?.takeIf { it.bitmap == null || !it.bitmap.isRecycled }

    fun getCachedPageBitmap(gid: Long, pageIndex: Int): Bitmap? =
        getCachedPageMedia(gid, pageIndex)?.bitmap

    fun invalidatePageBitmap(gid: Long, pageIndex: Int) {
        pageMediaCache.remove("p:$gid:$pageIndex")
    }

    /** Evicts cached reader disk & RAM pages (plus region tiles, decoders & meta) for a single gallery. */
    fun clearReaderCacheForGallery(gid: Long) {
        val prefix = "p:$gid:"
        pageMediaCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { pageMediaCache.remove(it) }
        val diskPrefix = "eh_${gid}_p"
        val pathMarker = "${File.separator}$diskPrefix"
        regionTileCache.snapshot().keys.filter { it.contains(pathMarker) }.forEach { regionTileCache.remove(it) }
        persistExecutor.execute { clearRegionDecodersForPrefix(pathMarker) }
        readerPipeline.invalidateGalleryMeta(gid)
        readerCacheDir.listFiles { f -> f.isFile && f.name.startsWith(diskPrefix) }?.forEach { it.delete() }
    }

    /**
     * Decodes a reader page with Android 11+ hardware acceleration, animated GIF/WebP detection,
     * high-res preservation (up to 3840px base + `BitmapRegionDecoder` tiling for tall webtoons & 4K+ images),
     * single-flight locking, and automatic self-healing for corrupted files on disk (cache or offline).
     */
    suspend fun decodeReaderMedia(gid: Long, pageIndex: Int, file: File): DecodedReaderMedia? =
        withContext(Dispatchers.IO) {
            val key = "p:$gid:$pageIndex"
            if (!file.exists() || file.length() <= 64L) return@withContext null
            val lastMod = file.lastModified()
            val len = file.length()

            pageMediaCache.get(key)?.let { cached ->
                if (cached.file.absolutePath == file.absolutePath &&
                    cached.fileLastModified == lastMod &&
                    cached.fileLength == len &&
                    (cached.bitmap == null || !cached.bitmap.isRecycled)
                ) {
                    return@withContext cached
                }
            }

            pageDecodeLock(key).withLock {
                if (!file.exists() || file.length() <= 64L) return@withLock null
                val modNow = file.lastModified()
                val lenNow = file.length()
                pageMediaCache.get(key)?.let { cached ->
                    if (cached.file.absolutePath == file.absolutePath &&
                        cached.fileLastModified == modNow &&
                        cached.fileLength == lenNow &&
                        (cached.bitmap == null || !cached.bitmap.isRecycled)
                    ) {
                        return@withLock cached
                    }
                }

                var srcW = 0
                var srcH = 0
                var animated = false
                var mimeType = ""
                val hasNonNormalExif = hasNonNormalExifOrientation(file)
                val decodedDrawable = runCatching {
                    val source = ImageDecoder.createSource(file)
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        srcW = info.size.width
                        srcH = info.size.height
                        animated = info.isAnimated
                        mimeType = info.mimeType
                        if (animated) {
                            val longest = maxOf(srcW, srcH)
                            if (longest > ANIMATED_MAX_PX) {
                                val scale = ANIMATED_MAX_PX.toFloat() / longest.toFloat()
                                decoder.setTargetSize(
                                    (srcW * scale).toInt().coerceAtLeast(1),
                                    (srcH * scale).toInt().coerceAtLeast(1),
                                )
                            }
                        } else {
                            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
                            val isTall = !hasNonNormalExif &&
                                srcW > 0 &&
                                srcH > TALL_WEBTOON_MIN_HEIGHT_PX &&
                                (srcH.toFloat() / srcW.toFloat()) > TALL_WEBTOON_RATIO
                            val maxSide = if (isTall) TALL_BASE_PREVIEW_MAX_PX else STANDARD_HARDWARE_MAX_PX
                            val longest = maxOf(srcW, srcH)
                            if (longest > maxSide) {
                                val scale = maxSide.toFloat() / longest.toFloat()
                                decoder.setTargetSize(
                                    (srcW * scale).toInt().coerceAtLeast(1),
                                    (srcH * scale).toInt().coerceAtLeast(1),
                                )
                            }
                        }
                    }
                }.getOrNull()

                if (animated && decodedDrawable is AnimatedImageDrawable) {
                    val media = DecodedReaderMedia(
                        bitmap = null,
                        animatedDrawable = decodedDrawable,
                        file = file,
                        sourceWidth = srcW,
                        sourceHeight = srcH,
                        isTallWebtoon = false,
                        supportsRegionTiling = false,
                        fileLastModified = modNow,
                        fileLength = lenNow,
                    )
                    pageMediaCache.put(key, media)
                    return@withLock media
                }

                val bmp = (decodedDrawable as? BitmapDrawable)?.bitmap
                    ?: runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                        srcW = bounds.outWidth
                        srcH = bounds.outHeight
                        mimeType = bounds.outMimeType.orEmpty()
                        val isTall = !hasNonNormalExif &&
                            srcW > 0 &&
                            srcH > TALL_WEBTOON_MIN_HEIGHT_PX &&
                            (srcH.toFloat() / srcW.toFloat()) > TALL_WEBTOON_RATIO
                        val maxSide = if (isTall) TALL_BASE_PREVIEW_MAX_PX else STANDARD_HARDWARE_MAX_PX
                        val sample = computeInSampleSize(srcW, srcH, maxSide)
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        BitmapFactory.decodeFile(file.absolutePath, opts)
                    }.getOrNull()

                if (bmp == null) {
                    // Self-heal corrupted file whether in cache or offline downloads!
                    if (file.parentFile?.absolutePath == readerCacheDir.absolutePath) {
                        file.delete()
                    } else if (file.absolutePath.startsWith(downloadsDir.absolutePath + File.separator)) {
                        downloadManager.markPageCorrupted(gid, pageIndex)
                    }
                    return@withLock null
                }

                val finalW = srcW.coerceAtLeast(bmp.width)
                val finalH = srcH.coerceAtLeast(bmp.height)
                // Disable BitmapRegionDecoder tiling on EXIF-rotated JPEGs because RegionDecoder ignores EXIF orientation!
                val isTall = !hasNonNormalExif &&
                    finalW > 0 &&
                    finalH > TALL_WEBTOON_MIN_HEIGHT_PX &&
                    (finalH.toFloat() / finalW.toFloat()) > TALL_WEBTOON_RATIO
                val regionFriendlyFormat = !hasNonNormalExif && (
                    mimeType.isBlank() ||
                        mimeType.equals("image/jpeg", ignoreCase = true) ||
                        mimeType.equals("image/png", ignoreCase = true) ||
                        mimeType.equals("image/webp", ignoreCase = true)
                    )
                val supportsRegion = regionFriendlyFormat && (isTall || maxOf(finalW, finalH) > STANDARD_HARDWARE_MAX_PX)
                val cropBounds = if (autoCropMarginsEnabled && !isTall) {
                    detectWhiteMarginCrop(file)
                } else null
                val media = DecodedReaderMedia(
                    bitmap = bmp,
                    animatedDrawable = null,
                    file = file,
                    sourceWidth = finalW,
                    sourceHeight = finalH,
                    isTallWebtoon = isTall,
                    supportsRegionTiling = supportsRegion,
                    fileLastModified = modNow,
                    fileLength = lenNow,
                    cropBounds = cropBounds,
                )
                pageMediaCache.put(key, media)
                media
            }
        }

    /** Lazily computes scanner white-margin crop bounds for an already-loaded page when user toggles Auto-Crop ON. */
    suspend fun computeCropBoundsForFile(file: File): NormalizedCropRect? = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 64L) return@withContext null
        detectWhiteMarginCrop(file)
    }

    /**
     * Lightweight scanner white-margin detector (~3ms on a tiny ~240px downscaled probe):
     * - Trims only uniform bright white borders (`luma >= 242`) up to 18% per side.
     * - Never crops dark/color full-bleed art pages or thin borders (< 2.5%).
     */
    private fun detectWhiteMarginCrop(file: File): NormalizedCropRect? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, 240)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val probe = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
        try {
            val w = probe.width
            val h = probe.height
            if (w < 40 || h < 40) return@runCatching null
            val pixels = IntArray(w * h)
            probe.getPixels(pixels, 0, w, 0, 0, w, h)

            fun isNearWhite(pixel: Int): Boolean {
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                return r >= 238 && g >= 238 && b >= 238
            }

            val maxTrimX = (w * 0.18f).toInt().coerceAtLeast(1)
            val maxTrimY = (h * 0.18f).toInt().coerceAtLeast(1)

            fun rowIsWhite(y: Int): Boolean {
                var nonWhite = 0
                val rowOff = y * w
                val allowed = (w * 0.02f).toInt().coerceAtLeast(1)
                for (x in 0 until w) {
                    if (!isNearWhite(pixels[rowOff + x])) {
                        if (++nonWhite > allowed) return false
                    }
                }
                return true
            }

            fun colIsWhite(x: Int): Boolean {
                var nonWhite = 0
                val allowed = (h * 0.02f).toInt().coerceAtLeast(1)
                for (y in 0 until h) {
                    if (!isNearWhite(pixels[y * w + x])) {
                        if (++nonWhite > allowed) return false
                    }
                }
                return true
            }

            var top = 0
            while (top < maxTrimY && rowIsWhite(top)) top++
            var bottom = h - 1
            while (bottom > h - 1 - maxTrimY && rowIsWhite(bottom)) bottom--
            var left = 0
            while (left < maxTrimX && colIsWhite(left)) left++
            var right = w - 1
            while (right > w - 1 - maxTrimX && colIsWhite(right)) right--

            // Leave a tiny 1% breathing margin so panel borders never touch the screen edge harshly
            val padX = (w * 0.01f).toInt()
            val padY = (h * 0.01f).toInt()
            val normLeft = ((left - padX).coerceAtLeast(0).toFloat() / w.toFloat()).coerceIn(0f, 0.18f)
            val normTop = ((top - padY).coerceAtLeast(0).toFloat() / h.toFloat()).coerceIn(0f, 0.18f)
            val normRight = ((right + 1 + padX).coerceAtMost(w).toFloat() / w.toFloat()).coerceIn(0.82f, 1f)
            val normBottom = ((bottom + 1 + padY).coerceAtMost(h).toFloat() / h.toFloat()).coerceIn(0.82f, 1f)

            val trimmedAny = normLeft >= 0.022f || normTop >= 0.022f || (1f - normRight) >= 0.022f || (1f - normBottom) >= 0.022f
            if (!trimmedAny) null else NormalizedCropRect(normLeft, normTop, normRight, normBottom)
        } finally {
            probe.recycle()
        }
    }.getOrNull()

    /** Backwards-compatible bitmap-only helper. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun decodeReaderPage(gid: Long, pageIndex: Int, file: File, maxDimensionPx: Int = STANDARD_HARDWARE_MAX_PX): Bitmap? =
        decodeReaderMedia(gid, pageIndex, file)?.bitmap

    /** Loads a cover or crops a specific SpriteRegion from a cached sprite sheet without double-storing full sheets in RAM. */
    suspend fun loadCoverOrSprite(url: String, sprite: SpriteRegion? = null): Bitmap? =
        withContext(Dispatchers.IO) {
            val sheetUrl = sprite?.sheetUrl ?: url
            if (sheetUrl.isBlank()) return@withContext null
            val cacheKey = if (sprite != null) {
                "sp:$sheetUrl:${sprite.x}:${sprite.y}:${sprite.width}:${sprite.height}"
            } else {
                "cv:$sheetUrl"
            }
            coverBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }

            // Perform decoupled single-flight download BEFORE acquiring striped decode lock so two
            // unrelated covers that hash to the same decode stripe never serialize over the network!
            val capMaxSide = sprite == null
            val sheetFile = ensureCoverSheetFile(sheetUrl) ?: return@withContext null

            val decoded = sheetDecodeLock(sheetUrl).withLock {
                coverBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withLock it }
                val firstTry = coverDecodeSemaphore.withPermit { decodeCoverFile(sheetFile, capMaxSide) }
                if (firstTry != null) return@withLock sliceAndCacheCover(firstTry, sprite, cacheKey)
                sheetFile.delete()
                null
            }
            if (decoded != null) return@withContext decoded

            // Corrupted cached file self-heal: re-fetch outside decode lock, then decode once more.
            val retryFile = ensureCoverSheetFile(sheetUrl) ?: return@withContext null
            sheetDecodeLock(sheetUrl).withLock {
                coverBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withLock it }
                val retryFull = coverDecodeSemaphore.withPermit { decodeCoverFile(retryFile, capMaxSide) }
                    ?: return@withLock null
                sliceAndCacheCover(retryFull, sprite, cacheKey)
            }
        }

    private fun sliceAndCacheCover(
        decodedSheet: Bitmap,
        sprite: SpriteRegion?,
        cacheKey: String,
    ): Bitmap? {
        val result = if (sprite != null) {
            val safeX = sprite.x.coerceIn(0, (decodedSheet.width - 1).coerceAtLeast(0))
            val safeY = sprite.y.coerceIn(0, (decodedSheet.height - 1).coerceAtLeast(0))
            val safeW = sprite.width.coerceAtMost(decodedSheet.width - safeX).coerceAtLeast(1)
            val safeH = sprite.height.coerceAtMost(decodedSheet.height - safeY).coerceAtLeast(1)
            val tile = runCatching { Bitmap.createBitmap(decodedSheet, safeX, safeY, safeW, safeH) }.getOrNull()
            if (tile == null) {
                decodedSheet.recycle()
                return null
            }
            if (tile !== decodedSheet) {
                decodedSheet.recycle()
            }
            tile
        } else {
            decodedSheet
        }
        coverBitmapCache.put(cacheKey, result)
        return result
    }

    /**
     * Gently prewarms the first screen of gallery covers into disk cache in the background
     * immediately after a list page arrives (0 Image Limits cost, single-flight deduplicated with UI).
     */
    fun prewarmCoverUrls(urls: List<String>, maxCount: Int = 10) {
        val targets = urls.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(maxCount)
            .toList()
        if (targets.isEmpty()) return
        coverPrewarmJob?.cancel()
        coverPrewarmJob = engineScope.launch {
            for (u in targets) {
                if (coverBitmapCache.get("cv:$u")?.takeIf { !it.isRecycled } != null) continue
                val hash = sha1(u)
                val cachedFile = File(coverCacheDir, "$hash.img")
                if (cachedFile.exists() && cachedFile.length() > 64L) continue
                launch {
                    coverPrewarmSemaphore.withPermit {
                        runCatching { ensureCoverSheetFile(u) }
                    }
                }
            }
        }
    }

    private fun cancelInFlightCoverDownloads() {
        coverPrewarmJob?.cancel()
        coverPrewarmJob = null
        val snapshot = inFlightCoverDownloads.values.toList()
        inFlightCoverDownloads.clear()
        snapshot.forEach { it.cancel() }
    }

    /** Saves already-downloaded cover/sprite bytes into disk cache with 150MB LRU cap. */
    suspend fun putCoverSheetBytes(url: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        if (url.isBlank() || bytes.size <= 64) return@withContext
        val hash = sha1(url)
        sheetDownloadLock(hash).withLock {
            val file = File(coverCacheDir, "$hash.img")
            val tmp = File(coverCacheDir, "$hash.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            maybeTrimCoverDiskCache()
        }
    }

    /**
     * Pre-slices ALL tiles across ALL sprite sheets in [entries] (supports 40-thumb / multi-sheet pages!),
     * safely guarding `tile === full` so single-tile sheets NEVER recycle a cached bitmap!
     */
    suspend fun preSliceSpriteSheet(entries: List<PageTokenEntry>): Int = withContext(Dispatchers.IO) {
        val grouped = entries.mapNotNull { it.sprite }.groupBy { it.sheetUrl }
        if (grouped.isEmpty()) return@withContext 0
        var totalCount = 0
        for ((sheetUrl, sprites) in grouped) {
            if (sheetUrl.isBlank()) continue
            totalCount += sheetDecodeLock(sheetUrl).withLock {
                val missing = sprites.filter { sp ->
                    val key = "sp:$sheetUrl:${sp.x}:${sp.y}:${sp.width}:${sp.height}"
                    coverBitmapCache.get(key)?.takeIf { !it.isRecycled } == null
                }
                if (missing.isEmpty()) return@withLock sprites.size
                val sheetFile = ensureCoverSheetFile(sheetUrl) ?: return@withLock (sprites.size - missing.size)
                var full = coverDecodeSemaphore.withPermit { decodeCoverFile(sheetFile, capMaxSide = false) }
                if (full == null) {
                    sheetFile.delete()
                    val retryFile = ensureCoverSheetFile(sheetUrl) ?: return@withLock (sprites.size - missing.size)
                    full = coverDecodeSemaphore.withPermit { decodeCoverFile(retryFile, capMaxSide = false) }
                }
                val decodedSheet = full ?: return@withLock (sprites.size - missing.size)

                var count = sprites.size - missing.size
                var reusedFull = false
                try {
                    for (sp in missing) {
                        val key = "sp:$sheetUrl:${sp.x}:${sp.y}:${sp.width}:${sp.height}"
                        val safeX = sp.x.coerceIn(0, (decodedSheet.width - 1).coerceAtLeast(0))
                        val safeY = sp.y.coerceIn(0, (decodedSheet.height - 1).coerceAtLeast(0))
                        val safeW = sp.width.coerceAtMost(decodedSheet.width - safeX).coerceAtLeast(1)
                        val safeH = sp.height.coerceAtMost(decodedSheet.height - safeY).coerceAtLeast(1)
                        runCatching { Bitmap.createBitmap(decodedSheet, safeX, safeY, safeW, safeH) }.getOrNull()?.let { tile ->
                            if (tile === decodedSheet) reusedFull = true
                            coverBitmapCache.put(key, tile)
                            count++
                        }
                    }
                } finally {
                    if (!reusedFull) decodedSheet.recycle()
                }
                count
            }
        }
        totalCount
    }

    private fun hasNonNormalExifOrientation(file: File): Boolean = runCatching {
        val orientation = ExifInterface(file).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
        orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED
    }.getOrDefault(false)

    private fun decodeCoverFile(file: File, capMaxSide: Boolean = false): Bitmap? = runCatching {
        // Software allocator for covers is intentional so ambient color extraction (`getPixel`) works!
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (capMaxSide) {
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > COVER_MAX_PX) {
                    val scale = COVER_MAX_PX.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }
    }.getOrNull() ?: runCatching {
        if (!capMaxSide) {
            BitmapFactory.decodeFile(file.absolutePath)
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, COVER_MAX_PX)
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }
    }.getOrNull()

    suspend fun computeStorageUsage(): StorageUsageStats = withContext(Dispatchers.IO) {
        val coverBytes = coverCacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        val readerBytes = readerCacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        val offlineBytes = downloadManager.totalDiskBytes()
        StorageUsageStats(
            coverCacheBytes = coverBytes,
            readerCacheBytes = readerBytes,
            offlineDownloadsBytes = offlineBytes,
        )
    }

    fun clearCoverCacheOnly() {
        cancelInFlightCoverDownloads()
        coverBitmapCache.evictAll()
        coverCacheDir.listFiles()?.forEach { it.delete() }
        settings.clearBrowseSnapshot()
    }

    fun clearReaderPageCacheOnly() {
        pageMediaCache.evictAll()
        regionTileCache.evictAll()
        clearRegionDecodersAsync()
        readerPipeline.clearDiskCache()
    }

    fun clearAllCaches() {
        cancelInFlightCoverDownloads()
        coverBitmapCache.evictAll()
        pageMediaCache.evictAll()
        regionTileCache.evictAll()
        clearRegionDecodersAsync()
        readerPipeline.clearDiskCache()
        coverCacheDir.listFiles()?.forEach { it.delete() }
        settings.clearBrowseSnapshot()
        transport.hathHealth.clear()
        readerPipeline.resetOriginGpCircuit()
        persistExecutor.execute {
            runCatching { hathHealthFile.delete() }
        }
    }

    private suspend fun ensureCoverSheetFile(url: String): File? {
        val hash = sha1(url)
        val file = File(coverCacheDir, "$hash.img")
        if (file.exists() && file.length() > 64L) {
            val now = System.currentTimeMillis()
            if (now - file.lastModified() > 60_000L) {
                file.setLastModified(now)
            }
            return file
        }
        val deferred = inFlightCoverDownloads.compute(hash) { _, existing ->
            if (existing != null && !existing.isCompleted) {
                existing
            } else {
                engineScope.async {
                    coverNetworkSemaphore.withPermit {
                        sheetDownloadLock(hash).withLock {
                            if (file.exists() && file.length() > 64L) return@withLock file
                            var bytes: ByteArray? = null
                            repeat(2) {
                                if (bytes != null) return@repeat
                                val candidate = try {
                                    apiClient.fetchCoverBytes(url)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (_: Throwable) {
                                    null
                                }
                                if (candidate != null && candidate.size > 64) {
                                    bytes = candidate
                                }
                            }
                            val valid = bytes ?: return@withLock null
                            val tmp = File(coverCacheDir, "$hash.tmp")
                            tmp.writeBytes(valid)
                            if (!tmp.renameTo(file)) {
                                tmp.copyTo(file, overwrite = true)
                                tmp.delete()
                            }
                            maybeTrimCoverDiskCache()
                            file
                        }
                    }
                }
            }
        }!!
        deferred.invokeOnCompletion { inFlightCoverDownloads.remove(hash, deferred) }
        return deferred.await()
    }

    private fun maybeTrimCoverDiskCache() {
        if (coverTrimCounter.incrementAndGet() % 25 != 0) return
        val files = coverCacheDir.listFiles { f -> f.isFile && f.name.endsWith(".img") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_COVER_DISK_BYTES) return
        val target = (MAX_COVER_DISK_BYTES * 0.8).toLong()
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= target) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        val longest = maxOf(width, height)
        while (longest / sample > maxSide) {
            sample *= 2
        }
        return sample
    }

    private fun sha1(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_COVER_DISK_BYTES = 150L * 1024L * 1024L
        private const val STANDARD_HARDWARE_MAX_PX = 3840
        private const val ANIMATED_MAX_PX = 1920
        private const val COVER_MAX_PX = 640
        private const val TALL_BASE_PREVIEW_MAX_PX = 2048
        private const val TALL_WEBTOON_MIN_HEIGHT_PX = 2600
        private const val TALL_WEBTOON_RATIO = 2.5f
        private const val IP_WARMUP_MIN_INTERVAL_MS = 5L * 60L * 1_000L
        private const val DYNAMIC_IP_REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1_000L
        private const val DYNAMIC_IP_EMPTY_RETRY_MS = 60L * 60L * 1_000L
        private const val DYNAMIC_IP_TTL_MS = 14L * 24L * 60L * 60L * 1_000L
    }
}
