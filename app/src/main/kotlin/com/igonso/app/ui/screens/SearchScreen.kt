package com.igonso.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.ui.components.ObsidianGlassCard
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.tags.EhTagSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private val GALLERY_URL_REGEX = Regex(
    "(?:https?://(?:e-hentai|exhentai)\\.org/)?g/(\\d+)/([0-9a-fA-F]{6,16})/?",
    RegexOption.IGNORE_CASE,
)

private fun parseGalleryDirectLink(raw: String): Pair<Long, String>? {
    val match = GALLERY_URL_REGEX.find(raw.trim()) ?: return null
    val gid = match.groupValues[1].toLongOrNull()?.takeIf { it > 0L } ?: return null
    val token = match.groupValues[2].lowercase()
    return gid to token
}

/**
 * Dedicated Igonso Search & Official E-Hentai Reverse Image Search screen:
 * - Instant Gallery URL detector (`e-hentai.org/g/gid/token` or `g/gid/token`) for 1-tap direct open
 * - Bilingual Chinese/English tag autocomplete (async full-dictionary ranked search + 1-tap exclude)
 * - Valid E-Hentai syntax presets (`other:"full color$"`, `language:chinese$`, `-other:"ai generated$"`)
 * - Stream-first OOM-safe Reverse Image Search (off Main thread, suppresses auto-lock during photo picker)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onSearchSubmitted: () -> Unit,
    onOpenGallery: (Long, String, String) -> Unit = { _, _, _ -> },
) {
    val browse by controller.browse.collectAsState()
    val history by controller.searchHistory.collectAsState()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val uiScope = rememberCoroutineScope()

    var keyword by remember { mutableStateOf(browse.keyword) }
    var selectedCategories by remember { mutableStateOf(browse.selectedCategories) }
    var minRating by remember { mutableIntStateOf(browse.minRating) }
    var minPagesText by remember { mutableStateOf(if (browse.minPages > 0) browse.minPages.toString() else "") }
    var maxPagesText by remember { mutableStateOf(if (browse.maxPages > 0) browse.maxPages.toString() else "") }
    var showExpunged by remember { mutableStateOf(browse.showExpunged) }
    var showAdvanced by remember { mutableStateOf(false) }
    var isProcessingImage by remember { mutableStateOf(false) }

    var imgSimilar by remember { mutableStateOf(true) }
    var imgCoversOnly by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        uiScope.launch {
            isProcessingImage = true
            val prepared = withContext(Dispatchers.IO) {
                prepareLookupImageBytes(context, uri)
            }
            isProcessingImage = false
            if (prepared == null) {
                Toast.makeText(context, "读取图片失败，请选择有效的图片文件", Toast.LENGTH_SHORT).show()
                return@launch
            }
            keyboard?.hide()
            controller.searchByImageBytes(
                bytes = prepared.first,
                fileName = prepared.second,
                useSimilarity = imgSimilar,
                coversOnly = imgCoversOnly,
                showExpunged = showExpunged,
            )
            onSearchSubmitted()
        }
    }

    val suggestions by produceState<List<EhTagSuggestion>>(initialValue = emptyList(), key1 = keyword) {
        val rawFrag = keyword.substringAfterLast(' ').trim()
        val frag = rawFrag.removePrefix("-").trim('"')
        if (frag.isEmpty()) {
            value = emptyList()
        } else {
            delay(100L)
            value = withContext(Dispatchers.Default) {
                controller.engine.tagTranslator.suggest(frag, limit = 8)
            }
        }
    }

    val directGalleryLink = remember(keyword) { parseGalleryDirectLink(keyword) }

    fun triggerSearch() {
        keyboard?.hide()
        val trimmed = keyword.trim()
        val exactLink = directGalleryLink?.takeIf {
            GALLERY_URL_REGEX.matches(trimmed)
        }
        if (exactLink != null) {
            onOpenGallery(exactLink.first, exactLink.second, "")
            return
        }
        val minP = minPagesText.toIntOrNull() ?: 0
        val maxP = maxPagesText.toIntOrNull() ?: 0
        val (safeMin, safeMax) = if (minP > 0 && maxP > 0 && minP > maxP) maxP to minP else minP to maxP
        controller.submitSearch(
            keyword = keyword,
            categories = selectedCategories,
            minRating = minRating,
            minPages = safeMin,
            maxPages = safeMax,
            showExpunged = showExpunged,
        )
        onSearchSubmitted()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .imePadding(),
    ) {
        // Top search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                keyboard?.hide()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = OledColors.TextPrimary)
            }
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                placeholder = { Text("搜画廊 / 中文标签（如 碧蓝 / 黑丝 / 全彩）", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = OledColors.TextSecondary) },
                trailingIcon = {
                    if (keyword.isNotEmpty()) {
                        IconButton(onClick = { keyword = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                colors = igonsoTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = { triggerSearch() },
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("搜索", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1-Tap Direct Gallery URL Jump Card
            if (directGalleryLink != null) {
                ObsidianGlassCard(accent = MaterialTheme.colorScheme.primary) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyboard?.hide()
                                onOpenGallery(directGalleryLink.first, directGalleryLink.second, "")
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("识别到 E 站画廊链接", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text("画廊 #${directGalleryLink.first} · ${directGalleryLink.second}", color = OledColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                        Button(
                            onClick = {
                                keyboard?.hide()
                                onOpenGallery(directGalleryLink.first, directGalleryLink.second, "")
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text("直达画廊", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Bilingual Tag Autocomplete suggestions
            if (suggestions.isNotEmpty()) {
                ObsidianGlassCard(accent = MaterialTheme.colorScheme.primary) {
                    Text("中文标签自动补全（点按填入，或点右侧排除）", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    suggestions.forEach { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val lastToken = keyword.substringAfterLast(' ')
                                    val negate = lastToken.startsWith("-")
                                    val prefix = if (' ' in keyword) keyword.substringBeforeLast(' ') + " " else ""
                                    val formatted = if (negate) "-${s.toSearchToken()}" else s.toSearchToken()
                                    keyword = "$prefix$formatted "
                                }
                                .padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${s.zhName} (${s.namespace}:${s.rawName})",
                                color = OledColors.TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text("填入", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = OledColors.Danger.copy(alpha = 0.14f),
                                border = BorderStroke(0.5.dp, OledColors.Danger.copy(alpha = 0.45f)),
                                modifier = Modifier.clickable {
                                    val prefix = if (' ' in keyword) keyword.substringBeforeLast(' ') + " " else ""
                                    keyword = "$prefix-${s.toSearchToken()} "
                                },
                            ) {
                                Text(
                                    text = "- 排除",
                                    color = OledColors.Danger,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            // One-tap lazy preset chips (100% valid E-Hentai tag syntax!)
            ObsidianGlassCard {
                Text("懒人快捷组合（点按自动拼入搜索）", color = OledColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val presets = listOf(
                        "仅看中文" to "language:chinese$",
                        "屏蔽 AI" to "-other:\"ai generated$\"",
                        "全彩" to "other:\"full color$\"",
                        "无修正" to "other:uncensored$",
                        "同人单行本" to "other:tankoubon$",
                    )
                    presets.forEach { (label, token) ->
                        val tokenRegex = remember(token) {
                            Regex("(^|\\s)${Regex.escape(token)}(?=\\s|$)", RegexOption.IGNORE_CASE)
                        }
                        val active = tokenRegex.containsMatchIn(keyword)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier.clickable {
                                keyword = if (active) {
                                    tokenRegex.replace(keyword, " ").replace(Regex("\\s+"), " ").trim()
                                } else {
                                    if (keyword.isBlank()) "$token " else "${keyword.trim()} $token "
                                }
                            },
                        ) {
                            Text(
                                text = label,
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            // Official Reverse Image Search card
            ObsidianGlassCard(accent = MaterialTheme.colorScheme.secondary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("官方以图搜本 (Image Lookup)", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("选择本地截图或封面，自动压缩并直连反查原画廊出处", color = OledColors.TextSecondary, fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            suppressAutoLock()
                            imagePicker.launch("image/*")
                        },
                        enabled = !isProcessingImage,
                        shape = RoundedCornerShape(9.dp),
                    ) {
                        if (isProcessingImage) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(if (isProcessingImage) "处理中" else "选图搜本", fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("相似图匹配", color = OledColors.TextSecondary, fontSize = 11.sp)
                        Spacer(Modifier.width(4.dp))
                        Switch(checked = imgSimilar, onCheckedChange = { imgSimilar = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("仅搜封面", color = OledColors.TextSecondary, fontSize = 11.sp)
                        Spacer(Modifier.width(4.dp))
                        Switch(checked = imgCoversOnly, onCheckedChange = { imgCoversOnly = it })
                    }
                }
            }

            // Collapsible Advanced Search options
            ObsidianGlassCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("高级过滤（10 大分类 / 星级 / 页数区间）", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Icon(
                        if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = OledColors.TextSecondary,
                    )
                }
                AnimatedVisibility(
                    visible = showAdvanced,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            EhCategory.entries.filter { it != EhCategory.PRIVATE }.forEach { cat ->
                                val active = cat in selectedCategories
                                val catColor = Color(cat.colorHex)
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (active) catColor.copy(alpha = 0.25f) else OledColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, if (active) catColor else OledColors.Hairline),
                                    modifier = Modifier.clickable {
                                        selectedCategories = if (active) selectedCategories - cat else selectedCategories + cat
                                    },
                                ) {
                                    Text(
                                        text = cat.zhLabel,
                                        color = if (active) catColor else OledColors.TextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(0 to "星级不限", 2 to "≥2★", 3 to "≥3★", 4 to "≥4★", 5 to "5★").forEach { (r, label) ->
                                val active = minRating == r
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                                    modifier = Modifier.clickable { minRating = r },
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minPagesText,
                                onValueChange = { minPagesText = it.filter(Char::isDigit).take(5) },
                                label = { Text("最少页数", fontSize = 11.sp) },
                                singleLine = true,
                                colors = igonsoTextFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = maxPagesText,
                                onValueChange = { maxPagesText = it.filter(Char::isDigit).take(5) },
                                label = { Text("最多页数", fontSize = 11.sp) },
                                singleLine = true,
                                colors = igonsoTextFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("包含已删除画廊 (f_sh)", color = OledColors.TextSecondary, fontSize = 12.sp)
                            Switch(checked = showExpunged, onCheckedChange = { showExpunged = it })
                        }
                    }
                }
            }

            // Recent search history
            if (history.isNotEmpty()) {
                ObsidianGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("最近搜索", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { controller.clearSearchHistory() }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空历史", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        history.forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = OledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, OledColors.Hairline),
                                modifier = Modifier.clickable {
                                    keyword = item
                                    triggerSearch()
                                },
                            ) {
                                Text(
                                    text = item,
                                    color = OledColors.TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Stream-based bounds + downscaled decode so 50MB camera/PNG photos NEVER OOM during Reverse Image Search! */
internal fun prepareLookupImageBytes(context: Context, uri: Uri): Pair<ByteArray, String>? = runCatching {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return@runCatching null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

    val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
    val fileSize = runCatching {
        resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    }.getOrDefault(-1L)
    if (fileSize in 1L..1_500_000L && maxSide <= 1600) {
        val raw = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        if (raw.isEmpty()) return@runCatching null
        val ext = when (bounds.outMimeType) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        return@runCatching raw to "lookup.$ext"
    }

    var sample = 1
    while (maxSide / sample > 1600) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: return@runCatching null
    try {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        out.toByteArray() to "lookup.jpg"
    } finally {
        bmp.recycle()
    }
}.getOrNull()
