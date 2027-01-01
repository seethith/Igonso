package com.igonso.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.tags.EhTagSuggestion
import com.igonso.eh.tags.EhTagTranslator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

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
 * Splits an E-Hentai search query into individual tokens while preserving quoted multi-word tags
 * such as `parody:"goddess of victory nikke$"` and `-other:"ai generated$"`.
 */
internal fun parseSearchQueryTokens(raw: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var inQuotes = false
    for (ch in raw) {
        when {
            ch == '"' -> {
                inQuotes = !inQuotes
                cur.append(ch)
            }
            ch.isWhitespace() && !inQuotes -> {
                if (cur.isNotEmpty()) {
                    out.add(cur.toString())
                    cur.clear()
                }
            }
            else -> cur.append(ch)
        }
    }
    if (cur.isNotEmpty()) {
        out.add(cur.toString())
    }
    return out
}

/** Removes the token at [index] from a search query and normalizes spacing. */
internal fun removeSearchQueryToken(raw: String, index: Int): String {
    val tokens = parseSearchQueryTokens(raw)
    if (index !in tokens.indices) return raw
    return tokens.filterIndexed { i, _ -> i != index }.joinToString(" ")
}

/** Formats a raw E-Hentai search token with Chinese translation when recognized. */
internal fun formatSearchTokenLabel(token: String, translator: EhTagTranslator): Pair<String, Boolean> {
    val negated = token.startsWith("-")
    val body = if (negated) token.removePrefix("-") else token
    val colonIdx = body.indexOf(':')
    val display = if (colonIdx > 0 && ' ' !in body.substring(0, colonIdx)) {
        val ns = body.substring(0, colonIdx)
        val rawTag = body.substring(colonIdx + 1).trim().trim('"').removeSuffix("$")
        if (ns.equals("uploader", ignoreCase = true)) {
            "上传者:$rawTag"
        } else {
            val zh = translator.translateTag(ns, rawTag)
            if (zh.isNotBlank() && !zh.equals(rawTag, ignoreCase = true)) zh else rawTag
        }
    } else {
        body.trim('"').removeSuffix("$")
    }
    return display.ifBlank { body } to negated
}

