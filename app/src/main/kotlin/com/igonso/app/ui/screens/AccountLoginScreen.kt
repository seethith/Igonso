package com.igonso.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhAuthCookie

private enum class LoginModeTab(val label: String) {
    CREDENTIALS("账密直连"),
    COOKIE("Cookie 登录"),
    WEB("网页登录"),
}

/**
 * Obsidian Atelier Account & Login Studio:
 * 1. Proxy-free direct username/password login over SNI-less Channel A (`forums.e-hentai.org`)
 * 2. One-tap Cookie string or split-field (`ipb_member_id` / `ipb_pass_hash` / `igneous`) login
 * 3. Visible official WebView login (for accounts requiring interactive verification)
 */
@Composable
fun AccountLoginScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenWebLogin: () -> Unit,
) {
    val lab by controller.lab.collectAsState()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    var selectedTab by remember { mutableStateOf(LoginModeTab.CREDENTIALS) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showPassHash by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showLoginFormWhenLoggedIn by remember(lab.authCookie.isLoggedIn) { mutableStateOf(false) }
    val showLoginForm = !lab.authCookie.isLoggedIn || showLoginFormWhenLoggedIn

    var cookieRaw by remember { mutableStateOf("") }
    var memberId by remember { mutableStateOf("") }
    var passHash by remember { mutableStateOf("") }
    var igneous by remember { mutableStateOf("") }

    LaunchedEffect(lab.authCookie.isLoggedIn) {
        if (lab.authCookie.isLoggedIn && lab.imageLimits == null && !lab.isFetchingLimits) {
            controller.fetchLiveImageLimits()
        }
    }

    fun submitCredentials() {
        if (lab.isLoggingIn || username.isBlank() || password.isBlank()) return
        keyboard?.hide()
        controller.loginWithCredentials(username, password) {
            password = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .imePadding(),
    ) {
        HitonseeTopBar(
            title = "E-Hentai 账号与登录",
            subtitle = "解锁官方源站兜底、里站权限与云端收藏同步",
            onBack = {
                keyboard?.hide()
                onBack()
            },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Account Status Card
            val statusAccent = if (lab.authCookie.isLoggedIn) OledColors.Success else OledColors.Warning
            HitonseeSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = statusAccent.copy(alpha = 0.16f),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (lab.authCookie.isLoggedIn) Icons.Rounded.CheckCircle else Icons.Rounded.Person,
                                contentDescription = null,
                                tint = statusAccent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                lab.authCookie.hasExAccess -> "已登录 · 表站 + 里站 (ExHentai)"
                                lab.authCookie.isLoggedIn -> "已登录 · 表站 (E-Hentai)"
                                else -> "当前为游客模式（未登录）"
                            },
                            color = if (lab.authCookie.isLoggedIn) OledColors.Success else OledColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                        )
                        Text(
                            text = if (lab.authCookie.isLoggedIn) {
                                "Member ID: ${lab.authCookie.memberId} · 官方源站直出兜底已开启"
                            } else {
                                "登录后：当无代理 H@H 遇到黑洞集群时，自动走官方源站救图"
                            },
                            color = OledColors.TextSecondary,
                            fontSize = 11.5.sp,
                        )
                    }
                    if (lab.authCookie.isLoggedIn) {
                        IconButton(onClick = { controller.fetchLiveImageLimits() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新配额", tint = OledColors.TextSecondary)
                        }
                    }
                }

                lab.imageLimits?.let { limits ->
                    val ratio = if (limits.maximum > 0) {
                        (limits.current.toFloat() / limits.maximum.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val gaugeColor = if (limits.isLowQuota) OledColors.Danger else MaterialTheme.colorScheme.primary
                    HitonseeDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("图片配额 (Image Limits)", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                            Text(
                                text = "${limits.current} / ${limits.maximum}",
                                color = gaugeColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(OledColors.SurfaceElevated),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(ratio.coerceAtLeast(0.02f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(gaugeColor),
                            )
                        }
                    }
                }

                if (lab.authCookie.isLoggedIn) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { controller.verifyAccountAndExAccess() },
                            enabled = !lab.isLoggingIn,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("检测里站/刷新", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showLoginFormWhenLoggedIn = !showLoginFormWhenLoggedIn },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showLoginFormWhenLoggedIn) "收起" else "换号", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showLogoutConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = OledColors.Danger),
                            border = BorderStroke(1.dp, OledColors.Danger.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("退出", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }

            if (lab.loginMessage.isNotBlank()) {
                val msgAccent = if (lab.loginError) OledColors.Danger else OledColors.Success
                HitonseeSectionCard(contentPadding = 12.dp) {
                    Text(
                        text = lab.loginMessage,
                        color = msgAccent,
                        fontSize = 12.sp,
                    )
                    if (!lab.loginError && lab.authCookie.isLoggedIn) {
                        Button(
                            onClick = {
                                keyboard?.hide()
                                onBack()
                            },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("登录完成 · 返回继续浏览", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 2. Borderless 3-Way Mode Switcher & Form
            AnimatedVisibility(
                visible = showLoginForm,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        LoginModeTab.entries.forEach { tab ->
                            HitonseeBorderlessFilterTab(
                                label = tab.label,
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                            )
                        }
                    }

                    HitonseeSectionCard {
                            when (selectedTab) {
                                LoginModeTab.CREDENTIALS -> {
                                    Text("方式 1 · 账号密码无代理直连", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                    Text(
                                        text = "直连 forums.e-hentai.org（走无 SNI 通道，国内不开代理也能直连登录）。若账号触发官方人机验证，请切到「Cookie 登录」或「网页登录」。",
                                        color = OledColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.5.sp,
                                    )
                                    OutlinedTextField(
                                        value = username,
                                        onValueChange = { username = it },
                                        label = { Text("E-Hentai 论坛用户名") },
                                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                        colors = igonsoTextFieldColors(),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        label = { Text("密码") },
                                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                        trailingIcon = {
                                            IconButton(onClick = { showPassword = !showPassword }) {
                                                Icon(
                                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = "切换密码可见",
                                                )
                                            }
                                        },
                                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Done,
                                        ),
                                        keyboardActions = KeyboardActions(onDone = { submitCredentials() }),
                                        colors = igonsoTextFieldColors(),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Button(
                                        onClick = { submitCredentials() },
                                        enabled = !lab.isLoggingIn && username.isNotBlank() && password.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        if (lab.isLoggingIn) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("正在无代理直连登录...")
                                        } else {
                                            Text("登录 E-Hentai 账号", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                LoginModeTab.COOKIE -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "方式 2 · Cookie 快速登录",
                                            color = OledColors.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                                                if (clip.isBlank()) {
                                                    Toast.makeText(context, "剪贴板为空，请先复制 E 站 Cookie", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    cookieRaw = clip
                                                    val parsed = EhAuthCookie.parse(clip)
                                                    if (parsed.memberId.isNotBlank()) memberId = parsed.memberId
                                                    if (parsed.passHash.isNotBlank()) passHash = parsed.passHash
                                                    if (parsed.igneous.isNotBlank()) igneous = parsed.igneous
                                                    Toast.makeText(context, "已粘贴并自动拆分 Cookie 字段", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = CircleShape,
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("粘贴", fontSize = 11.5.sp)
                                        }
                                    }
                                    Text(
                                        text = "粘贴整段 Cookie 自动拆填，或手动填写下方字段；普通表站账号无需填 igneous，有里站权限会自动获取。",
                                        color = OledColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.5.sp,
                                    )
                                    OutlinedTextField(
                                        value = cookieRaw,
                                        onValueChange = { raw ->
                                            cookieRaw = raw
                                            val parsed = EhAuthCookie.parse(raw)
                                            if (parsed.memberId.isNotBlank()) memberId = parsed.memberId
                                            if (parsed.passHash.isNotBlank()) passHash = parsed.passHash
                                            if (parsed.igneous.isNotBlank()) igneous = parsed.igneous
                                        },
                                        label = { Text("整段 Cookie（选填，粘贴自动拆填）") },
                                        maxLines = 3,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = igonsoTextFieldColors(),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = memberId,
                                        onValueChange = { memberId = it.trim() },
                                        label = { Text("ipb_member_id（必填）") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                        colors = igonsoTextFieldColors(),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = passHash,
                                        onValueChange = { passHash = it.trim() },
                                        label = { Text("ipb_pass_hash（必填，默认掩码）") },
                                        trailingIcon = {
                                            IconButton(onClick = { showPassHash = !showPassHash }) {
                                                Icon(
                                                    if (showPassHash) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = "切换掩码",
                                                )
                                            }
                                        },
                                        visualTransformation = if (showPassHash) VisualTransformation.None else PasswordVisualTransformation(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                        colors = igonsoTextFieldColors(),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = igneous,
                                        onValueChange = { igneous = it.trim() },
                                        label = { Text("igneous（里站选填，留空自动探测）") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = {
                                            if (!lab.isLoggingIn && memberId.isNotBlank() && passHash.isNotBlank()) {
                                                keyboard?.hide()
                                                controller.loginWithCookieFields(memberId, passHash, igneous)
                                            }
                                        }),
                                        colors = igonsoTextFieldColors(),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Button(
                                        onClick = {
                                            keyboard?.hide()
                                            controller.loginWithCookieFields(memberId, passHash, igneous)
                                        },
                                        enabled = !lab.isLoggingIn && memberId.isNotBlank() && passHash.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        if (lab.isLoggingIn) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("正在验证登录态与里站权限...")
                                        } else {
                                            Text("保存 Cookie 并验证登录", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                LoginModeTab.WEB -> {
                                    Text("方式 3 · 官方网页登录（支持图形验证码）", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                    Text(
                                        text = "在内置浏览器打开 E-Hentai 官方登录页，手动登录后点右上角「一键同步」。\n提示：系统 WebView 走系统网络，提取 Cookie 后即可关闭代理继续全速直连。",
                                        color = OledColors.TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                    )
                                    Button(
                                        onClick = onOpenWebLogin,
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("打开 E-Hentai 官方登录页", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // Benefits Card
                HitonseeSectionCard(contentPadding = 14.dp) {
                    Text("为什么登录免费账号能显著提升体验？", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = "1. 游客模式下只给 H@H 志愿者节点；遇到黑洞集群时无官方兜底。\n" +
                            "2. 登录后可在「网络实验室」开启官方「仅 443 默认端口」策略（免费不扣 GP），且支持显式原图加载。\n" +
                            "3. 凭据默认由 Android Keystore AES-256-GCM 硬件加密保存，绝不外传。",
                        color = OledColors.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 17.5.sp,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = OledColors.Surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("确认退出登录？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将清除本机保存的登录 Cookie、里站权限与内置网页登录态，并切换回表站游客模式。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        controller.logoutAccount()
                        cookieRaw = ""
                        memberId = ""
                        passHash = ""
                        igneous = ""
                    },
                    shape = CircleShape,
                ) { Text("确认退出") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") }
            },
        )
    }
}
