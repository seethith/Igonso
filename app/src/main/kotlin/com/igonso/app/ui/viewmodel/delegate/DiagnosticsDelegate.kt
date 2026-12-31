package com.igonso.app.ui.viewmodel.delegate

import android.os.Build
import com.igonso.app.BuildConfig
import com.igonso.app.IgonsoApplication
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.ui.viewmodel.NetworkLabUiState
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.network.EhBatchCoverAudit
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhDiagnosticReportFormatter
import com.igonso.eh.network.EhDirectMatrixProber
import com.igonso.eh.network.EhDohProber
import com.igonso.eh.network.EhGalleryBenchSlice
import com.igonso.eh.network.EhNewVsPopularAudit
import com.igonso.eh.network.EhNlHopRecord
import com.igonso.eh.network.EhNlProtocolAudit
import com.igonso.eh.network.EhPtokenAudit
import com.igonso.eh.network.EhSimulatedReadingAudit
import com.igonso.eh.network.EhSpriteAudit
import com.igonso.eh.network.EhSpriteCdnAudit
import com.igonso.eh.network.EhSpriteCdnSample
import com.igonso.eh.pipeline.EhBenchmarkReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.TimeUnit

internal class DiagnosticsDelegate(
    private val engine: IgonsoEngine,
    private val scope: CoroutineScope,
    private val _lab: MutableStateFlow<NetworkLabUiState>,
    private val browseItemsProvider: () -> List<GallerySummary>,
    private val onRefreshBrowse: () -> Unit,
    private val onClearAllCachesBeforeDisk: () -> Unit,
    private val onRefreshStorageUsage: () -> Unit,
) {
    fun scanDirectIpMatrix(thenRefreshBrowse: Boolean = false) {
        scope.launch {
            _lab.update { it.copy(isScanningMatrix = true, statusBanner = "Step 1: 正在并发扫描 15 个内置直连 IP...") }
            val results = EhDirectMatrixProber.probeAllBuiltinHosts(
                ranker = engine.transport.ipRanker,
                sniLess = _lab.value.config.sniBypassEnabled,
            )
            val reachable = results.count { it.reachable }
            _lab.update {
                it.copy(
                    isScanningMatrix = false,
                    matrixResults = results,
                    statusBanner = "Step 1 完成：$reachable/${results.size} 个直连 IP 可达，已置顶最快 IP",
                )
            }
            if (thenRefreshBrowse) onRefreshBrowse()
        }
    }

    fun probeSpecificSite(site: EhSite) {
        scope.launch {
            _lab.update { it.copy(isProbing = true, statusBanner = "正在探测 ${site.displayName}...") }
            val result = engine.apiClient.probeControlPlane(targetSite = site)
            _lab.update {
                it.copy(
                    isProbing = false,
                    probeResult = result,
                    ehProbeResult = if (site == EhSite.E_HENTAI) result else it.ehProbeResult,
                    exProbeResult = if (site == EhSite.EX_HENTAI) result else it.exProbeResult,
                    statusBanner = when {
                        result.reachable -> "${site.displayName} 可达：${result.latencyMs}ms，解析 ${result.galleryCountParsed} 本"
                        result.sadPanda -> "${site.displayName} 源站已通 (${result.latencyMs}ms)，Sad Panda 需里站 Cookie"
                        else -> "${site.displayName} 探测失败：${result.error}"
                    },
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runControlPlaneProbe() = probeSpecificSite(_lab.value.config.site)

    fun runBatchCoverAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingCover = true, statusBanner = "Step 4: 正在并发测速 5 张封面...") }
            val audit = executeBatchCoverAudit()
            _lab.update {
                it.copy(
                    isTestingCover = false,
                    coverAudit = audit,
                    statusBanner = "Step 4 封面并发测速：${audit.succeeded}/${audit.attempted} 成功，总 ${audit.totalWallMs}ms，均 ${audit.avgMs}ms",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runSpriteAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingSprite = true, statusBanner = "Step 5: 正在测试 #gdt 雪碧图下载与切片裁剪...") }
            val audit = executeSpriteAudit()
            _lab.update {
                it.copy(
                    isTestingSprite = false,
                    spriteAudit = audit,
                    statusBanner = if (audit.ok) {
                        "Step 5 雪碧图成功：${audit.bytes / 1024}KB / ${audit.downloadMs}ms，裁 ${audit.croppedCount} 张 (${audit.cropMs}ms) @ ${audit.sheetHost}"
                    } else {
                        "Step 5 雪碧图失败：${audit.error}"
                    },
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runPtokenAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingPtoken = true, statusBanner = "Step 6: 正在测试跨页 ptoken 索引与 showpage 自动提取...") }
            val audit = executePtokenAudit()
            _lab.update {
                it.copy(
                    isTestingPtoken = false,
                    ptokenAudit = audit,
                    statusBanner = "Step 6 跨页 ptoken：${audit.resolvedCount}/${audit.checkedPages.size} 成功 (${audit.elapsedMs}ms)",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runDohAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingDoh = true, statusBanner = "Step 8: 正在体检全部 DoH 通道...") }
            val probes = EhDohProber.probeAllDohServers()
            _lab.update {
                it.copy(
                    isTestingDoh = false,
                    dohProbes = probes,
                    statusBanner = "Step 8 DoH 体检完成：${probes.count { it.ok }}/${probes.size} 可达",
                )
            }
        }
    }

    fun runNlProtocolAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingNl = true, statusBanner = "Step 9: 正在实测 E 站单 nl vs 累计 nl 换源效果...") }
            val audit = executeNlProtocolAudit()
            _lab.update {
                it.copy(
                    isTestingNl = false,
                    nlAudit = audit,
                    statusBanner = if (audit.ok) {
                        "Step 9 完成：单nl独立节点=${audit.singleUniqueNodes}，累计nl独立节点=${audit.cumulativeUniqueNodes}"
                    } else {
                        "Step 9 失败：${audit.error}"
                    },
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runNewVsPopularAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingNewVsPopular = true, statusBanner = "Step 10: 正在对照压测首页新本 vs 热门经典本...") }
            val audit = executeNewVsPopularAudit()
            _lab.update {
                it.copy(
                    isTestingNewVsPopular = false,
                    newVsPopularAudit = audit,
                    statusBanner = "Step 10 完成：新本=${audit.newGallery?.successCount ?: 0}/5，热门=${audit.popularGallery?.successCount ?: 0}/5",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runSpriteCdnAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingSpriteCdn = true, statusBanner = "Step 11: 正在抽测 3 本画廊的官方雪碧图 CDN...") }
            val audit = executeSpriteCdnAudit()
            _lab.update {
                it.copy(
                    isTestingSpriteCdn = false,
                    spriteCdnAudit = audit,
                    statusBanner = "Step 11 雪碧图专项：${audit.okCount}/${audit.samples.size} 成功",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runSimulatedReadingAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingSimReading = true, statusBanner = "Step 12: 正在模拟真人连翻 15 页阅读（每页停留 1.5s）...") }
            val audit = executeSimulatedReadingAudit()
            val hitPct = if (audit.pagesSimulated > 0) audit.instantHitCount * 100 / audit.pagesSimulated else 0
            _lab.update {
                it.copy(
                    isTestingSimReading = false,
                    simReadingAudit = audit,
                    statusBanner = "Step 12 完成：${audit.successCount}/${audit.pagesSimulated}成功 · 0ms瞬切 ${hitPct}% · 体感均等 ${audit.avgPerceivedWaitMs}ms",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runAdvancedDiagnosticSuite() {
        if (_lab.value.isRunningAdvancedSuite || _lab.value.isRunningFullSuite) return
        scope.launch {
            _lab.update { it.copy(isRunningAdvancedSuite = true, statusBanner = "[Step 9/12] nl 换源协议实效审计...") }
            val nl = executeNlProtocolAudit()
            _lab.update { it.copy(nlAudit = nl, statusBanner = "[Step 10/12] 首页新本 vs 热门经典本对照压测...") }
            val nvp = executeNewVsPopularAudit()
            _lab.update { it.copy(newVsPopularAudit = nvp, statusBanner = "[Step 11/12] 3 本画廊官方雪碧图 CDN 审计...") }
            val sc = executeSpriteCdnAudit()
            _lab.update { it.copy(spriteCdnAudit = sc, statusBanner = "[Step 12/12] 15 页真人模拟阅读体感压测（约 25 秒）...") }
            val sr = executeSimulatedReadingAudit()
            _lab.update {
                it.copy(
                    isRunningAdvancedSuite = false,
                    simReadingAudit = sr,
                    statusBanner = "进阶 4 项 (Step 9-12) 全部完成！点击「复制完整报告」即可包含全部 12 项结果。",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runFullDevDiagnosticSuite() {
        if (_lab.value.isRunningFullSuite || _lab.value.isRunningAdvancedSuite) return
        scope.launch {
            _lab.update { it.copy(isRunningFullSuite = true, statusBanner = "[1/12] 扫描内置直连 IP 矩阵...") }
            val matrix = EhDirectMatrixProber.probeAllBuiltinHosts(
                ranker = engine.transport.ipRanker,
                sniLess = _lab.value.config.sniBypassEnabled,
            )
            _lab.update { it.copy(matrixResults = matrix, statusBanner = "[2-3/12] 探测表站与里站控制面...") }

            val ehProbe = engine.apiClient.probeControlPlane(EhSite.E_HENTAI)
            val exProbe = engine.apiClient.probeControlPlane(EhSite.EX_HENTAI)
            val prev = engine.transport.config
            _lab.update {
                it.copy(
                    ehProbeResult = ehProbe,
                    exProbeResult = exProbe,
                    probeResult = if (prev.site == EhSite.E_HENTAI) ehProbe else exProbe,
                    statusBanner = "[4/12] 5 张封面并发拉取与解码测速...",
                )
            }

            val coverAudit = executeBatchCoverAudit()
            _lab.update { it.copy(coverAudit = coverAudit, statusBanner = "[5/12] 雪碧图下载与裁剪专项测速...") }

            val spriteAudit = executeSpriteAudit()
            _lab.update { it.copy(spriteAudit = spriteAudit, statusBanner = "[6/12] 跨页 ptoken 索引与 showpage 提取审计...") }

            val ptokenAudit = executePtokenAudit()
            _lab.update { it.copy(ptokenAudit = ptokenAudit, statusBanner = "[7/12] 8 页端到端阅读管线压测...") }

            var benchReport: EhBenchmarkReport? = null
            var benchErr = ""
            try {
                val target = pickSampleGallery(minPages = 8)
                    ?: throw IllegalStateException("未获取到可压测画廊")
                val detail = engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0)
                benchReport = engine.readerPipeline.runBenchmark(detail, maxPages = 8, clearCacheFirst = true)
            } catch (e: Exception) {
                benchErr = e.message ?: e::class.java.simpleName
            }
            _lab.update {
                it.copy(
                    benchmarkReport = benchReport ?: it.benchmarkReport,
                    benchmarkError = benchErr,
                    statusBanner = "[8/12] 全部 DoH 通道体检...",
                )
            }

            val dohProbes = EhDohProber.probeAllDohServers()
            _lab.update { it.copy(dohProbes = dohProbes, statusBanner = "[9/12] nl 换源协议实效审计...") }

            val nl = executeNlProtocolAudit()
            _lab.update { it.copy(nlAudit = nl, statusBanner = "[10/12] 首页新本 vs 热门经典本对照压测...") }

            val nvp = executeNewVsPopularAudit()
            _lab.update { it.copy(newVsPopularAudit = nvp, statusBanner = "[11/12] 3 本画廊官方雪碧图 CDN 审计...") }

            val sc = executeSpriteCdnAudit()
            _lab.update { it.copy(spriteCdnAudit = sc, statusBanner = "[12/12] 15 页真人模拟阅读体感压测（约 25 秒）...") }

            val sr = executeSimulatedReadingAudit()
            _lab.update {
                it.copy(
                    isRunningFullSuite = false,
                    simReadingAudit = sr,
                    statusBanner = "全部 12 项深度体检完成！点「复制完整报告」一次粘贴即可（已精简不截断）。",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runLiveEngineBenchmark() {
        scope.launch {
            _lab.update {
                it.copy(
                    isBenchmarking = true,
                    benchmarkError = "",
                    statusBanner = "Step 7: 正在运行 8 页端到端阅读管线压测...",
                )
            }
            runCatching {
                val target = pickSampleGallery(minPages = 8)
                    ?: throw IllegalStateException("当前线路未获取到可测试画廊")
                val detail = engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0)
                engine.readerPipeline.runBenchmark(detail, maxPages = 8, clearCacheFirst = true)
            }.onSuccess { report ->
                _lab.update {
                    it.copy(
                        isBenchmarking = false,
                        benchmarkReport = report,
                        statusBanner = "压测完成：${report.successCount}/${report.pagesTested} 页成功，P50 ${report.p50PageMs}ms / P90 ${report.p90PageMs}ms，nl×${report.totalNlSwitches}",
                    )
                }
                refreshLabTelemetry()
            }.onFailure { err ->
                _lab.update {
                    it.copy(
                        isBenchmarking = false,
                        benchmarkError = err.message ?: err::class.java.simpleName,
                        statusBanner = "压测失败：${err.message}",
                    )
                }
                refreshLabTelemetry()
            }
        }
    }

    fun buildCopyableDiagnosticReport(filesDir: File? = null): String {
        val state = _lab.value
        val device = "${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val crashSummary = filesDir?.let { dir ->
            val f = File(dir, IgonsoApplication.CRASH_LOG_NAME)
            if (f.exists()) f.readText().lines().take(3).joinToString(" | ") else ""
        }.orEmpty()
        return EhDiagnosticReportFormatter.buildMarkdownReport(
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            deviceSummary = device,
            config = state.config,
            authCookie = state.authCookie,
            dohCircuitOpen = engine.transport.dohDns.isDohCircuitOpen(),
            matrixResults = state.matrixResults,
            ehProbe = state.ehProbeResult,
            exProbe = state.exProbeResult,
            coverAudit = state.coverAudit,
            spriteAudit = state.spriteAudit,
            ptokenAudit = state.ptokenAudit,
            benchmark = state.benchmarkReport,
            dohProbes = state.dohProbes,
            nlAudit = state.nlAudit,
            newVsPopularAudit = state.newVsPopularAudit,
            spriteCdnAudit = state.spriteCdnAudit,
            simReadingAudit = state.simReadingAudit,
            traces = engine.transport.diagnostics.snapshot(),
            hathNodes = engine.transport.hathHealth.snapshot(),
            cooledClusters = engine.transport.hathHealth.cooledClustersSnapshot(),
            cooledClientIdsCount = engine.transport.hathHealth.activeCooledClientIdsCount(),
            metrics = engine.readerPipeline.metricsSnapshot(),
            lastCrashSummary = crashSummary,
        )
    }

    fun clearDiagnosticLogs() {
        engine.transport.diagnostics.clear()
        _lab.update { it.copy(statusBanner = "已清空网络追踪日志") }
    }

    fun resetHathNodeHealth() {
        engine.transport.hathHealth.clear()
        engine.transport.ipRanker.clear()
        refreshLabTelemetry()
        _lab.update { it.copy(statusBanner = "已重置 H@H 节点冷却表与 IP 测速排序") }
    }

    fun clearAllCaches(onDone: (() -> Unit)? = null) {
        onClearAllCachesBeforeDisk()
        scope.launch {
            withContext(Dispatchers.IO) {
                engine.clearAllCaches()
                engine.transport.ipRanker.clear()
            }
            refreshLabTelemetry()
            onRefreshStorageUsage()
            _lab.update { it.copy(statusBanner = "已清理图片缓存、IP 排序与 H@H 节点黑名单") }
            onDone?.invoke()
        }
    }

    fun refreshLabTelemetry() {
        _lab.update {
            it.copy(
                hathNodes = engine.transport.hathHealth.snapshot(),
                pipelineMetrics = engine.readerPipeline.metricsSnapshot(),
            )
        }
    }

    private suspend fun pickSampleGallery(minPages: Int = 1): GallerySummary? {
        val cached = browseItemsProvider()
        val pool = if (cached.isNotEmpty()) cached else runCatching {
            engine.apiClient.fetchGalleryList(SearchQuery()).items
        }.getOrDefault(emptyList())
        return pool.firstOrNull { it.pages >= minPages } ?: pool.firstOrNull()
    }

    private suspend fun executeBatchCoverAudit(): EhBatchCoverAudit = coroutineScope {
        val list = browseItemsProvider().ifEmpty {
            runCatching { engine.apiClient.fetchGalleryList(SearchQuery()).items }.getOrDefault(emptyList())
        }.filter { it.coverUrl.isNotBlank() }.take(5)
        if (list.isEmpty()) {
            return@coroutineScope EhBatchCoverAudit(0, 0, 0, 0, 0, listOf("未获取到可测封面列表"))
        }
        val wallStart = System.nanoTime()
        val results = list.mapIndexed { idx, g ->
            async(Dispatchers.IO) {
                val t0 = System.nanoTime()
                runCatching {
                    val bytes = engine.apiClient.fetchCoverBytes(g.coverUrl)
                    val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                    Triple(true, bytes.size.toLong(), "C${idx + 1} #${g.gid}: ${bytes.size / 1024}KB / ${ms}ms") to ms
                }.getOrElse { e ->
                    val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                    Triple(false, 0L, "C${idx + 1} #${g.gid}: ERR ${e.message} (${ms}ms)") to ms
                }
            }
        }.awaitAll()
        val wallMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - wallStart)
        val okCount = results.count { it.first.first }
        val totalBytes = results.sumOf { it.first.second }
        val avgMs = results.map { it.second }.average().toLong()
        EhBatchCoverAudit(
            attempted = list.size,
            succeeded = okCount,
            totalWallMs = wallMs,
            avgMs = avgMs,
            totalBytes = totalBytes,
            details = results.map { it.first.third },
        )
    }

    private suspend fun executeSpriteAudit(): EhSpriteAudit {
        val target = pickSampleGallery(minPages = 4)
            ?: return EhSpriteAudit(false, 0, "", "", false, 0, 0, 0, 0, false, "未获取到画廊")
        var detail = runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0) }
            .getOrElse { e ->
                return EhSpriteAudit(false, target.gid, "", "", false, 0, 0, 0, 0, false, "详情拉取失败: ${e.message}")
            }
        var sprites = detail.pageTokens.mapNotNull { it.sprite }.take(4)
        if (sprites.isEmpty()) {
            return EhSpriteAudit(false, target.gid, "", "", false, 0, 0, 0, 0, false, "该画廊未使用雪碧图或未解析到坐标")
        }
        var sheetUrl = sprites.first().sheetUrl
        var sheetHost = sheetUrl.toHttpUrlOrNull()?.host.orEmpty()
        var isHath = EhBuiltinHosts.isHathHost(sheetHost)
        var retried = false

        val t0 = System.nanoTime()
        var bytes = runCatching { engine.apiClient.fetchCoverBytes(sheetUrl) }.getOrNull()
        if (bytes == null || bytes.size <= 64) {
            retried = true
            runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0, forceRefresh = true) }.getOrNull()?.let { fresh ->
                detail = fresh
                sprites = fresh.pageTokens.mapNotNull { it.sprite }.take(4)
                sprites.firstOrNull()?.let {
                    sheetUrl = it.sheetUrl
                    sheetHost = sheetUrl.toHttpUrlOrNull()?.host.orEmpty()
                    isHath = EhBuiltinHosts.isHathHost(sheetHost)
                    bytes = runCatching { engine.apiClient.fetchCoverBytes(sheetUrl) }.getOrNull()
                }
            }
        }
        val dlMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        val raw = bytes
        if (raw == null || raw.size <= 64) {
            return EhSpriteAudit(false, target.gid, sheetUrl, sheetHost, isHath, dlMs, 0, 0, 0, retried, "雪碧图下载失败")
        }
        engine.putCoverSheetBytes(sheetUrl, raw)
        val cropStart = System.nanoTime()
        var cropped = 0
        for (sp in sprites) {
            if (engine.loadCoverOrSprite(sp.sheetUrl, sp) != null) cropped++
        }
        val cropMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cropStart)
        return EhSpriteAudit(
            ok = cropped > 0,
            gid = target.gid,
            sheetUrl = sheetUrl,
            sheetHost = sheetHost,
            isHathHosted = isHath,
            downloadMs = dlMs,
            bytes = raw.size,
            croppedCount = cropped,
            cropMs = cropMs,
            retriedFreshDetail = retried,
            error = if (cropped > 0) "" else "雪碧图解码或裁剪返回空",
        )
    }

    private suspend fun executePtokenAudit(): EhPtokenAudit {
        val target = pickSampleGallery(minPages = 25) ?: pickSampleGallery(minPages = 2)
            ?: return EhPtokenAudit(false, 0, 0, emptyList(), 0, 0, false, listOf("未获取到画廊"))
        val t0 = System.nanoTime()
        val detail = runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0) }
            .getOrElse { e ->
                return EhPtokenAudit(false, target.gid, 0, emptyList(), 0, 0, false, listOf("详情失败: ${e.message}"))
            }
        engine.readerPipeline.seedGalleryDetail(detail)
        val total = detail.pages.coerceAtLeast(detail.pageTokens.size).coerceAtLeast(1)
        val stride = detail.previewsPerPage.coerceAtLeast(20)
        val probes = buildList {
            add(1)
            if (total >= stride) add(stride)
            if (total >= stride + 1) add(stride + 1)
            if (total >= stride * 2 + 1) add(stride * 2 + 1)
            if (total > 1 && total !in this) add(total)
        }
        var ok = 0
        var harvested = false
        val lines = mutableListOf<String>()
        for (p in probes) {
            runCatching {
                val tok = engine.readerPipeline.ensurePageToken(detail.gid, detail.token, p)
                if (p == 1) {
                    val meta = engine.readerPipeline.ensureResolvedMeta(detail.gid, detail.token, 1)
                    harvested = meta.nextPagePtoken != null
                }
                ok++
                lines += "P$p -> $tok (OK)"
            }.onFailure { e ->
                lines += "P$p -> ERR: ${e.message}"
            }
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        return EhPtokenAudit(
            ok = ok == probes.size,
            gid = detail.gid,
            totalPages = total,
            checkedPages = probes,
            resolvedCount = ok,
            elapsedMs = elapsedMs,
            harvestedViaShowpage = harvested,
            details = lines,
        )
    }

    private suspend fun executeNlProtocolAudit(): EhNlProtocolAudit {
        val target = pickSampleGallery(minPages = 4)
            ?: return EhNlProtocolAudit(false, 0, 1, 0, 0, emptyList(), "未获取到测试画廊")
        val detail = runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0) }
            .getOrElse { e -> return EhNlProtocolAudit(false, target.gid, 1, 0, 0, emptyList(), e.message.orEmpty()) }
        val p1Tok = detail.pageTokens.firstOrNull { it.pageIndex == 1 }?.ptoken
            ?: return EhNlProtocolAudit(false, target.gid, 1, 0, 0, emptyList(), "缺少 P1 ptoken")

        val hops = mutableListOf<EhNlHopRecord>()
        return try {
            val t0 = System.nanoTime()
            val initSrc = engine.apiClient.resolvePageSource(detail.gid, p1Tok, 1, nlChain = emptyList())
            val initNode = engine.transport.hathHealth.nodeKeyFor(initSrc.imageUrl)
            val initNl = initSrc.reloadNl.orEmpty()
            hops += EhNlHopRecord("INITIAL", emptyList(), initNode, initNl, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0))

            val singleNodes = linkedSetOf(initNode)
            var curNl = initNl
            repeat(3) {
                if (curNl.isBlank()) return@repeat
                val ts = System.nanoTime()
                val res = engine.apiClient.resolvePageSource(detail.gid, p1Tok, 1, nlChain = listOf(curNl))
                val node = engine.transport.hathHealth.nodeKeyFor(res.imageUrl)
                val next = res.reloadNl.orEmpty()
                singleNodes.add(node)
                hops += EhNlHopRecord("SINGLE_NL", listOf(curNl), node, next, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - ts))
                curNl = next
            }

            val cumNodes = linkedSetOf(initNode)
            val chain = linkedSetOf<String>()
            var nextCumNl = initNl
            repeat(3) {
                if (nextCumNl.isBlank()) return@repeat
                chain.add(nextCumNl)
                val ts = System.nanoTime()
                val res = engine.apiClient.resolvePageSource(detail.gid, p1Tok, 1, nlChain = chain.toList())
                val node = engine.transport.hathHealth.nodeKeyFor(res.imageUrl)
                val next = res.reloadNl.orEmpty()
                cumNodes.add(node)
                hops += EhNlHopRecord("CUMULATIVE_NL", chain.toList(), node, next, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - ts))
                nextCumNl = next
            }

            EhNlProtocolAudit(
                ok = true,
                gid = detail.gid,
                pageIndex = 1,
                singleUniqueNodes = singleNodes.size,
                cumulativeUniqueNodes = cumNodes.size,
                hops = hops,
            )
        } catch (e: Exception) {
            EhNlProtocolAudit(false, detail.gid, 1, 0, 0, hops, e.message ?: e::class.java.simpleName)
        }
    }

    private suspend fun executeNewVsPopularAudit(): EhNewVsPopularAudit {
        suspend fun benchOne(label: String, tab: SearchTab): EhGalleryBenchSlice? {
            val list = runCatching { engine.apiClient.fetchGalleryList(SearchQuery(tab = tab)).items }.getOrDefault(emptyList())
            val pick = list.firstOrNull { it.pages >= 5 } ?: list.firstOrNull() ?: return null
            return try {
                val detail = engine.apiClient.fetchGalleryDetail(pick.gid, pick.token, 0)
                val rep = engine.readerPipeline.runBenchmark(detail, maxPages = 5, clearCacheFirst = true)
                val count404 = rep.errors.count { it.contains("404") }
                EhGalleryBenchSlice(
                    label = label,
                    gid = pick.gid,
                    successCount = rep.successCount,
                    totalPages = rep.pagesTested,
                    http404Count = count404,
                    avgMs = rep.avgPageMs,
                    nlSwitches = rep.totalNlSwitches,
                    errorSummary = rep.errors.take(2).joinToString("; "),
                )
            } catch (e: Exception) {
                EhGalleryBenchSlice(label, pick.gid, 0, 5, 0, 0, 0, e.message.orEmpty())
            }
        }
        val newSlice = benchOne("首页新本", SearchTab.FRONT)
        val popSlice = benchOne("热门经典本", SearchTab.POPULAR)
        return EhNewVsPopularAudit(newSlice, popSlice)
    }

    private suspend fun executeSpriteCdnAudit(): EhSpriteCdnAudit {
        val list = browseItemsProvider().ifEmpty {
            runCatching { engine.apiClient.fetchGalleryList(SearchQuery()).items }.getOrDefault(emptyList())
        }.take(3)
        val samples = mutableListOf<EhSpriteCdnSample>()
        for (g in list) {
            val detail = runCatching { engine.apiClient.fetchGalleryDetail(g.gid, g.token, 0) }.getOrNull()
            val sprites = detail?.pageTokens?.mapNotNull { it.sprite }?.take(4).orEmpty()
            val sheetUrl = sprites.firstOrNull()?.sheetUrl
            if (sheetUrl.isNullOrBlank()) {
                samples += EhSpriteCdnSample(g.gid, "-", false, "-", false, false, 0, 0, 0, error = "无雪碧图")
                continue
            }
            val host = sheetUrl.toHttpUrlOrNull()?.host.orEmpty()
            val isOfficial3 = EhBuiltinHosts.isOfficialSpriteHathCdn(host)
            val resolvedIp = runCatching {
                withContext(Dispatchers.IO) {
                    engine.transport.dohDns.lookup(host).firstOrNull()?.hostAddress.orEmpty()
                }
            }.getOrDefault("")
            val blacklisted = engine.transport.hathHealth.isCooledDown(sheetUrl)
            var noSniTlsMs: Long? = null
            var withSniTlsMs: Long? = null
            if (isOfficial3 && resolvedIp.isNotBlank() && samples.isEmpty()) {
                val noSniProbe = withContext(Dispatchers.IO) {
                    EhDirectMatrixProber.probeSingleIp(host, resolvedIp, sniLess = true, timeoutMs = 4_000)
                }
                val withSniProbe = withContext(Dispatchers.IO) {
                    EhDirectMatrixProber.probeSingleIp(host, resolvedIp, sniLess = false, timeoutMs = 4_000)
                }
                noSniTlsMs = if (noSniProbe.reachable) noSniProbe.tcpMs + noSniProbe.tlsMs else -1L
                withSniTlsMs = if (withSniProbe.reachable) withSniProbe.tcpMs + withSniProbe.tlsMs else -1L
            }
            val t0 = System.nanoTime()
            val dlRes = runCatching { engine.apiClient.fetchCoverBytes(sheetUrl) }
            val dlMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
            val bytes = dlRes.getOrNull()
            if (bytes == null || bytes.size <= 64) {
                val errMsg = dlRes.exceptionOrNull()?.let { "${it::class.java.simpleName}: ${it.message.orEmpty()}" }
                    ?: "下载失败"
                samples += EhSpriteCdnSample(g.gid, host, isOfficial3, resolvedIp, blacklisted, false, dlMs, 0, 0, noSniTlsMs, withSniTlsMs, errMsg)
            } else {
                engine.putCoverSheetBytes(sheetUrl, bytes)
                val tc = System.nanoTime()
                var okCrops = 0
                for (sp in sprites) {
                    if (engine.loadCoverOrSprite(sp.sheetUrl, sp) != null) okCrops++
                }
                val cropMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tc)
                samples += EhSpriteCdnSample(g.gid, host, isOfficial3, resolvedIp, blacklisted, okCrops > 0, dlMs, bytes.size, cropMs, noSniTlsMs, withSniTlsMs)
            }
        }
        return EhSpriteCdnAudit(samples)
    }

    private suspend fun executeSimulatedReadingAudit(): EhSimulatedReadingAudit {
        val popList = runCatching { engine.apiClient.fetchGalleryList(SearchQuery(tab = SearchTab.POPULAR)).items }
            .getOrDefault(emptyList())
        val pick = popList.firstOrNull { it.pages >= 15 }
            ?: browseItemsProvider().firstOrNull { it.pages >= 15 }
            ?: popList.firstOrNull()
            ?: return EhSimulatedReadingAudit(0, 0, 0, 0, 0, 0, 0, 0, listOf("未找到>=15页画廊"))

        val detail = runCatching { engine.apiClient.fetchGalleryDetail(pick.gid, pick.token, 0) }
            .getOrElse { e ->
                return EhSimulatedReadingAudit(pick.gid, 0, 0, 0, 0, 0, 0, 0, listOf("详情失败: ${e.message}"))
            }
        val count = minOf(15, detail.pages.coerceAtLeast(detail.pageTokens.size)).coerceAtLeast(1)
        withContext(Dispatchers.IO) { engine.clearReaderCacheForGallery(detail.gid) }
        engine.readerPipeline.seedGalleryDetail(detail)

        val waitTimes = mutableListOf<Long>()
        val errors = mutableListOf<String>()
        var instantHits = 0
        var totalNl = 0
        for (p in 1..count) {
            val tStart = System.nanoTime()
            engine.readerPipeline.onPageFocused(detail.gid, detail.token, p, detail.pages)
            val ramHit = engine.getCachedPageMedia(detail.gid, p)
            if (ramHit != null) {
                val wait = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tStart)
                waitTimes += wait
                if (wait <= 50L) instantHits++
            } else {
                runCatching {
                    val res = engine.readerPipeline.loadVisiblePage(detail.gid, detail.token, p)
                    engine.decodeReaderMedia(detail.gid, p, res.file)
                    totalNl += res.nlSwitchCount
                    val wait = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tStart)
                    waitTimes += wait
                    if (wait <= 50L) instantHits++
                }.onFailure { e ->
                    errors += "P$p: ${e.message ?: e::class.java.simpleName}"
                }
            }
            if (p < count) delay(1_500L)
        }
        val rt = Runtime.getRuntime()
        val heapMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        return EhSimulatedReadingAudit(
            gid = detail.gid,
            pagesSimulated = count,
            successCount = waitTimes.size,
            instantHitCount = instantHits,
            avgPerceivedWaitMs = if (waitTimes.isEmpty()) 0L else waitTimes.average().toLong(),
            maxPerceivedWaitMs = waitTimes.maxOrNull() ?: 0L,
            heapUsedMb = heapMb,
            totalNlSwitches = totalNl,
            errors = errors,
        )
    }
}