/**
 * Clean Hitonsee-styled Search Screen for E-Hentai/ExHentai:
 * - Compact single-line 42dp search input bar (no standalone Search button; submits via IME Search)
 * - Top-bar Image Lookup icon opens a lightweight BottomSheet (Scheme A: zero bulky body card!)
 * - Multi-tag visual token chips (removable, translated, red for `-excluded`), supports pre-filling
 *   from GalleryListScreen or editing an existing QuickSearchBookmark
 * - Bilingual Chinese/English tag autocomplete (`+` include / `− 排除`)
 * - Preset chips, collapsible advanced filter, and recent search history
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    controller: IgonsoController,
    initialKeyword: String? = null,
    initialCategories: Set<EhCategory>? = null,
    initialMinRating: Int? = null,
    initialMinPages: Int? = null,
    initialMaxPages: Int? = null,
    initialShowExpunged: Boolean? = null,
    editingBookmarkId: String? = null,
    onBack: () -> Unit,
    onSearchSubmitted: (
        keyword: String,
        categories: Set<EhCategory>,
        minRating: Int,
        minPages: Int,
        maxPages: Int,
        showExpunged: Boolean,
    ) -> Unit,
    onImageLookupSubmitted: (sessionId: String) -> Unit = {},
    onOpenImageSearchWorkbench: (engine: ImageSearchEngine, sessionId: String) -> Unit = { _, _ -> },
    onOpenGallery: (Long, String, String) -> Unit = { _, _, _ -> },
) {
    val browse by controller.browse.collectAsState()
    val history by controller.searchHistory.collectAsState()
    val quickSearchBookmarks by controller.quickSearchBookmarks.collectAsState()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val uiScope = rememberCoroutineScope()

    val editingBookmark = remember(editingBookmarkId, quickSearchBookmarks) {
        editingBookmarkId?.let { id -> quickSearchBookmarks.firstOrNull { it.id == id } }
    }

    var bookmarkNameDraft by remember(editingBookmark?.id) {
        mutableStateOf(editingBookmark?.name.orEmpty())
    }
    var keyword by remember(initialKeyword, editingBookmark?.id) {
        mutableStateOf(editingBookmark?.keyword ?: initialKeyword ?: browse.keyword)
    }
    var selectedCategories by remember(initialCategories, editingBookmark?.id) {
        mutableStateOf(editingBookmark?.categories() ?: initialCategories ?: browse.selectedCategories)
    }
    var minRating by remember(initialMinRating, editingBookmark?.id) {
        mutableIntStateOf(editingBookmark?.minRating ?: initialMinRating ?: browse.minRating)
    }
    var minPagesText by remember(initialMinPages, editingBookmark?.id) {
        val v = editingBookmark?.minPages ?: initialMinPages ?: browse.minPages
        mutableStateOf(if (v > 0) v.toString() else "")
    }
    var maxPagesText by remember(initialMaxPages, editingBookmark?.id) {
        val v = editingBookmark?.maxPages ?: initialMaxPages ?: browse.maxPages
        mutableStateOf(if (v > 0) v.toString() else "")
    }
    var showExpunged by remember(initialShowExpunged, editingBookmark?.id) {
        mutableStateOf(editingBookmark?.showExpunged ?: initialShowExpunged ?: browse.showExpunged)
    }
    var showAdvanced by remember(editingBookmark?.id) {
        val hasAdv = (editingBookmark != null) && (
            editingBookmark.categoryNames.isNotEmpty() ||
                editingBookmark.minRating > 0 ||
                editingBookmark.minPages > 0 ||
                editingBookmark.maxPages > 0 ||
                editingBookmark.showExpunged
            )
        mutableStateOf(hasAdv)
    }
    var showSyntaxHelp by remember { mutableStateOf(false) }
    var showImageLookupSheet by remember { mutableStateOf(false) }
    var isProcessingImage by remember { mutableStateOf(false) }

    var imgSimilar by remember { mutableStateOf(true) }
    var imgCoversOnly by remember { mutableStateOf(false) }
    var imgShowExpunged by remember { mutableStateOf(true) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        showImageLookupSheet = false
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
            val sessionId = GalleryListSessionRegistry.putImageLookup(
                ImageLookupRequestPayload(
                    bytes = prepared.first,
                    fileName = prepared.second,
                    useSimilarity = imgSimilar,
                    coversOnly = imgCoversOnly,
                    showExpunged = imgShowExpunged,
                )
            )
            onImageLookupSubmitted(sessionId)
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

    val parsedTokens = remember(keyword) { parseSearchQueryTokens(keyword) }
    val directGalleryLink = remember(keyword) { parseGalleryDirectLink(keyword) }
    val advActiveCount = selectedCategories.size +
        (if (minRating > 0) 1 else 0) +
        (if (minPagesText.isNotBlank() || maxPagesText.isNotBlank()) 1 else 0) +
        (if (showExpunged) 1 else 0)

    fun safePageRange(): Pair<Int, Int> {
        val minP = minPagesText.toIntOrNull() ?: 0
        val maxP = maxPagesText.toIntOrNull() ?: 0
        return if (minP > 0 && maxP > 0 && minP > maxP) maxP to minP else minP to maxP
    }

    fun saveEditingBookmark() {
        val target = editingBookmark ?: return
        keyboard?.hide()
        val (safeMin, safeMax) = safePageRange()
        val trimmed = keyword.trim()
        val updated = target.copy(
            name = bookmarkNameDraft.trim().ifBlank { trimmed.ifBlank { target.name } }.take(64),
            keyword = trimmed,
            categoryNames = selectedCategories.map { it.name },
            minRating = minRating,
            minPages = safeMin,
            maxPages = safeMax,
            showExpunged = showExpunged,
        )
        controller.updateQuickSearchBookmark(updated)
        Toast.makeText(context, "已保存书签修改：${updated.name}", Toast.LENGTH_SHORT).show()
        onBack()
    }

    fun triggerSearch() {
        keyboard?.hide()
        val trimmed = keyword.trim()
        val exactLink = directGalleryLink?.takeIf { GALLERY_URL_REGEX.matches(trimmed) }
        if (exactLink != null) {
            onOpenGallery(exactLink.first, exactLink.second, "")
            return
        }
        val (safeMin, safeMax) = safePageRange()
        if (trimmed.isNotEmpty()) {
            controller.recordSearchHistory(trimmed)
        }
        onSearchSubmitted(trimmed, selectedCategories, minRating, safeMin, safeMax, showExpunged)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        HitonseeTopBar(
            title = if (editingBookmark != null) "编辑书签条件" else "搜索",
            subtitle = editingBookmark?.name,
            onBack = {
                keyboard?.hide()
                onBack()
            },
            actions = {
                if (editingBookmark == null) {
                    IconButton(
                        onClick = { showImageLookupSheet = true },
                        enabled = !isProcessingImage,
                        modifier = Modifier.testTag("search_image_lookup_btn"),
                    ) {
                        if (isProcessingImage) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Rounded.ImageSearch,
                                contentDescription = "以图搜本",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = { showSyntaxHelp = true }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "搜索语法",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )

        // Compact single-line Hitonsee search bar (no bulky standalone Search button; submits via keyboard Search!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = OledColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (keyword.isEmpty()) {
                    Text(
                        text = "画廊名 / 中文标签 / 直达链接",
                        color = OledColors.TextSecondary.copy(alpha = 0.65f),
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    singleLine = true,
                    textStyle = TextStyle(color = OledColors.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input_field"),
                )
            }
            if (keyword.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "清空",
                    tint = OledColors.TextSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { keyword = "" },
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
            // Bookmark Editing Header Card (when editing an existing QuickSearchBookmark)
            if (editingBookmark != null) {
                HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    OutlinedTextField(
                        value = bookmarkNameDraft,
                        onValueChange = { bookmarkNameDraft = it.take(64) },
                        label = { Text("书签名称", fontSize = 11.5.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = igonsoTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { saveEditingBookmark() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(42.dp),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("保存书签修改", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = { triggerSearch() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Text("预览结果", fontSize = 12.5.sp)
                        }
                    }
                }
            }

            // Direct Gallery URL Jump Card
            AnimatedVisibility(visible = directGalleryLink != null) {
                directGalleryLink?.let { link ->
                    HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboard?.hide()
                                    onOpenGallery(link.first, link.second, "")
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Column {
                                    Text("直达画廊链接", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                    Text("#${link.first} · ${link.second}", color = OledColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    onOpenGallery(link.first, link.second, "")
                                },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("打开", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Active Multi-Tag Tokens (visual removable chips for multi-tag combo search!)
            AnimatedVisibility(visible = parsedTokens.isNotEmpty() && directGalleryLink == null) {
                HitonseeSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "已组合条件 (${parsedTokens.size}，点击移除)",
                            color = OledColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "清空",
                            color = OledColors.Danger,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { keyword = "" }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        parsedTokens.forEachIndexed { idx, tok ->
                            val (label, negated) = remember(tok) {
                                formatSearchTokenLabel(tok, controller.engine.tagTranslator)
                            }
                            HitonseeTagChip(
                                label = if (negated) "× 排除:$label" else "× $label",
                                selected = !negated,
                                containerColor = if (negated) OledColors.Danger.copy(alpha = 0.16f) else null,
                                contentColor = if (negated) OledColors.Danger else null,
                                onClick = {
                                    val next = removeSearchQueryToken(keyword, idx)
                                    keyword = if (next.isEmpty()) "" else "$next "
                                },
                            )
                        }
                    }
                }
            }

            // Bilingual Tag Autocomplete
            AnimatedVisibility(visible = suggestions.isNotEmpty()) {
                HitonseeSectionCard {
                    Text("双语标签补全（点选追加，可连续组合多个）", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Column {
                        suggestions.forEachIndexed { idx, s ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val lastToken = keyword.substringAfterLast(' ')
                                        val negate = lastToken.startsWith("-")
                                        val prefix = if (' ' in keyword) keyword.substringBeforeLast(' ') + " " else ""
                                        val formatted = if (negate) "-${s.toSearchToken()}" else s.toSearchToken()
                                        keyword = "$prefix$formatted "
                                    }
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = s.zhName,
                                        color = OledColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${s.namespace}:${s.rawName}",
                                        color = OledColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                HitonseeTagChip(
                                    label = "− 排除",
                                    containerColor = OledColors.Danger.copy(alpha = 0.14f),
                                    contentColor = OledColors.Danger,
                                    onClick = {
                                        val prefix = if (' ' in keyword) keyword.substringBeforeLast(' ') + " " else ""
                                        keyword = "$prefix-${s.toSearchToken()} "
                                    },
                                )
                            }
                            if (idx < suggestions.lastIndex) HitonseeDivider()
                        }
                    }
                }
            }

            // Lazy Preset Tag Combos
            HitonseeSectionCard {
                Text("快捷标签", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = listOf(
                        "仅看中文" to "language:chinese$",
                        "屏蔽 AI" to "-other:\"ai generated$\"",
                        "全彩" to "other:\"full color$\"",
                        "无修正" to "other:uncensored$",
                        "单行本" to "other:tankoubon$",
                    )
                    presets.forEach { (label, token) ->
                        val tokenRegex = remember(token) {
                            Regex("(^|\\s)${Regex.escape(token)}(?=\\s|$)", RegexOption.IGNORE_CASE)
                        }
                        val active = tokenRegex.containsMatchIn(keyword)
                        HitonseeTagChip(
                            label = label,
                            selected = active,
                            onClick = {
                                keyword = if (active) {
                                    tokenRegex.replace(keyword, " ").replace(Regex("\\s+"), " ").trim()
                                } else {
                                    if (keyword.isBlank()) "$token " else "${keyword.trim()} $token "
                                }
                            },
                        )
                    }
                }
            }

            // Collapsible Advanced Filter
            HitonseeSectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("高级过滤", color = OledColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        if (advActiveCount > 0) {
                            Text(
                                text = "$advActiveCount 项",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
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
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                        HitonseeDivider()
                        Text("官方分类", color = OledColors.TextSecondary, fontSize = 12.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            EhCategory.entries.filter { it != EhCategory.PRIVATE }.forEach { cat ->
                                val active = cat in selectedCategories
                                HitonseeTagChip(
                                    label = cat.zhLabel,
                                    selected = active,
                                    onClick = {
                                        selectedCategories = if (active) selectedCategories - cat else selectedCategories + cat
                                    },
                                )
                            }
                        }
                        Text("最低评分", color = OledColors.TextSecondary, fontSize = 12.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            listOf(0 to "不限", 2 to "≥2★", 3 to "≥3★", 4 to "≥4★", 5 to "5★").forEach { (r, label) ->
                                HitonseeTagChip(
                                    label = label,
                                    selected = minRating == r,
                                    onClick = { minRating = r },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minPagesText,
                                onValueChange = { minPagesText = it.filter(Char::isDigit).take(5) },
                                label = { Text("最少页数", fontSize = 11.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = igonsoTextFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = maxPagesText,
                                onValueChange = { maxPagesText = it.filter(Char::isDigit).take(5) },
                                label = { Text("最多页数", fontSize = 11.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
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
                            Text("包含已删除画廊 (f_sh)", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                            Switch(checked = showExpunged, onCheckedChange = { showExpunged = it })
                        }
                    }
                }
            }

            // Recent Search History
            if (history.isNotEmpty() && editingBookmark == null) {
                HitonseeSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("最近搜索", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { controller.clearSearchHistory() }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空历史", tint = OledColors.TextSecondary, modifier = Modifier.size(14.dp))
                            Text("清空", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        history.forEach { item ->
                            HitonseeTagChip(
                                label = item,
                                onClick = {
                                    keyword = item
                                    triggerSearch()
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    // Scheme A: Lightweight Reverse Image Lookup BottomSheet (opened via top-bar ImageSearch icon)
    if (showImageLookupSheet) {
        HitonseeBottomSheet(
            onDismissRequest = { showImageLookupSheet = false },
            scrollable = false,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.ImageSearch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "官方以图搜本 (Image Lookup)",
                            color = OledColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                        )
                        Text(
                            text = "选择本地漫画单页或封面，直连官方反查原画廊",
                            color = OledColors.TextSecondary,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HitonseeTagChip(
                        label = "相似图匹配",
                        selected = imgSimilar,
                        onClick = { imgSimilar = !imgSimilar },
                    )
                    HitonseeTagChip(
                        label = "仅搜封面",
                        selected = imgCoversOnly,
                        onClick = { imgCoversOnly = !imgCoversOnly },
                    )
                    HitonseeTagChip(
                        label = "含已删除画廊",
                        selected = imgShowExpunged,
                        onClick = { imgShowExpunged = !imgShowExpunged },
                    )
                }
                Text(
                    text = "提示：官方反查适合未裁剪的完整单页/封面；若为局部截图、汉化重压图或 Cosplay，推荐直接用下方内置多引擎识图工作台",
                    color = OledColors.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.5.sp,
                )
                Button(
                    onClick = {
                        suppressAutoLock()
                        imagePicker.launch("image/*")
                    },
                    enabled = !isProcessingImage,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Text("选择图片并官方反查", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                HitonseeDivider()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "内置多引擎识图工作台（站内无缝切换 · 自动拦截 E 站画廊）",
                        color = OledColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ImageSearchEngine.entries.forEach { engine ->
                            HitonseeTagChip(
                                label = engine.label,
                                selected = engine == ImageSearchEngine.SOUTUBOT,
                                onClick = {
                                    showImageLookupSheet = false
                                    onOpenImageSearchWorkbench(engine, "")
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (showSyntaxHelp) {
        AlertDialog(
            onDismissRequest = { showSyntaxHelp = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("E-Hentai 搜索语法", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• 精确标签：female:sole_female$", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                    Text("• 排除标签：-other:\"ai generated$\"", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                    Text("• 组合条件：输入中文点选补全，可连续叠加多个标签", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                    Text("• 链接直达：直接粘贴 e-hentai.org/g/gid/token/", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                    Text("• 提交搜索：点击输入法右下角「搜索」键即可", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showSyntaxHelp = false }) { Text("知道了") }
            },
        )
    }
}

internal fun openExternalImageSearchUrl(
    context: Context,
    url: String,
    suppressAutoLock: () -> Unit = {},
) {
    suppressAutoLock()
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "未找到可用的浏览器应用", Toast.LENGTH_SHORT).show()
    }
}

internal suspend fun shareLookupImageExternally(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    suppressAutoLock: () -> Unit = {},
) {
    val ext = when {
        fileName.endsWith(".png", ignoreCase = true) -> "png"
        fileName.endsWith(".webp", ignoreCase = true) -> "webp"
        fileName.endsWith(".gif", ignoreCase = true) -> "gif"
        else -> "jpg"
    }
    val mime = when (ext) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
    val sharedUri = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared_pages").apply { mkdirs() }
            val outFile = File(dir, "lookup_share.$ext")
            outFile.writeBytes(bytes)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        }.getOrNull()
    }
    if (sharedUri == null) {
        Toast.makeText(context, "准备分享图片失败", Toast.LENGTH_SHORT).show()
        return
    }
    suppressAutoLock()
    runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, sharedUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "发送图片到识图应用"))
    }.onFailure {
        Toast.makeText(context, "无法唤起系统分享", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Robust Android 11+ image reader & downscaler for E-Hentai Official Reverse Image Lookup:
 * - Preserves untouched original bytes for JPEG/PNG/WebP/GIF up to 5 MB & 4096px so exact SHA-1
 *   (`f_shash`) matches are NEVER broken by unnecessary re-compression!
 * - Transcodes HEIC/HEIF/AVIF or oversized files cleanly via native `ImageDecoder` / `BitmapFactory`.
 */
