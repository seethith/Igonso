package com.igonso.app.ui.screens

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.theme.OledColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Curated reverse-image search engines tailored for doujinshi / manga / illustrations / cosplay.
 */
enum class ImageSearchEngine(
    val label: String,
    val url: String,
    val hint: String,
) {
    SOUTUBOT(
        label = "搜图Bot酱",
        url = "https://soutubot.moe/",
        hint = "本子 / 漫画单页与裁剪截图首选",
    ),
    SAUCENAO(
        label = "SauceNAO",
        url = "https://saucenao.com/",
        hint = "插画 / Pixiv / 商业志 / 画师溯源",
    ),
    YANDEX(
        label = "Yandex",
        url = "https://yandex.com/images/",
        hint = "Cosplay / AI 图 / 重度裁剪泛化识图",
    ),
    ASCII2D(
        label = "Ascii2D",
        url = "https://ascii2d.net/",
        hint = "Twitter/X 散图 / Pixiv / 局部特征",
    ),
    IQDB(
        label = "IQDB",
        url = "https://www.iqdb.org/",
        hint = "二次元图站聚合反查",
    );

    companion object {
        fun fromNameOrDefault(raw: String?): ImageSearchEngine =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: SOUTUBOT
    }
}

private val EH_WORKBENCH_GALLERY_REGEX = Regex(
    """^https?://(?:www\.)?(?:e-hentai|exhentai)\.org/g/(\d+)/([0-9a-fA-F]{6,16})(?:/.*|\?.*|$)""",
    RegexOption.IGNORE_CASE,
)

internal fun parseWorkbenchEhGalleryUrl(url: String): Pair<Long, String>? {
    val m = EH_WORKBENCH_GALLERY_REGEX.find(url.trim()) ?: return null
    val gid = m.groupValues[1].toLongOrNull()?.takeIf { it > 0L } ?: return null
    val token = m.groupValues[2].lowercase()
    return gid to token
}

