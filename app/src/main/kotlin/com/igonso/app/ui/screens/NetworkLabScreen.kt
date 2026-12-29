package com.igonso.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.BuildConfig
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.network.builtinEhDohServers

@Composable
fun NetworkLabScreen(
    controller: IgonsoController,
    showDevConsole: Boolean = BuildConfig.DEBUG,
    onBack: () -> Unit,
    onOpenWebLogin: () -> Unit,
    onOpenDevConsole: () -> Unit,
) {
    val state by controller.lab.collectAsState()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var proxyHost by remember(state.config.proxy.host) { mutableStateOf(state.config.proxy.host) }
    var proxyPort by remember(state.config.proxy.port) { mutableStateOf(state.config.proxy.port.toString()) }
    var cookieDraft by remember { mutableStateOf("") }
    var hostsDraft by remember(state.customHostsText) { mutableStateOf(state.customHostsText) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }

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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                keyboard?.hide()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = OledColors.TextPrimary)
            }
            Column {
                Text("网络与引擎测试实验室", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("双通道分流 · showpage + Body-Stall nl · H@H 节点监控", color = OledColors.TextSecondary, fontSize = 11.sp)
            }
        }

        // Pinned status feedback bar so users always see updates regardless of scroll position
        if (state.statusBanner.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                Text(
                    text = state.statusBanner,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            // 0. Quick entry to Dev Test Console (debug or 5-tap unlocked)
            if (showDevConsole) {
                Button(
                    onClick = onOpenDevConsole,
                    modifier = Modifier.fillMaxWidth().testTag("lab_open_dev_console"),
                ) {
                    Text("进入开发测试台（12 项体检 · 全链路日志 · 一键复制报告）", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // 1. Live Engine Diagnostics & 8-Page Benchmark
            LabCard(title = "一、真机引擎诊断与端到端压测") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { controller.runControlPlaneProbe() },
                        enabled = !state.isProbing,
                        modifier = Modifier.weight(1f).testTag("lab_probe_btn"),
                    ) {
                        if (state.isProbing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("主站连通探测", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { controller.fetchLiveImageLimits() },
                        enabled = !state.isFetchingLimits,
                        modifier = Modifier.weight(1f).testTag("lab_limits_btn"),
                    ) {
                        if (state.isFetchingLimits) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("查配额 Limits", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { controller.runLiveEngineBenchmark() },
                    enabled = !state.isBenchmarking,
                    modifier = Modifier.fillMaxWidth().testTag("lab_benchmark_btn"),
                ) {
                    if (state.isBenchmarking) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("正在压测 8 页画廊...", fontSize = 12.sp)
                    } else {
                        Text("一键 8 页拉图压测 (showpage + Body-Stall nl)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                state.probeResult?.let { probe ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (probe.reachable) {
                            "✓ ${probe.site.displayName} 可达 · HTTP ${probe.httpCode} · ${probe.latencyMs}ms · 解析 ${probe.galleryCountParsed} 本"
                        } else {
                            "✗ ${probe.site.displayName} 失败 · ${probe.latencyMs}ms · ${probe.error}"
                        },
                        color = if (probe.reachable) OledColors.Success else OledColors.Danger,
                        fontSize = 12.sp,
                    )
                }

                state.imageLimits?.let { lim ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Image Limits：已用 ${lim.current} / ${lim.maximum}（剩余 ${lim.remaining}，重置需 ${lim.resetCost} GP）",
                        color = if (lim.isLowQuota) OledColors.Warning else OledColors.TextPrimary,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { lim.usageRatio },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                }
                if (state.limitsError.isNotBlank()) {
                    Text(state.limitsError, color = OledColors.Warning, fontSize = 11.sp)
                }

                state.benchmarkReport?.let { rep ->
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = OledColors.Background,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, OledColors.Hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "压测结果 #${rep.gid}：${rep.successCount}/${rep.pagesTested} 页成功 · 总耗时 ${rep.totalWallMs}ms",
                                color = OledColors.Success,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "单页均耗 ${rep.avgPageMs}ms · 均 TTFB ${rep.avgTtfbMs}ms · showpage JSON 占比 ${(rep.showpageRatio * 100).toInt()}% · nl 换线 ${rep.totalNlSwitches} 次",
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                            rep.results.forEach { r ->
                                Text(
                                    text = "  P${r.pageIndex}: ${r.totalMs}ms (TTFB ${r.ttfbMs}ms, ${r.bytes / 1024}KB, ${if (r.resolvedViaShowpage) "showpage" else "HTML"}, nl×${r.nlSwitchCount}) @ ${r.hathNode}",
                                    color = OledColors.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                )
                            }
                            rep.errors.forEach { e ->
                                Text("  ✗ $e", color = OledColors.Danger, fontSize = 10.sp)
                            }
                        }
                    }
                }
                if (state.benchmarkError.isNotBlank()) {
                    Text("压测异常：${state.benchmarkError}", color = OledColors.Danger, fontSize = 11.sp)
                }
            }

            // 2. Site & Dual-Channel Routing Mode
            LabCard(title = "二、站点与 A/B 双通道分流模式") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EhSite.entries.forEach { site ->
                        val selected = state.config.site == site
                        val lockedEx = site == EhSite.EX_HENTAI && !state.authCookie.hasExAccess
                        SelectablePill(
                            label = if (lockedEx) "${site.displayName} (需里站)" else site.displayName,
                            selected = selected,
                            onClick = {
                                if (lockedEx) {
                                    Toast.makeText(context, "尚未获取 ExHentai 里站权限，请先登录账号", Toast.LENGTH_SHORT).show()
                                } else {
                                    controller.updateSite(site)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                EhRoutingMode.entries.forEach { mode ->
                    val selected = state.config.routingMode == mode
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.Background,
                        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable { controller.updateRoutingMode(mode) },
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = mode.displayName,
                                color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                            Text(mode.description, color = OledColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                if (state.config.routingMode != EhRoutingMode.DIRECT_DOH) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EhProxyType.entries.forEach { pt ->
                            SelectablePill(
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
                        Spacer(Modifier.height(8.dp))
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
                                modifier = Modifier.weight(2f),
                                colors = oledFieldColors(),
                            )
                            OutlinedTextField(
                                value = proxyPort,
                                onValueChange = { proxyPort = it.filter(Char::isDigit).take(5) },
                                label = { Text("端口 (1-65535)", fontSize = 11.sp) },
                                isError = !portValid,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                colors = oledFieldColors(),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                if (!hostValid || !portValid) {
                                    Toast.makeText(context, "请输入有效的代理主机和端口 (1..65535)", Toast.LENGTH_SHORT).show()
                                } else {
                                    controller.updateProxy(state.config.proxy.type, proxyHost.trim(), portInt)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("应用代理设置", fontSize = 12.sp)
                        }
                    }
                }
            }

            // 2B. Official E-Hentai Account H@H Delivery Policy
            LabCard(title = "二B、E 站官方账号 H@H 节点策略（免代理强烈推荐）") {
                Text(
                    text = "由 E 站服务器端直接过滤 3000x/19977 等国内野端口死节点（免费官方设置，不耗 GP）",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(8.dp))
                if (!state.authCookie.isLoggedIn) {
                    OutlinedButton(onClick = onOpenWebLogin, modifier = Modifier.fillMaxWidth()) {
                        Text("登录 E 站账号以一键切换官方 H@H 端口策略", fontSize = 12.sp)
                    }
                } else {
                    EhHathPolicy.entries.forEach { policy ->
                        val selected = state.accountHathPolicy == policy
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.Background,
                            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable(enabled = !state.isUpdatingHathPolicy) {
                                    controller.updateAccountHathPolicy(policy)
                                },
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = policy.displayName,
                                    color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                )
                                Text(policy.description, color = OledColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                    if (state.isUpdatingHathPolicy) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(state.hathPolicyMessage, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                        }
                    } else if (state.hathPolicyMessage.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.hathPolicyMessage,
                            color = if (state.hathPolicyMessage.contains("失败")) OledColors.Danger else OledColors.Success,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            // 3. Direct Anti-Interference, DoH & Custom Hosts Direct-IP Table
            LabCard(title = "三、免代理直连增强、DoH 与自定义 Hosts") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("内置权威直连 IP 池（防国内 DNS 污染）", color = OledColors.TextPrimary, fontSize = 13.sp)
                        Text("优先直连 E站/里站/ehgt 实测源站 IP，拦截假 IP", color = OledColors.TextSecondary, fontSize = 10.sp)
                    }
                    Switch(
                        checked = state.config.useBuiltinHosts,
                        onCheckedChange = { controller.updateDirectOptions(it, state.config.sniBypassEnabled) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("无 SNI 抗干扰直连 TLS（防 connection closed）", color = OledColors.TextPrimary, fontSize = 13.sp)
                        Text("直连省略明文 SNI，仍严格校验真实 CA 与域名证书", color = OledColors.TextSecondary, fontSize = 10.sp)
                    }
                    Switch(
                        checked = state.config.sniBypassEnabled,
                        onCheckedChange = { controller.updateDirectOptions(state.config.useBuiltinHosts, it) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("启用内置 DoH 加密 DNS", color = OledColors.TextPrimary, fontSize = 13.sp)
                    Switch(
                        checked = state.config.dohEnabled,
                        onCheckedChange = { controller.updateDoh(it, state.config.dohServerId) },
                    )
                }
                if (state.config.dohEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        builtinEhDohServers.forEach { srv ->
                            SelectablePill(
                                label = srv.name,
                                selected = state.config.dohServerId == srv.id,
                                onClick = { controller.updateDoh(true, srv.id) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = hostsDraft,
                    onValueChange = { hostsDraft = it },
                    label = { Text("自定义 Hosts（每行 `域名 IP`，支持 *.ehgt.org）", fontSize = 11.sp) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    colors = oledFieldColors(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { controller.updateCustomHosts(hostsDraft) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("保存自定义 Hosts", fontSize = 12.sp)
                }
            }

            // 4. Auth Cookie & WebView Login
            LabCard(title = "四、账号鉴权（表站 / ExHentai 里站）") {
                Text(
                    text = when {
                        state.authCookie.hasExAccess -> "当前状态：已登录且含 ExHentai 里站权限 (uid=${state.authCookie.memberId})"
                        state.authCookie.isLoggedIn -> "当前状态：已登录表站 (uid=${state.authCookie.memberId})，缺少 igneous"
                        else -> "当前状态：游客模式（仅可浏览 E-Hentai 表站）"
                    },
                    color = if (state.authCookie.hasExAccess) OledColors.Success else OledColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onOpenWebLogin,
                    modifier = Modifier.fillMaxWidth().testTag("lab_web_login_btn"),
                ) {
                    Text("通过官方网页 WebView 登录自动提取 Cookie", fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cookieDraft,
                    onValueChange = { cookieDraft = it },
                    label = {
                        Text(
                            if (state.authCookie.isLoggedIn) {
                                "粘贴新 Cookie 覆盖（已加密保存，不回显明文凭据）"
                            } else {
                                "或直接粘贴 Cookie（ipb_member_id=...; ipb_pass_hash=...; igneous=...）"
                            },
                            fontSize = 11.sp,
                        )
                    },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    colors = oledFieldColors(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        if (cookieDraft.trim().isEmpty()) {
                            Toast.makeText(context, "请先粘贴有效 Cookie；如需退出账号请前往「账号登录」", Toast.LENGTH_LONG).show()
                        } else {
                            keyboard?.hide()
                            controller.saveCookieString(cookieDraft)
                            cookieDraft = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("导入 Cookie", fontSize = 12.sp)
                }
            }

            // 5. H@H Node Health Registry & Pipeline Metrics
            LabCard(title = "五、实时引擎指标与 H@H 节点健康表") {
                val m = state.pipelineMetrics
                if (m != null) {
                    Text(
                        text = "累计加载 ${m.totalLoads} · 磁盘命中 ${m.diskHits} · showpage JSON ${m.showpageHits} · HTML ${m.htmlFallbacks}",
                        color = OledColors.TextPrimary,
                        fontSize = 11.sp,
                    )
                    Text(
                        text = "Body-Stall 救火 ${m.bodyStallsRescued} 次 · 自动 nl 换线 ${m.nlSwitches} 次 · 509 配额拦截 ${m.quota509Errors} 次",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (state.hathNodes.isEmpty()) {
                    Text("暂无 H@H 节点记录（看漫或运行一次压测后显示实时测速与冷却状态）", color = OledColors.TextSecondary, fontSize = 11.sp)
                } else {
                    val now = System.currentTimeMillis()
                    state.hathNodes.take(10).forEach { node ->
                        val cooled = node.isCooledDown(now)
                        Text(
                            text = "${if (cooled) "[冷却]" else "[正常]"} ${node.nodeKey} · ${(node.ewmaBytesPerSec / 1024).toInt()} KB/s · TTFB ${node.ewmaTtfbMs.toInt()}ms · ✓${node.successCount} ✗${node.failureCount} ⚠${node.stallCount}",
                            color = if (cooled) OledColors.Danger else OledColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showClearCacheConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("清空磁盘缓存与 H@H 节点黑名单", fontSize = 12.sp)
                }
            }

            // 6. Pure-Black OLED Accent Palettes
            LabCard(title = "六、纯黑 OLED 强调色板") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IgonsoPalette.entries.forEach { pal ->
                        val selected = state.palette == pal
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { controller.updatePalette(pal) }
                                .padding(vertical = 6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(pal.accent),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = pal.displayName,
                                fontSize = 10.sp,
                                color = if (selected) pal.accent else OledColors.TextSecondary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = OledColors.Surface,
            title = { Text("清空缓存与节点黑名单？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将清理封面/阅读页磁盘缓存与 H@H 节点统计，已下载的离线书架与账号登录态不受影响。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCacheConfirm = false
                        controller.clearAllCaches()
                    },
                ) { Text("确认清理") }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LabCard(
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

@Composable
private fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else OledColors.Background,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
        modifier = modifier.clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else OledColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun oledFieldColors() = igonsoTextFieldColors()
