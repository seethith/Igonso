package com.igonso.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.BuildConfig
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.network.builtinEhDohServers

@Composable
fun NetworkLabScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val state by controller.lab.collectAsState()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var proxyHost by remember(state.config.proxy.host) { mutableStateOf(state.config.proxy.host) }
    var proxyPort by remember(state.config.proxy.port) { mutableStateOf(state.config.proxy.port.toString()) }
    var hostsDraft by remember(state.customHostsText) { mutableStateOf(state.customHostsText) }

    LaunchedEffect(Unit) {
        controller.refreshLabTelemetry()
        if (state.authCookie.isLoggedIn && state.accountHathPolicy == null && !state.isUpdatingHathPolicy) {
            controller.fetchAccountHathPolicy()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .imePadding(),
    ) {
        HitonseeTopBar(
            title = "网络与引擎实验室",
            subtitle = "A/B 双通道分流 · showpage + Body-Stall nl · H@H 节点监控",
            onBack = {
                keyboard?.hide()
                onBack()
            },
        )

        // Pinned status feedback bar
        if (state.statusBanner.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = state.statusBanner,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live Engine Diagnostics & 8-Page Benchmark
            HitonseeSectionCard {
                Text("一、真机引擎诊断与端到端压测", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { controller.runControlPlaneProbe() },
                            enabled = !state.isProbing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("lab_probe_btn"),
                        ) {
                            if (state.isProbing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text("主站连通探测", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { controller.fetchLiveImageLimits() },
                            enabled = !state.isFetchingLimits,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("lab_limits_btn"),
                        ) {
                            if (state.isFetchingLimits) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text("查配额 Limits", fontSize = 12.sp)
                        }
                    }
                    Button(
                        onClick = { controller.runLiveEngineBenchmark() },
                        enabled = !state.isBenchmarking,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp).testTag("lab_benchmark_btn"),
                    ) {
                        if (state.isBenchmarking) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("正在压测 8 页画廊...", fontSize = 12.sp)
                        } else {
                            Text("一键 8 页拉图压测 (showpage + Body-Stall nl)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    state.probeResult?.let { probe ->
                        Text(
                            text = if (probe.reachable) {
                                "✓ ${probe.site.displayName} 可达 · HTTP ${probe.httpCode} · ${probe.latencyMs}ms · 解析 ${probe.galleryCountParsed} 本"
                            } else {
                                "✗ ${probe.site.displayName} 失败 · ${probe.latencyMs}ms · ${probe.error}"
                            },
                            color = if (probe.reachable) OledColors.Success else OledColors.Danger,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    state.imageLimits?.let { lim ->
                        Text(
                            text = "Image Limits：已用 ${lim.current} / ${lim.maximum}（剩余 ${lim.remaining}，重置需 ${lim.resetCost} GP）",
                            color = if (lim.isLowQuota) OledColors.Warning else OledColors.TextPrimary,
                            fontSize = 12.sp,
                        )
                        LinearProgressIndicator(
                            progress = { lim.usageRatio },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                        )
                    }
                    if (state.limitsError.isNotBlank()) {
                        Text(state.limitsError, color = OledColors.Warning, fontSize = 11.sp)
                    }

                    state.benchmarkReport?.let { rep ->
                        Surface(
                            color = OledColors.SurfaceLowest,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.75.dp, OledColors.Hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "压测结果 #${rep.gid}：${rep.successCount}/${rep.pagesTested} 页成功 · 总耗时 ${rep.totalWallMs}ms",
                                    color = OledColors.Success,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "均耗 ${rep.avgPageMs}ms · 均 TTFB ${rep.avgTtfbMs}ms · showpage ${(rep.showpageRatio * 100).toInt()}% · nl×${rep.totalNlSwitches}",
                                    color = OledColors.TextSecondary,
                                    fontSize = 11.sp,
                                )
                                rep.results.forEach { r ->
                                    Text(
                                        text = "P${r.pageIndex}: ${r.totalMs}ms (TTFB ${r.ttfbMs}ms, ${r.bytes / 1024}KB, ${if (r.resolvedViaShowpage) "JSON" else "HTML"}, nl×${r.nlSwitchCount}) @ ${r.hathNode}",
                                        color = OledColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                    )
                                }
                                rep.errors.forEach { e ->
                                    Text("✗ $e", color = OledColors.Danger, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                    if (state.benchmarkError.isNotBlank()) {
                        Text("压测异常：${state.benchmarkError}", color = OledColors.Danger, fontSize = 11.sp)
                    }
                }

                // 2. Dual-Channel Routing Mode (Site Switch lives exclusively on UserCenterScreen)
                HitonseeSectionCard {
                    Text("二、A/B 双通道分流模式", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        EhRoutingMode.entries.forEach { mode ->
                            val selected = state.config.routingMode == mode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceLowest,
                                border = BorderStroke(
                                    if (selected) 1.dp else 0.75.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { controller.updateRoutingMode(mode) },
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = mode.displayName,
                                        color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                    Text(mode.description, color = OledColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.5.sp)
                                }
                            }
                        }
                    }

                    if (state.config.routingMode != EhRoutingMode.DIRECT_DOH) {
                        HitonseeDivider()
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            EhProxyType.entries.forEach { pt ->
                                HitonseeTagChip(
                                    label = pt.name,
                                    selected = state.config.proxy.type == pt,
                                    onClick = {
                                        val validPort = proxyPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: 7890
                                        controller.updateProxy(pt, proxyHost, validPort)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (state.config.proxy.type != EhProxyType.SYSTEM) {
                            val portInt = proxyPort.toIntOrNull()
                            val portValid = portInt != null && portInt in 1..65535
                            val hostValid = proxyHost.trim().isNotEmpty()
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = proxyHost,
                                    onValueChange = { proxyHost = it.trim() },
                                    label = { Text("代理主机", fontSize = 11.sp) },
                                    isError = !hostValid,
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(2f),
                                    colors = igonsoTextFieldColors(),
                                )
                                OutlinedTextField(
                                    value = proxyPort,
                                    onValueChange = { proxyPort = it.filter(Char::isDigit).take(5) },
                                    label = { Text("端口", fontSize = 11.sp) },
                                    isError = !portValid,
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    colors = igonsoTextFieldColors(),
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!hostValid || !portValid) {
                                        Toast.makeText(context, "请输入有效的代理主机和端口 (1..65535)", Toast.LENGTH_SHORT).show()
                                    } else {
                                        controller.updateProxy(state.config.proxy.type, proxyHost.trim(), portInt)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("应用代理设置", fontSize = 12.sp)
                            }
                        }
                    }
                }

                // 2B. Official E-Hentai Account H@H Delivery Policy
                HitonseeSectionCard {
                    Text("二B、官方账号 H@H 节点策略", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = "由 E 站服务器端直接过滤 3000x/19977 等野端口死节点（免费官方设置，不耗 GP）",
                        color = OledColors.TextSecondary,
                        fontSize = 11.5.sp,
                    )
                    if (!state.authCookie.isLoggedIn) {
                        OutlinedButton(onClick = onOpenLogin, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("登录 E 站账号以一键切换官方 H@H 端口策略", fontSize = 12.sp)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            EhHathPolicy.entries.forEach { policy ->
                                val selected = state.accountHathPolicy == policy
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceLowest,
                                    border = BorderStroke(
                                        if (selected) 1.dp else 0.75.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !state.isUpdatingHathPolicy) {
                                            controller.updateAccountHathPolicy(policy)
                                        },
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = policy.displayName,
                                            color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                        )
                                        Text(policy.description, color = OledColors.TextSecondary, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        if (state.isUpdatingHathPolicy) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(state.hathPolicyMessage, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                            }
                        } else if (state.hathPolicyMessage.isNotBlank()) {
                            Text(
                                text = state.hathPolicyMessage,
                                color = if (state.hathPolicyMessage.contains("失败")) OledColors.Danger else OledColors.Success,
                                fontSize = 11.5.sp,
                            )
                        }
                        HitonseeDivider()
                        Text(
                            "官方图片重采样分辨率（免代理加速神技）",
                            color = OledColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "免费账号官方设置，不耗 GP 且更省配额；手机免代理推荐 1280px（单图体积减半，需要超清时可随时在阅读器长按拉取原图）",
                            color = OledColors.TextSecondary,
                            fontSize = 11.sp,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            EhImageResampleSize.entries.forEach { size ->
                                val selected = state.accountResampleSize == size
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceLowest,
                                    border = BorderStroke(
                                        if (selected) 1.dp else 0.75.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline,
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !state.isUpdatingResampleSize) {
                                            controller.updateAccountResampleSize(size)
                                        },
                                ) {
                                    Text(
                                        text = size.shortLabel,
                                        color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                        if (state.isUpdatingResampleSize) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(state.resampleSizeMessage, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                            }
                        } else if (state.resampleSizeMessage.isNotBlank()) {
                            Text(
                                text = state.resampleSizeMessage,
                                color = if (state.resampleSizeMessage.contains("失败")) OledColors.Danger else OledColors.Success,
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }

                // 3. Direct Anti-Interference, DoH & Custom Hosts Direct-IP Table
                HitonseeSectionCard {
                    Text("三、免代理直连增强、DoH 与自定义 Hosts", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("内置权威直连 IP 池（防 DNS 污染）", color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("优先直连 E站/里站/ehgt 实测源站 IP，拦截假 IP", color = OledColors.TextSecondary, fontSize = 10.5.sp)
                        }
                        Switch(
                            checked = state.config.useBuiltinHosts,
                            onCheckedChange = { controller.updateDirectOptions(it, state.config.sniBypassEnabled) },
                        )
                    }
                    HitonseeDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("无 SNI 抗干扰直连 TLS", color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("直连省略明文 SNI，仍严格校验真实 CA 与域名证书", color = OledColors.TextSecondary, fontSize = 10.5.sp)
                        }
                        Switch(
                            checked = state.config.sniBypassEnabled,
                            onCheckedChange = { controller.updateDirectOptions(state.config.useBuiltinHosts, it) },
                        )
                    }
                    HitonseeDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("启用内置 DoH 加密 DNS", color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Switch(
                            checked = state.config.dohEnabled,
                            onCheckedChange = { controller.updateDoh(it, state.config.dohServerId) },
                        )
                    }
                    if (state.config.dohEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            builtinEhDohServers.forEach { srv ->
                                HitonseeTagChip(
                                    label = srv.name,
                                    selected = state.config.dohServerId == srv.id,
                                    onClick = { controller.updateDoh(true, srv.id) },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = hostsDraft,
                        onValueChange = { hostsDraft = it },
                        label = { Text("自定义 Hosts（每行 `域名 IP`，支持 *.ehgt.org）", fontSize = 11.sp) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = igonsoTextFieldColors(),
                    )
                    OutlinedButton(
                        onClick = { controller.updateCustomHosts(hostsDraft) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("保存自定义 Hosts", fontSize = 12.sp)
                    }
                }

                // 4. H@H Node Health Registry & Pipeline Metrics (Account Login lives exclusively in AccountLoginScreen;
                //    Disk Cache cleanup lives in UserCenter Storage Management; Palettes live in SettingsScreen)
                HitonseeSectionCard {
                    Text("四、实时引擎指标与 H@H 节点健康表", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    val m = state.pipelineMetrics
                    if (m != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = OledColors.SurfaceLowest,
                            border = BorderStroke(0.65.dp, OledColors.BorderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "累计加载 ${m.totalLoads} · 磁盘命中 ${m.diskHits} · showpage JSON ${m.showpageHits} · HTML ${m.htmlFallbacks}",
                                    color = OledColors.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                )
                                Text(
                                    text = "Body-Stall 救火 ${m.bodyStallsRescued} 次 · 自动 nl 换线 ${m.nlSwitches} 次 · 509 拦截 ${m.quota509Errors} 次",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                )
                            }
                        }
                    }
                    if (state.hathNodes.isEmpty()) {
                        Text("暂无 H@H 节点记录（阅读或运行一次压测后显示实时测速与冷却状态）", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                    } else {
                        val now = System.currentTimeMillis()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.hathNodes.take(10).forEach { node ->
                                val cooled = node.isCooledDown(now)
                                Text(
                                    text = "${if (cooled) "[冷却]" else "[正常]"} ${node.nodeKey} · ${(node.ewmaBytesPerSec / 1024).toInt()} KB/s · TTFB ${node.ewmaTtfbMs.toInt()}ms · ✓${node.successCount} ✗${node.failureCount} ⚠${node.stallCount}",
                                    color = if (cooled) OledColors.Danger else OledColors.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            controller.resetHathNodeHealth()
                            Toast.makeText(context, "已重置 H@H 节点冷却表与 IP 测速排序", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("重置 H@H 节点健康表与冷却", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
}