/**
 * In-App Multi-Engine Reverse Image Search Workbench:
 * - Clean 1-tap engine switcher (`搜图Bot酱` / `SauceNAO` / `Yandex` / `Ascii2D` / `IQDB`)
 * - Automatic staged-image injection into `<input type="file">` (`onShowFileChooser`) so users
 *   never have to dig through their phone gallery repeatedly when trying multiple engines
 * - Visible WebView so users can naturally complete any site verification if prompted
 * - Native loop closure: intercepts `e-hentai.org/g/...` & `exhentai.org/g/...` links directly into
 *   Igonso's native DetailScreen, plus a 1-tap "站内搜" bridge from selected text / clipboard
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ImageSearchWorkbenchScreen(
    initialEngine: ImageSearchEngine = ImageSearchEngine.SOUTUBOT,
    imageLookupSessionId: String = "",
    onOpenGallery: (gid: Long, token: String) -> Unit,
    onOpenSearchWithQuery: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val scope = rememberCoroutineScope()

    var activeEngine by remember(initialEngine) { mutableStateOf(initialEngine) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var currentUrl by remember { mutableStateOf(initialEngine.url) }
    var currentHost by remember {
        mutableStateOf(runCatching { Uri.parse(initialEngine.url).host.orEmpty() }.getOrDefault(""))
    }
    var pageError by remember { mutableStateOf("") }

    // Staged image URI (pre-populated from imageLookupSessionId or last picked photo) for 1-tap auto-attach
    var stagedImageUri by remember(imageLookupSessionId) { mutableStateOf<Uri?>(null) }
    var stagedImageName by remember(imageLookupSessionId) { mutableStateOf("") }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    LaunchedEffect(imageLookupSessionId) {
        if (imageLookupSessionId.isBlank()) return@LaunchedEffect
        val payload = GalleryListSessionRegistry.getImageLookup(imageLookupSessionId) ?: return@LaunchedEffect
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val ext = when {
                    payload.fileName.endsWith(".png", ignoreCase = true) -> "png"
                    payload.fileName.endsWith(".webp", ignoreCase = true) -> "webp"
                    payload.fileName.endsWith(".gif", ignoreCase = true) -> "gif"
                    else -> "jpg"
                }
                val dir = File(context.cacheDir, "shared_pages").apply { mkdirs() }
                val outFile = File(dir, "workbench_staged.$ext")
                outFile.writeBytes(payload.bytes)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }.getOrNull()
        }
        if (uri != null) {
            stagedImageUri = uri
            stagedImageName = payload.fileName
        }
    }

    // Unified image picker: serves both manual "[换图]" and WebView `onShowFileChooser` when no image is staged
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { pickedUri: Uri? ->
        val callback = pendingFileChooserCallback
        pendingFileChooserCallback = null
        if (pickedUri != null) {
            // Stage the picked photo into cache so subsequent engine switches can reuse it seamlessly!
            scope.launch {
                val copiedUri = withContext(Dispatchers.IO) {
                    runCatching {
                        val prepared = prepareLookupImageBytes(context, pickedUri) ?: return@runCatching null
                        val ext = prepared.second.substringAfterLast('.', "jpg")
                        val dir = File(context.cacheDir, "shared_pages").apply { mkdirs() }
                        val outFile = File(dir, "workbench_staged.$ext")
                        outFile.writeBytes(prepared.first)
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile) to prepared.second
                    }.getOrNull()
                }
                if (copiedUri != null) {
                    stagedImageUri = copiedUri.first
                    stagedImageName = copiedUri.second
                } else {
                    stagedImageUri = pickedUri
                    stagedImageName = "已选图片"
                }
            }
            callback?.onReceiveValue(arrayOf(pickedUri))
        } else {
            callback?.onReceiveValue(null)
        }
    }

    fun switchEngine(engine: ImageSearchEngine) {
        activeEngine = engine
        pageError = ""
        currentUrl = engine.url
        currentHost = runCatching { Uri.parse(engine.url).host.orEmpty() }.getOrDefault(engine.label)
        webViewRef?.stopLoading()
        webViewRef?.loadUrl(engine.url)
    }

    fun bridgeSelectionOrClipboardToIgonso() {
        val view = webViewRef
        fun dispatchSeed(rawText: String) {
            val trimmed = rawText.trim()
            parseWorkbenchEhGalleryUrl(trimmed)?.let { (gid, token) ->
                onOpenGallery(gid, token)
                return
            }
            val cleaned = trimmed
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace(Regex("\\s+"), " ")
                .take(80)
                .trim()
            if (cleaned.isNotBlank() && !cleaned.startsWith("http://", true) && !cleaned.startsWith("https://", true)) {
                onOpenSearchWithQuery(cleaned)
            } else {
                onOpenSearchWithQuery("")
            }
        }
        if (view != null) {
            view.evaluateJavascript("(function(){try{return window.getSelection().toString();}catch(e){return '';}})()") { jsVal ->
                val selected = jsVal
                    ?.trim()
                    ?.removeSurrounding("\"")
                    ?.replace("\\n", " ")
                    ?.replace("\\\"", "\"")
                    ?.trim()
                    .orEmpty()
                if (selected.isNotBlank() && selected != "null") {
                    dispatchSeed(selected)
                } else {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                    dispatchSeed(clip)
                }
            }
        } else {
            onOpenSearchWithQuery("")
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileChooserCallback?.onReceiveValue(null)
            pendingFileChooserCallback = null
            val ref = webViewRef
            webViewRef = null
            ref?.apply {
                stopLoading()
                clearHistory()
                clearFormData()
                loadUrl("about:blank")
                (parent as? ViewGroup)?.removeView(this)
                destroy()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .imePadding(),
    ) {
        // Compact OLED Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = "多引擎识图",
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    maxLines = 1,
                )
                Text(
                    text = currentHost.ifBlank { activeEngine.hint },
                    color = OledColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { bridgeSelectionOrClipboardToIgonso() },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "拿选中文字或剪贴板去站内搜本",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = {
                    pageError = ""
                    webViewRef?.reload()
                },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = {
                    openExternalImageSearchUrl(
                        context = context,
                        url = currentUrl.ifBlank { activeEngine.url },
                        suppressAutoLock = suppressAutoLock,
                    )
                },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "在外部浏览器打开",
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        // Engine Switcher Chip Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ImageSearchEngine.entries.forEach { engine ->
                HitonseeTagChip(
                    label = engine.label,
                    selected = activeEngine == engine,
                    onClick = { switchEngine(engine) },
                )
            }
        }

        // Staged Auto-Attach Banner (lets user reuse the exact same image across all 5 engines in 1 tap!)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Rounded.Image,
                    contentDescription = null,
                    tint = if (stagedImageUri != null) MaterialTheme.colorScheme.primary else OledColors.TextMuted,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (stagedImageUri != null) {
                        "已暂存待搜图 · 点网页上传将自动填入"
                    } else {
                        "点网页上传选图后将自动暂存，切换引擎免重复找图"
                    },
                    color = if (stagedImageUri != null) OledColors.TextPrimary else OledColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        suppressAutoLock()
                        pendingFileChooserCallback = null
                        imagePicker.launch("image/*")
                    },
                    modifier = Modifier.height(28.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = if (stagedImageUri != null) "换图" else "预选图",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (stagedImageUri != null) {
                    IconButton(
                        onClick = {
                            stagedImageUri = null
                            stagedImageName = ""
                        },
                        modifier = Modifier.size(26.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "清除暂存图片",
                            tint = OledColors.TextMuted,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        } else {
            HitonseeDivider()
        }

        if (pageError.isNotBlank()) {
            Surface(
                color = OledColors.Danger.copy(alpha = 0.14f),
                shape = RoundedCornerShape(0.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "加载失败：$pageError（部分境外识图站需系统代理；可点右上角切换外部浏览器或换其他引擎）",
                    color = OledColors.Danger,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        // Native WebView Host
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(AndroidColor.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.setSupportMultipleWindows(false)
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        // Standard mobile Chrome UA without `; wv` token so sites render full mobile UI cleanly
                        val defaultUa = settings.userAgentString.orEmpty()
                        if (defaultUa.contains("; wv)")) {
                            settings.userAgentString = defaultUa.replace("; wv)", ")")
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                if (target.isBlank()) return false

                                // Close the loop: open matched E-Hentai / ExHentai galleries natively inside Igonso!
                                parseWorkbenchEhGalleryUrl(target)?.let { (gid, token) ->
                                    Toast.makeText(ctx, "已识别 E 站画廊 #$gid，正在站内打开", Toast.LENGTH_SHORT).show()
                                    onOpenGallery(gid, token)
                                    return true
                                }

                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                if (scheme != "http" && scheme != "https") {
                                    return true
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                pageError = ""
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    currentHost = runCatching { Uri.parse(url).host.orEmpty() }
                                        .getOrDefault("").ifBlank { currentHost }
                                }
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) currentUrl = url
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                if (!url.isNullOrBlank()) currentUrl = url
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

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                if (filePathCallback == null) return false
                                // Auto-inject staged image directly with zero extra gallery browsing!
                                val staged = stagedImageUri
                                if (staged != null) {
                                    filePathCallback.onReceiveValue(arrayOf(staged))
                                    Toast.makeText(
                                        ctx,
                                        "已自动填入待搜图片${if (stagedImageName.isNotBlank()) "（$stagedImageName）" else ""}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    return true
                                }
                                // Otherwise open native Android picker and remember the picked image for other engines
                                pendingFileChooserCallback?.onReceiveValue(null)
                                pendingFileChooserCallback = filePathCallback
                                suppressAutoLock()
                                return runCatching {
                                    imagePicker.launch("image/*")
                                    true
                                }.getOrElse {
                                    pendingFileChooserCallback = null
                                    filePathCallback.onReceiveValue(null)
                                    false
                                }
                            }
                        }

                        loadUrl(initialEngine.url)
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
