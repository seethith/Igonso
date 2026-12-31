package com.igonso.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.theme.OledColors
import com.igonso.eh.model.EhAuthCookie

/**
 * Visible official WebView login flow with OLED black background, strict host allowlist,
 * live cookie readiness detection, and automatic privacy wipe of WebView storage/cookies on exit.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(
    onCookiesExtracted: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var currentHost by remember { mutableStateOf("forums.e-hentai.org") }
    var pageError by remember { mutableStateOf("") }
    var detectedCookieReady by remember { mutableStateOf(false) }
    var detectedHasEx by remember { mutableStateOf(false) }

    fun collectMergedCookies(): String {
        val cm = CookieManager.getInstance()
        cm.flush()
        val mergedMap = linkedMapOf<String, String>()
        listOf(
            "https://forums.e-hentai.org",
            "https://e-hentai.org",
            "https://exhentai.org",
        ).forEach { domain ->
            cm.getCookie(domain).orEmpty().split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val k = part.substring(0, idx).trim()
                    val v = part.substring(idx + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty() &&
                        !v.equals("deleted", ignoreCase = true) &&
                        !v.equals("mystery", ignoreCase = true) &&
                        !v.equals("expired", ignoreCase = true)
                    ) {
                        mergedMap[k] = v
                    }
                }
            }
        }
        return mergedMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun refreshCookieDetection() {
        val parsed = EhAuthCookie.parse(collectMergedCookies())
        detectedCookieReady = parsed.isLoggedIn
        detectedHasEx = parsed.hasExAccess
    }

    fun wipeWebViewSession(view: WebView?) {
        runCatching {
            view?.clearCache(true)
            view?.clearHistory()
            view?.clearFormData()
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            val ref = webViewRef
            wipeWebViewSession(ref)
            ref?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
            webViewRef = null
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
                .background(OledColors.Background)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = OledColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "官方网页登录",
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
                Text(
                    text = if (detectedCookieReady) {
                        if (detectedHasEx) "已检测到表站+里站 Cookie" else "已检测到有效登录态"
                    } else {
                        currentHost
                    },
                    color = if (detectedCookieReady) OledColors.Success else OledColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { webViewRef?.reload() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = OledColors.TextSecondary)
            }
            if (detectedCookieReady && !detectedHasEx) {
                OutlinedButton(
                    onClick = { webViewRef?.loadUrl("https://exhentai.org/") },
                    shape = CircleShape,
                ) {
                    Text("拿里站", fontSize = 11.sp, maxLines = 1)
                }
            }
            Button(
                onClick = {
                    val combined = collectMergedCookies()
                    val parsed = EhAuthCookie.parse(combined)
                    if (!parsed.isLoggedIn) {
                        Toast.makeText(context, "尚未检测到有效登录 Cookie，请先在网页中完成登录", Toast.LENGTH_LONG).show()
                    } else {
                        wipeWebViewSession(webViewRef)
                        onCookiesExtracted(combined)
                    }
                },
                shape = CircleShape,
                colors = if (detectedCookieReady) {
                    ButtonDefaults.buttonColors(containerColor = OledColors.Success, contentColor = OledColors.Background)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(if (detectedCookieReady) "一键同步" else "提取", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        HitonseeDivider()

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                color = MaterialTheme.colorScheme.primary,
                trackColor = OledColors.SurfaceElevated,
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
            )
        }
        if (pageError.isNotBlank()) {
            Text(
                text = "页面加载受阻：$pageError（WebView 走系统网络，国内若打不开可改用「账密直连」或「Cookie 登录」）",
                color = OledColors.Warning,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OledColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase().orEmpty()
                            val host = uri.host?.lowercase().orEmpty()
                            if (scheme != "https") {
                                pageError = "已拦截非 HTTPS 跳转：$host"
                                return true
                            }
                            if (!isAllowedLoginHost(host)) {
                                pageError = "已拦截非 E-Hentai 域名跳转：$host"
                                return true
                            }
                            return false
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            pageError = ""
                            currentHost = runCatching { android.net.Uri.parse(url).host.orEmpty() }
                                .getOrDefault("").ifBlank { currentHost }
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            canGoBack = view?.canGoBack() == true
                            refreshCookieDetection()
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) {
                                pageError = error?.description?.toString().orEmpty().ifBlank { "网络连接失败" }
                            }
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                        }
                    }
                    loadUrl("https://forums.e-hentai.org/index.php?act=Login&CODE=00")
                    webViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal fun isAllowedLoginHost(host: String): Boolean {
    val h = host.trim().lowercase()
    return h == "e-hentai.org" || h.endsWith(".e-hentai.org") ||
        h == "exhentai.org" || h.endsWith(".exhentai.org") ||
        h == "hcaptcha.com" || h.endsWith(".hcaptcha.com") ||
        h == "challenges.cloudflare.com" ||
        h == "recaptcha.net" || h.endsWith(".recaptcha.net") ||
        h == "www.google.com" || h.endsWith(".gstatic.com") || h == "www.gstatic.com"
}
