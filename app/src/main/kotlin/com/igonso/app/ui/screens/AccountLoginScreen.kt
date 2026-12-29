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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhAuthCookie

/**
 * Dedicated E-Hentai / ExHentai account & login screen supporting:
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

    var selectedTab by remember { mutableIntStateOf(0) } // 0=账密直连, 1=Cookie登录, 2=官方网页
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showPassHash by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    // Security: when already logged in, keep login form collapsed by default and NEVER prefill plaintext secrets!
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "E-Hentai 账号与登录",
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    text = "登录普通账号即可自动解锁官方源站兜底与收藏同步",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Account Status & Benefits Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = OledColors.Surface,
                border = BorderStroke(
                    1.dp,
                    if (lab.authCookie.isLoggedIn) OledColors.Success.copy(alpha = 0.55f) else OledColors.Hairline,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (lab.authCookie.isLoggedIn) Icons.Rounded.CheckCircle else Icons.Rounded.Person,
                            contentDescription = null,
                            tint = if (lab.authCookie.isLoggedIn) OledColors.Success else OledColors.Warning,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    lab.authCookie.hasExAccess -> "已登录 · 表站 + 里站 (ExHentai) 已解锁"
                                    lab.authCookie.isLoggedIn -> "已登录 · 表站 (E-Hentai)"
                                    else -> "当前为游客模式（未登录）"
                                },
                                color = if (lab.authCookie.isLoggedIn) OledColors.Success else OledColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = if (lab.authCookie.isLoggedIn) {
                                    "Member ID: ${lab.authCookie.memberId} · 官方源站直出兜底已自动开启"
                                } else {
                                    "登录后：当无代理 H@H 遇到黑洞集群时，自动走 E 站官方源站直出救图"
                                },
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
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
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("图片配额 (Image Limits)", color = OledColors.TextSecondary, fontSize = 11.sp)
                                Text(
                                    text = "${limits.current} / ${limits.maximum}",
                                    color = if (limits.isLowQuota) OledColors.Danger else MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth().height(5.dp),
                                color = if (limits.isLowQuota) OledColors.Danger else MaterialTheme.colorScheme.primary,
                                trackColor = OledColors.SurfaceElevated,
                            )
                        }
                    }

                    if (lab.authCookie.isLoggedIn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { controller.verifyAccountAndExAccess() },
                                enabled = !lab.isLoggingIn,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("检测里站/刷新状态", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showLoginFormWhenLoggedIn = !showLoginFormWhenLoggedIn },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (showLoginFormWhenLoggedIn) "收起" else "换号", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showLogoutConfirm = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = OledColors.Danger),
                                border = BorderStroke(1.dp, OledColors.Danger.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("退出", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (lab.loginMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (lab.loginError) OledColors.Danger.copy(alpha = 0.14f) else OledColors.Success.copy(alpha = 0.14f),
                    border = BorderStroke(
                        1.dp,
                        if (lab.loginError) OledColors.Danger.copy(alpha = 0.5f) else OledColors.Success.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = lab.loginMessage,
                            color = if (lab.loginError) OledColors.Danger else OledColors.Success,
                            fontSize = 12.sp,
                        )
                        if (!lab.loginError && lab.authCookie.isLoggedIn) {
                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    onBack()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("登录完成 · 返回继续浏览", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // 2. 3-way login mode switcher + 3. Selected Login Form (collapsed when logged in to protect credentials)
            AnimatedVisibility(
                visible = showLoginForm,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LoginModeChip("账密直连", selectedTab == 0, Modifier.weight(1f)) { selectedTab = 0 }
                LoginModeChip("Cookie 登录", selectedTab == 1, Modifier.weight(1f)) { selectedTab = 1 }
                LoginModeChip("网页登录", selectedTab == 2, Modifier.weight(1f)) { selectedTab = 2 }
            }

            // 3. Selected Login Form
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = OledColors.Surface,
                border = BorderStroke(1.dp, OledColors.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (selectedTab) {
                        0 -> {
                            Text(
                                text = "方式 1：账号密码无代理直连登录",
                                color = OledColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = "直连 forums.e-hentai.org（走无 SNI 通道，国内不开代理也能直连登录）。若账号触发官方人机验证，请切到「Cookie 登录」或「网页登录」。",
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("E-Hentai 论坛用户名") },
                                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                colors = loginFieldColors(),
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
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitCredentials() }),
                                colors = loginFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = { submitCredentials() },
                                enabled = !lab.isLoggingIn && username.isNotBlank() && password.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(10.dp),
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
                                    Text("登录 E-Hentai 账号", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        1 -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "方式 2：Cookie 快速登录（免验证最稳）",
                                    color = OledColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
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
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("粘贴", fontSize = 11.sp)
                                }
                            }
                            Text(
                                text = "可以直接粘贴整段 Cookie（如 ipb_member_id=...; ipb_pass_hash=...），也可以分别填写下方字段；普通表站账号无需填 igneous，有里站权限会自动获取。",
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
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
                                label = { Text("整段 Cookie（选填，粘贴后自动拆填下方）") },
                                maxLines = 3,
                                colors = loginFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = memberId,
                                onValueChange = { memberId = it.trim() },
                                label = { Text("ipb_member_id（必填）") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                colors = loginFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = passHash,
                                onValueChange = { passHash = it.trim() },
                                label = { Text("ipb_pass_hash（必填，默认掩码保护）") },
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
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                colors = loginFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = igneous,
                                onValueChange = { igneous = it.trim() },
                                label = { Text("igneous（里站选填，留空将自动探测）") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    if (!lab.isLoggingIn && memberId.isNotBlank() && passHash.isNotBlank()) {
                                        keyboard?.hide()
                                        controller.loginWithCookieFields(memberId, passHash, igneous)
                                    }
                                }),
                                colors = loginFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    controller.loginWithCookieFields(memberId, passHash, igneous)
                                },
                                enabled = !lab.isLoggingIn && memberId.isNotBlank() && passHash.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(10.dp),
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
                                    Text("保存 Cookie 并验证登录", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        2 -> {
                            Text(
                                text = "方式 3：官方网页登录（支持图形验证码）",
                                color = OledColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = "在应用内置浏览器打开 E-Hentai 官方登录页，手动完成登录后点击右上角「提取 Cookie」即可自动同步。\n提示：Android 系统 WebView 走系统网络，国内若打不开网页可先开一下代理登录，提取后关掉代理照样全速直连使用。",
                                color = OledColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                            Button(
                                onClick = onOpenWebLogin,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("打开 E-Hentai 官方登录页", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = OledColors.SurfaceElevated,
                border = BorderStroke(1.dp, OledColors.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "为什么登录免费 E 站账号能显著提升无代理成功率？",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "1. 游客模式下 E 站只给 H@H 志愿者节点；遇到运营商黑洞集群时无退路。\n" +
                            "2. 登录后可在「网络实验室」一键开启官方「仅 443 默认端口」策略（免费不扣 GP），且每页附带官方源站原图入口兜底。\n" +
                            "3. 账号凭证仅保存在你本机私有存储，诊断报告导出会自动脱敏，绝不外传。",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = OledColors.Surface,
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
                ) { Text("确认退出") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LoginModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.Surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline,
        ),
        modifier = modifier.clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Text(
                text = label,
                color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun loginFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = OledColors.Hairline,
    focusedTextColor = OledColors.TextPrimary,
    unfocusedTextColor = OledColors.TextPrimary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = OledColors.TextSecondary,
)