internal fun prepareLookupImageBytes(context: Context, uri: Uri): Pair<ByteArray, String>? = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri).orEmpty().lowercase()

    // Fast path: preserve raw original bytes (<= 5 MB and <= 4096px) so SHA-1 exact hash stays intact
    val rawFileSize = runCatching {
        resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    }.getOrDefault(-1L)

    val isNativeEhFormat = mime == "image/jpeg" || mime == "image/png" || mime == "image/webp" || mime == "image/gif"
    if (rawFileSize in 1L..5_000_000L && isNativeEhFormat) {
        val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
        if (rawBytes != null && rawBytes.isNotEmpty()) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            if (bounds.outWidth > 0 && bounds.outHeight > 0 && maxSide <= 4096) {
                val ext = when (mime) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "jpg"
                }
                return@runCatching rawBytes to "lookup.$ext"
            }
        }
    }

    // Primary path: Android 11+ ImageDecoder (handles HEIF/HEIC/AVIF/WebP/PNG/JPEG in one stream pass!)
    val decodedViaImageDecoder = runCatching {
        val source = ImageDecoder.createSource(resolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val maxSide = maxOf(w, h)
            if (maxSide > 2048) {
                val ratio = 2048f / maxSide.toFloat()
                decoder.setTargetSize(
                    (w * ratio).toInt().coerceAtLeast(1),
                    (h * ratio).toInt().coerceAtLeast(1),
                )
            }
        }
    }.getOrNull()

    val bmp: Bitmap = decodedViaImageDecoder ?: run {
        // Fallback: single-read byte buffer -> BitmapFactory (works even on single-shot content streams!)
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        if (bytes.isEmpty()) return@runCatching null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@runCatching null
    }

    try {
        val out = ByteArrayOutputStream()
        if (!bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) return@runCatching null
        val resultBytes = out.toByteArray()
        if (resultBytes.isEmpty()) return@runCatching null
        resultBytes to "lookup.jpg"
    } finally {
        bmp.recycle()
    }
}.getOrNull()
