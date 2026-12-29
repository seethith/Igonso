package com.igonso.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.igonso.app.ui.theme.OledColors
import com.igonso.eh.model.EhAuthCookie

/**
 * Visible official WebView login flow so the user can sign in to E-Hentai Forums / ExHentai
 * directly (including any official login challenges) and extract validated session cookies cleanly.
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
    var pageError by remember { mutableStateOf("") }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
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
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = OledColors.TextPrimary)
            }
            Text(
                text = "官方网页登录",
                color = OledColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val cm = CookieManager.getInstance()
                    cm.flush()
                    // Merge per-domain cookies in priority order so exhentai igneous is preserved & never overwritten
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
                                    !v.equals("mystery", ignoreCase = true)
                                ) {
                                    mergedMap[k] = v
                                }
                            }
                        }
                    }
                    val combined = mergedMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    val parsed = EhAuthCookie.parse(combined)
                    if (!parsed.isLoggedIn) {
                        Toast.makeText(context, "尚未检测到有效登录 Cookie，请先在网页中完成登录", Toast.LENGTH_LONG).show()
                    } else {
                        onCookiesExtracted(combined)
                    }
                },
            ) {
                Text("提取 Cookie", fontSize = 12.sp)
            }
        }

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
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            pageError = ""
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            canGoBack = view?.canGoBack() == true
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
