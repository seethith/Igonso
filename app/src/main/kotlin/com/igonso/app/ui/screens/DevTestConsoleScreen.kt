package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.IgonsoApplication
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhSite
import com.igonso.eh.network.EhTraceEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DevTestConsoleScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
) {
    val lab by controller.lab.collectAsState()
    val traces by controller.traceEvents.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val traceTimeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    var onlyFailedTraces by remember { mutableStateOf(false) }
    var crashRefreshTick by remember { mutableIntStateOf(0) }
    var showCrashDialog by remember { mutableStateOf(false) }

    val suiteBusy = lab.isRunningFullSuite || lab.isRunningAdvancedSuite

    fun copyFullReportAsync(toastSuffix: String = "") {
        scope.launch {
            val report = withContext(Dispatchers.IO) {
                controller.buildCopyableDiagnosticReport(context.filesDir)
            }
            copyToClipboard(context, report)
            Toast.makeText(context, "已复制完整 12 项报告（${report.length} 字）$toastSuffix", Toast.LENGTH_SHORT).show()
        }
    }

    val lastCrashFull by produceState(initialValue = "", key1 = crashRefreshTick) {
        value = withContext(Dispatchers.IO) {
            val f = File(context.filesDir, IgonsoApplication.CRASH_LOG_NAME)
            if (f.exists()) runCatching { f.readText() }.getOrDefault("") else ""
        }
    }

    val displayedTraces = remember(traces, onlyFailedTraces) {
        if (onlyFailedTraces) traces.filter { !it.isSuccess } else traces
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = OledColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "开发测试台 (Dev Console)",
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    "12 项深度引擎体检 · DNS/TCP/TLS/nl 全链路追踪 · 一键导出报告",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                )
            }
            IconButton(
                onClick = { copyFullReportAsync() },
                modifier = Modifier.testTag("dev_copy_report_icon"),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "复制报告", tint = MaterialTheme.colorScheme.primary)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Engine status summary
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = OledColors.Surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "当前模式：${lab.config.site.displayName} · ${lab.config.routingMode.displayName}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                    )
                    val cooledClusters = controller.engine.transport.hathHealth.cooledClustersSnapshot()
                    val cooledIds = controller.engine.transport.hathHealth.activeCooledClientIdsCount()
                    Text(
                        text = "内置直连池=${if (lab.config.useBuiltinHosts) "开" else "关"} · 无SNI直连=${if (lab.config.sniBypassEnabled) "开" else "关"} · DoH=${lab.config.dohServerId}(熔断=${controller.engine.transport.dohDns.isDohCircuitOpen()}) · H@H拉黑=${cooledClusters.size}集群/${cooledIds}ID",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                    if (lab.statusBanner.isNotBlank()) {
                        Text(lab.statusBanner, color = OledColors.TextPrimary, fontSize = 12.sp)
                    }
                    if (lastCrashFull.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = OledColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, OledColors.Danger.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showCrashDialog = true },
                        ) {
                            Text(
                                text = "上次崩溃记录（点此查看/清除）：${lastCrashFull.lines().take(2).joinToString(" | ")}",
                                color = OledColors.Danger,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }

            // Action bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { controller.runFullDevDiagnosticSuite() },
                    enabled = !suiteBusy,
                    modifier = Modifier.weight(1.25f).testTag("dev_run_full_suite"),
                ) {
                    if (lab.isRunningFullSuite) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(6.dp))
                        Text("12 项体检中...", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("一键 12 项体检", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedButton(
                    onClick = { copyFullReportAsync("，一次粘贴不截断") },
                    modifier = Modifier.weight(1f).testTag("dev_copy_report_btn"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("复制报告", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // 12-Point Guided Dev Checklist
            DevSectionCard(title = "12 项深度引擎测试清单（IP / 封面 / 雪碧图 / ptoken / nl / DoH / 真人仿真）") {
                val matrixReachable = lab.matrixResults.count { it.reachable }
                ChecklistStepRow(
                    step = "Step 1",
                    title = "内置权威 IP 矩阵（15 节点无 SNI + SAN）",
                    hint = "验证表站/里站/ehgt/API 在当前运营商的可达性与 RTT，自动置顶最快 IP",
                    statusText = when {
                        lab.isScanningMatrix -> "扫描中..."
                        lab.matrixResults.isEmpty() -> "未测"
                        matrixReachable > 0 -> "可达 $matrixReachable/${lab.matrixResults.size}"
                        else -> "0/${lab.matrixResults.size} 超时"
                    },
                    statusColor = when {
                        lab.matrixResults.isEmpty() -> OledColors.TextSecondary
                        matrixReachable > 0 -> OledColors.Success
                        else -> OledColors.Danger
                    },
                    actionLabel = "扫IP",
                    enabled = !suiteBusy && !lab.isScanningMatrix,
                    onAction = { controller.scanDirectIpMatrix() },
                )

                ChecklistStepRow(
                    step = "Step 2",
                    title = "E-Hentai 表站控制面直连",
                    hint = "检查表站列表 HTML 拉取、HTTP/2 复用与解析数",
                    statusText = lab.ehProbeResult?.let {
                        if (it.reachable) "通 ${it.latencyMs}ms (${it.galleryCountParsed}本)" else "失败: ${it.error.take(28)}"
                    } ?: "未测",
                    statusColor = lab.ehProbeResult?.let { if (it.reachable) OledColors.Success else OledColors.Danger } ?: OledColors.TextSecondary,
                    actionLabel = "测表站",
                    enabled = !suiteBusy && !lab.isProbing,
                    onAction = { controller.probeSpecificSite(EhSite.E_HENTAI) },
                )

                ChecklistStepRow(
                    step = "Step 3",
                    title = "ExHentai 里站源站直连与权限检查",
                    hint = "源站已通但报 Sad Panda 代表缺少有效里站 Cookie",
                    statusText = lab.exProbeResult?.let {
                        when {
                            it.reachable -> "通 ${it.latencyMs}ms (${it.galleryCountParsed}本)"
                            it.sadPanda -> "源站通(${it.latencyMs}ms) · Sad Panda"
                            else -> "失败: ${it.error.take(28)}"
                        }
                    } ?: "未测",
                    statusColor = lab.exProbeResult?.let {
                        when {
                            it.reachable -> OledColors.Success
                            it.sadPanda -> OledColors.Warning
                            else -> OledColors.Danger
                        }
                    } ?: OledColors.TextSecondary,
                    actionLabel = "测里站",
                    enabled = !suiteBusy && !lab.isProbing,
                    onAction = { controller.probeSpecificSite(EhSite.EX_HENTAI) },
                )

                ChecklistStepRow(
                    step = "Step 4",
                    title = "ehgt.org 封面 5 张并发拉取测速",
                    hint = "实测列表页多封面并发吞吐，排查封面慢或裂图问题",
                    statusText = when {
                        lab.isTestingCover -> "测速中..."
                        lab.coverAudit != null -> {
                            val c = lab.coverAudit!!
                            "${c.succeeded}/${c.attempted} 成功 · 总${c.totalWallMs}ms · 均${c.avgMs}ms (${c.totalBytes / 1024}KB)"
                        }
                        else -> "未测"
                    },
                    statusColor = lab.coverAudit?.let { if (it.succeeded == it.attempted && it.attempted > 0) OledColors.Success else OledColors.Warning } ?: OledColors.TextSecondary,
                    actionLabel = "测封面",
                    enabled = !suiteBusy && !lab.isTestingCover,
                    onAction = { controller.runBatchCoverAudit() },
                )

                ChecklistStepRow(
                    step = "Step 5",
                    title = "#gdt 雪碧图下载、裁剪与 H@H 自动换源",
                    hint = "验证雪碧图托管域名(H@H/ehgt)、下载耗时、切片裁剪耗时与死节点自动刷新详情",
                    statusText = when {
                        lab.isTestingSprite -> "测试中..."
                        lab.spriteAudit != null -> {
                            val s = lab.spriteAudit!!
                            if (s.ok) "${s.bytes / 1024}KB/${s.downloadMs}ms · 裁${s.croppedCount}张(${s.cropMs}ms)${if (s.retriedFreshDetail) " [换源成功]" else ""}"
                            else "失败: ${s.error.take(28)}"
                        }
                        else -> "未测"
                    },
                    statusColor = lab.spriteAudit?.let { if (it.ok) OledColors.Success else OledColors.Danger } ?: OledColors.TextSecondary,
                    actionLabel = "测雪碧",
                    enabled = !suiteBusy && !lab.isTestingSprite,
                    onAction = { controller.runSpriteAudit() },
                )

                ChecklistStepRow(
                    step = "Step 6",
                    title = "跨预览页 ptoken 索引与 showpage 自动提取",
                    hint = "专门排查「无法获取第 X 页 ptoken」问题（测 P1 / P20 / P21 / P41 / 末页）",
                    statusText = when {
                        lab.isTestingPtoken -> "测试中..."
                        lab.ptokenAudit != null -> {
                            val p = lab.ptokenAudit!!
                            "${p.resolvedCount}/${p.checkedPages.size} 成功 (${p.elapsedMs}ms) · 链式提取=${if (p.harvestedViaShowpage) "✓" else "-"}"
                        }
                        else -> "未测"
                    },
                    statusColor = lab.ptokenAudit?.let { if (it.ok) OledColors.Success else OledColors.Danger } ?: OledColors.TextSecondary,
                    actionLabel = "测Token",
                    enabled = !suiteBusy && !lab.isTestingPtoken,
                    onAction = { controller.runPtokenAudit() },
                )

                ChecklistStepRow(
                    step = "Step 7",
                    title = "8 页端到端压测 (P50/P90 + 累计 nl 防乒乓)",
                    hint = "分段记录 meta/TTFB/body 耗时，并检验累计 &nl= 链路不再在两个死节点间乒乓循环",
                    statusText = when {
                        lab.isBenchmarking -> "压测中..."
                        lab.benchmarkReport != null -> {
                            val b = lab.benchmarkReport!!
                            "${b.successCount}/${b.pagesTested}页 · P50 ${b.p50PageMs}ms / P90 ${b.p90PageMs}ms · nl×${b.totalNlSwitches}"
                        }
                        lab.benchmarkError.isNotBlank() -> "失败: ${lab.benchmarkError.take(24)}"
                        else -> "未测"
                    },
                    statusColor = when {
                        lab.benchmarkReport != null && lab.benchmarkReport!!.successCount > 0 -> OledColors.Success
                        lab.benchmarkError.isNotBlank() -> OledColors.Danger
                        else -> OledColors.TextSecondary
                    },
                    actionLabel = "跑压测",
                    enabled = !suiteBusy && !lab.isBenchmarking,
                    onAction = { controller.runLiveEngineBenchmark() },
                )

                ChecklistStepRow(
                    step = "Step 8",
                    title = "DoH 通道连通性与熔断器体检",
                    hint = "测阿里 / 腾讯 / Cloudflare / Quad9 DoH 在当前运营商下的真实耗时",
                    statusText = when {
                        lab.isTestingDoh -> "测速中..."
                        lab.dohProbes.isNotEmpty() -> {
                            val ok = lab.dohProbes.count { it.ok }
                            "$ok/${lab.dohProbes.size} 可达 · " + lab.dohProbes.filter { it.ok }.joinToString("/") { "${it.serverId}:${it.latencyMs}ms" }.take(28)
                        }
                        else -> "未测"
                    },
                    statusColor = if (lab.dohProbes.isEmpty()) OledColors.TextSecondary else if (lab.dohProbes.any { it.ok }) OledColors.Success else OledColors.Danger,
                    actionLabel = "测DoH",
                    enabled = !suiteBusy && !lab.isTestingDoh,
                    onAction = { controller.runDohAudit() },
                )

                ChecklistStepRow(
                    step = "Step 9",
                    title = "单页 nl 换源协议实效审计 (单 nl vs 累计 nl)",
                    hint = "连跳 3 次验证 E 站真实返回的节点是否真正切换、是否存在 PHP 覆盖乒乓",
                    statusText = when {
                        lab.isTestingNl -> "测试中..."
                        lab.nlAudit != null -> {
                            val n = lab.nlAudit!!
                            if (n.ok) "单nl=${n.singleUniqueNodes}节点 / 累计nl=${n.cumulativeUniqueNodes}节点"
                            else "失败: ${n.error.take(28)}"
                        }
                        else -> "未测"
                    },
                    statusColor = lab.nlAudit?.let { if (it.ok) OledColors.Success else OledColors.Danger } ?: OledColors.TextSecondary,
                    actionLabel = "测nl",
                    enabled = !suiteBusy && !lab.isTestingNl,
                    onAction = { controller.runNlProtocolAudit() },
                )

                ChecklistStepRow(
                    step = "Step 10",
                    title = "首页新本 vs 热门经典本对照压测",
                    hint = "对比刚传新本与经典热门本的 H@H 成功率与 404 比例，定位新本未同步问题",
                    statusText = when {
                        lab.isTestingNewVsPopular -> "对照压测中..."
                        lab.newVsPopularAudit != null -> {
                            val nv = lab.newVsPopularAudit!!
                            "新本 ${nv.newGallery?.successCount ?: 0}/5(404:${nv.newGallery?.http404Count ?: 0}) · 热门 ${nv.popularGallery?.successCount ?: 0}/5(404:${nv.popularGallery?.http404Count ?: 0})"
                        }
                        else -> "未测"
                    },
                    statusColor = lab.newVsPopularAudit?.let { OledColors.Success } ?: OledColors.TextSecondary,
                    actionLabel = "对照测",
                    enabled = !suiteBusy && !lab.isTestingNewVsPopular,
                    onAction = { controller.runNewVsPopularAudit() },
                )

                ChecklistStepRow(
                    step = "Step 11",
                    title = "官方 3 段雪碧图 CDN 专项审计 (连测 3 本)",
                    hint = "验证 3 段官方荷兰雪碧图源站永不进黑名单、解析 IP 与完整下载裁剪耗时",
                    statusText = when {
                        lab.isTestingSpriteCdn -> "抽测中..."
                        lab.spriteCdnAudit != null -> {
                            val sc = lab.spriteCdnAudit!!
                            "${sc.okCount}/${sc.samples.size} 成功 · " + sc.samples.joinToString("/") { "${it.downloadMs}ms" }
                        }
                        else -> "未测"
                    },
                    statusColor = lab.spriteCdnAudit?.let { if (it.okCount == it.samples.size && it.samples.isNotEmpty()) OledColors.Success else OledColors.Warning } ?: OledColors.TextSecondary,
                    actionLabel = "测3本",
                    enabled = !suiteBusy && !lab.isTestingSpriteCdn,
                    onAction = { controller.runSpriteCdnAudit() },
                )

                ChecklistStepRow(
                    step = "Step 12",
                    title = "15 页真人模拟阅读体感压测 (每页停留 1.5s)",
                    hint = "黄金用户体验指标：测 0ms 瞬切命中率、体感平均等待、失败率与内存峰值",
                    statusText = when {
                        lab.isTestingSimReading -> "仿真阅读中..."
                        lab.simReadingAudit != null -> {
                            val sr = lab.simReadingAudit!!
                            val pct = if (sr.pagesSimulated > 0) sr.instantHitCount * 100 / sr.pagesSimulated else 0
                            "${sr.successCount}/${sr.pagesSimulated}成功 · 0ms瞬切${pct}% · 均等${sr.avgPerceivedWaitMs}ms · ${sr.heapUsedMb}MB"
                        }
                        else -> "未测"
                    },
                    statusColor = lab.simReadingAudit?.let { if (it.successCount == it.pagesSimulated && it.pagesSimulated > 0) OledColors.Success else OledColors.Warning } ?: OledColors.TextSecondary,
                    actionLabel = "仿真读",
                    enabled = !suiteBusy && !lab.isTestingSimReading,
                    onAction = { controller.runSimulatedReadingAudit() },
                )

                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onOpenNetworkSettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("去修改直连/分流/代理/Cookie 参数", fontSize = 12.sp)
                }
            }

            // Matrix table
            if (lab.matrixResults.isNotEmpty()) {
                DevSectionCard(title = "内置 IP 矩阵逐节点结果 (${lab.matrixResults.count { it.reachable }}/${lab.matrixResults.size} 可达)") {
                    lab.matrixResults.groupBy { it.host }.forEach { (host, list) ->
                        Text(
                            text = "$host (${list.count { it.reachable }}/${list.size})",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )
                        list.forEach { r ->
                            Text(
                                text = if (r.reachable) {
                                    "  [OK] ${r.ip} · TCP ${r.tcpMs}ms · TLS ${r.tlsMs}ms · HTTP ${r.httpCode}"
                                } else {
                                    "  [XX] ${r.ip} · TCP ${r.tcpMs}ms · ${r.error.take(42)}"
                                },
                                color = if (r.reachable) OledColors.Success else OledColors.Danger,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }

            // Live Request Trace Log
            val shownCount = minOf(displayedTraces.size, 30)
            DevSectionCard(title = "实时逐请求全链路追踪日志（最新 $shownCount / ${displayedTraces.size} 条）") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (onlyFailedTraces) OledColors.Danger.copy(alpha = 0.22f) else OledColors.Background,
                        border = BorderStroke(1.dp, if (onlyFailedTraces) OledColors.Danger else OledColors.Hairline),
                        modifier = Modifier.clickable { onlyFailedTraces = !onlyFailedTraces },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.BugReport, contentDescription = null, tint = if (onlyFailedTraces) OledColors.Danger else OledColors.TextSecondary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (onlyFailedTraces) "仅看失败 (开)" else "仅看失败 (关)",
                                color = if (onlyFailedTraces) OledColors.Danger else OledColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.clickable { controller.clearDiagnosticLogs() }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = OledColors.TextSecondary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("清空日志", color = OledColors.TextSecondary, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (displayedTraces.isEmpty()) {
                    Text(
                        "暂无请求日志（点击上方「一键 12 项全量体检」或返回首页刷新即会实时打印全链路明细）",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                } else {
                    displayedTraces.take(30).forEach { trace ->
                        TraceEventRow(trace, traceTimeFmt)
                    }
                }
            }
        }
    }

    if (showCrashDialog && lastCrashFull.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            containerColor = OledColors.Surface,
            title = { Text("上次未捕获异常堆栈", color = OledColors.Danger, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = lastCrashFull.take(4000),
                        color = OledColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyToClipboard(context, lastCrashFull)
                        Toast.makeText(context, "已复制完整崩溃日志", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("复制堆栈") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { File(context.filesDir, IgonsoApplication.CRASH_LOG_NAME).delete() }
                                }
                                crashRefreshTick++
                                showCrashDialog = false
                                Toast.makeText(context, "已清除崩溃记录", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("清除", color = OledColors.Danger) }
                    TextButton(onClick = { showCrashDialog = false }) { Text("关闭") }
                }
            },
        )
    }
}

@Composable
private fun ChecklistStepRow(
    step: String,
    title: String,
    hint: String,
    statusText: String,
    statusColor: Color,
    actionLabel: String,
    enabled: Boolean = true,
    onAction: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = OledColors.Background,
        border = BorderStroke(1.dp, OledColors.Hairline),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(step, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(title, color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
                Spacer(Modifier.height(2.dp))
                Text(hint, color = OledColors.TextSecondary, fontSize = 10.sp, lineHeight = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text("状态：$statusText", color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .alpha(if (enabled) 1f else 0.45f)
                    .clickable(enabled = enabled) { onAction() },
            ) {
                Text(
                    text = actionLabel,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TraceEventRow(trace: EhTraceEvent, timeFmt: SimpleDateFormat) {
    val timeStr = remember(trace.timestampMs) {
        timeFmt.format(Date(trace.timestampMs))
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = OledColors.Background,
        border = BorderStroke(1.dp, if (trace.isSuccess) OledColors.Hairline else OledColors.Danger.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(
                text = "[$timeStr][${trace.channel}] ${trace.method} ${trace.host}${trace.path.take(38)}",
                color = if (trace.isSuccess) OledColors.TextPrimary else OledColors.Danger,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "DNS:${trace.dnsSource} -> IP:${trace.connectedIp.ifBlank { "-" }} | ${trace.sniMode} | ${trace.protocol.ifBlank { "-" }}",
                color = OledColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
            Text(
                text = "耗时: DNS ${trace.dnsMs}ms · TCP ${trace.tcpMs}ms · TLS ${trace.tlsMs}ms · TTFB ${trace.ttfbMs}ms · 总 ${trace.totalMs}ms | ${
                    if (trace.isSuccess) "HTTP ${trace.httpCode ?: "-"} (${trace.bytes}B)" else "失败@${trace.errorStage}: ${trace.errorMessage}"
                }",
                color = if (trace.isSuccess) OledColors.Success else OledColors.Warning,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun DevSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = OledColors.Surface,
        border = BorderStroke(1.dp, OledColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Igonso Diagnostic Report", text))
}
