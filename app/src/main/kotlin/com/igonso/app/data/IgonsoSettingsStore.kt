package com.igonso.app.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchTab
import com.igonso.eh.tags.EhCommentFilter
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

data class PageBookmark(
    val gid: Long,
    val token: String,
    val title: String,
    val coverUrl: String,
    val pageIndex: Int,
    val totalPages: Int = 1,
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class BrowseSnapshotCache(
    val siteName: String,
    val tabName: String,
    val savedAtMs: Long,
    val items: List<GallerySummary>,
)

data class ReadHistoryEntry(
    val gid: Long,
    val token: String,
    val title: String,
    val coverUrl: String,
    val categoryName: String = EhCategory.MISC.name,
    val pages: Int = 0,
    val rating: Float = 0f,
    val language: String = "",
    val lastPage: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    fun toSummary(): GallerySummary = GallerySummary(
        gid = gid,
        token = token,
        title = title,
        coverUrl = coverUrl,
        category = runCatching { EhCategory.valueOf(categoryName) }.getOrDefault(EhCategory.MISC),
        pages = pages,
        rating = rating,
        language = language,
    )
}

data class IgonsoUiPrefs(
    val gridColumns: Int = 2,
    val onlyChinese: Boolean = false,
    val hideAi: Boolean = false,
    val blockedTags: List<String> = emptyList(),
    val commentFilterKeywords: List<String> = EhCommentFilter.DEFAULT_KEYWORDS,
    val readerModeName: String = "WEBTOON", // PAGER_LTR | PAGER_RTL | DOUBLE_LTR | DOUBLE_RTL | WEBTOON
    val keepScreenOn: Boolean = true,
    val volumeKeyPaging: Boolean = true,
    val showCornerHud: Boolean = true,
    val appLockEnabled: Boolean = false,
    val tapToTurn: Boolean = true,
    val orientationLock: String = "AUTO", // AUTO | PORTRAIT | LANDSCAPE
    val oledDimAlpha: Float = 0f, // 0f..0.75f
    val doublePageCoverOffset: Boolean = true,
    val autoCropMargins: Boolean = false,
    val readerBrightness: Float = -1f, // -1f = follow system, 0.02f..1.0f = manual
    val readerBgMode: String = "BLACK", // BLACK | DARK_GRAY | SEPIA_DARK
    val autoScrollSpeed: Int = 4, // 1..10
)

object CustomHostsParser {
    private val HEX_GROUP_REGEX = Regex("^[0-9a-fA-F]{1,4}$")
    private val HOST_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9_-]{0,61}[a-z0-9])?$")

    /** Parses `host ip1 ip2` or `ip host` lines (comments starting with `#` ignored) with IP deduplication. */
    fun parse(raw: String): Map<String, List<String>> {
        val out = linkedMapOf<String, LinkedHashSet<String>>()
        raw.lineSequence().forEach { line ->
            val cleaned = line.substringBefore('#').trim()
            if (cleaned.isEmpty()) return@forEach
            val parts = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.size < 2) return@forEach
            val firstLooksLikeIp = looksLikeIp(parts[0])
            if (firstLooksLikeIp) {
                val ip = parts[0]
                for (i in 1 until parts.size) {
                    val host = sanitizeHost(parts[i])
                    if (host != null) {
                        out.getOrPut(host) { LinkedHashSet() }.add(ip)
                    }
                }
            } else {
                val host = sanitizeHost(parts[0]) ?: return@forEach
                for (i in 1 until parts.size) {
                    if (looksLikeIp(parts[i])) {
                        out.getOrPut(host) { LinkedHashSet() }.add(parts[i])
                    }
                }
            }
        }
        return out.mapValues { (_, set) -> set.toList() }
    }

    fun format(map: Map<String, List<String>>): String =
        map.entries.joinToString("\n") { (host, ips) -> "$host ${ips.distinct().joinToString(" ")}" }

    /** Validates a hostname or leading wildcard (`*.example.com`), rejecting IP literals & malformed patterns. */
    internal fun sanitizeHost(raw: String): String? {
        val cleaned = raw.replace("\r", "").replace("\n", "").trim().lowercase()
        if (cleaned.isEmpty() || cleaned.length > 253 || cleaned.contains("://") || cleaned.contains('/')) return null
        if (looksLikeIp(cleaned)) return null
        val withoutWildcard = if (cleaned.startsWith("*.")) {
            val rest = cleaned.removePrefix("*.")
            if (rest.isEmpty() || !rest.contains('.')) return null
            rest
        } else {
            if (cleaned.contains('*')) return null
            cleaned
        }
        val labels = withoutWildcard.split('.')
        if (labels.any { !HOST_LABEL_REGEX.matches(it) }) return null
        return cleaned
    }

    internal fun looksLikeIp(token: String): Boolean {
        if (token.isEmpty() || token.contains("://") || token.contains('/')) return false
        if (isValidIpv4(token)) return true
        return isValidIpv6(token)
    }

    private fun isValidIpv4(token: String): Boolean {
        val segs = token.split('.')
        return segs.size == 4 && segs.all { s ->
            s.isNotEmpty() && s.length <= 3 && s.all(Char::isDigit) && s.toIntOrNull()?.let { it in 0..255 } == true
        }
    }

    /** Strict RFC-compliant IPv6 validator (pure Kotlin, safe on both Android & JVM unit tests). */
    private fun isValidIpv6(raw: String): Boolean {
        val token = raw.substringBefore('%')
        if (!token.contains(':') || token.contains(":::")) return false
        val doubleColonParts = token.split("::")
        if (doubleColonParts.size > 2) return false
        val hasCompression = doubleColonParts.size == 2
        val left = if (doubleColonParts[0].isEmpty()) emptyList() else doubleColonParts[0].split(':')
        val right = if (!hasCompression || doubleColonParts[1].isEmpty()) emptyList() else doubleColonParts[1].split(':')
        val allGroups = left + right
        if (allGroups.isEmpty()) return token == "::"
        val lastIsIpv4 = allGroups.last().contains('.') && isValidIpv4(allGroups.last())
        val hexGroups = if (lastIsIpv4) allGroups.dropLast(1) else allGroups
        if (hexGroups.any { !HEX_GROUP_REGEX.matches(it) }) return false
        val groupCount = hexGroups.size + if (lastIsIpv4) 2 else 0
        return if (hasCompression) groupCount < 8 else groupCount == 8
    }
}

class IgonsoSettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("igonso_settings", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val browseSnapshotFile = File(appContext.cacheDir, "browse_snapshot_v1.json")

    // In-memory history & bookmark caches + single-thread debounced disk persistence (zero Main-thread Gson on page swipe!)
    private val historyLock = Any()
    private var cachedReadHistory: List<ReadHistoryEntry>? = null
    private var cachedSearchHistory: List<String>? = null
    private var cachedPageBookmarks: List<PageBookmark>? = null
    private val ioScheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "igonso-prefs-io").apply { isDaemon = true }
    }
    private var pendingReadHistoryFlush: ScheduledFuture<*>? = null

    fun loadNetworkConfig(): EhNetworkConfig {
        val site = runCatching {
            EhSite.valueOf(prefs.getString(KEY_SITE, EhSite.E_HENTAI.name) ?: EhSite.E_HENTAI.name)
        }.getOrDefault(EhSite.E_HENTAI)
        val routing = runCatching {
            EhRoutingMode.valueOf(
                prefs.getString(KEY_ROUTING, EhRoutingMode.DIRECT_DOH.name) ?: EhRoutingMode.DIRECT_DOH.name
            )
        }.getOrDefault(EhRoutingMode.DIRECT_DOH)
        val proxyType = runCatching {
            EhProxyType.valueOf(
                prefs.getString(KEY_PROXY_TYPE, EhProxyType.SYSTEM.name) ?: EhProxyType.SYSTEM.name
            )
        }.getOrDefault(EhProxyType.SYSTEM)
        val proxyHost = prefs.getString(KEY_PROXY_HOST, "127.0.0.1") ?: "127.0.0.1"
        val proxyPort = prefs.getInt(KEY_PROXY_PORT, 7890).coerceIn(1, 65535)
        val dohEnabled = prefs.getBoolean(KEY_DOH_ENABLED, true)
        val dohServerId = prefs.getString(KEY_DOH_SERVER, "alidns") ?: "alidns"
        val useBuiltinHosts = prefs.getBoolean(KEY_USE_BUILTIN_HOSTS, true)
        val sniBypassEnabled = prefs.getBoolean(KEY_SNI_BYPASS, true)
        val preferIpv6 = prefs.getBoolean(KEY_PREFER_IPV6, false)
        val customDohUrl = prefs.getString(KEY_CUSTOM_DOH, "") ?: ""
        val customHostsRaw = prefs.getString(KEY_CUSTOM_HOSTS, "") ?: ""
        val baseOverride = prefs.getString(KEY_BASE_OVERRIDE, "")?.takeIf { it.isNotBlank() }

        return EhNetworkConfig(
            site = site,
            routingMode = routing,
            proxy = EhProxyConfig(type = proxyType, host = proxyHost, port = proxyPort),
            useBuiltinHosts = useBuiltinHosts,
            sniBypassEnabled = sniBypassEnabled,
            dohEnabled = dohEnabled,
            dohServerId = dohServerId,
            customDohUrl = customDohUrl,
            preferIpv6 = preferIpv6,
            customHostIps = CustomHostsParser.parse(customHostsRaw),
            baseUrlOverride = baseOverride,
        )
    }

    fun saveNetworkConfig(config: EhNetworkConfig) {
        prefs.edit().applyNetworkConfig(config).apply()
    }

    private fun SharedPreferences.Editor.applyNetworkConfig(config: EhNetworkConfig): SharedPreferences.Editor =
        putString(KEY_SITE, config.site.name)
            .putString(KEY_ROUTING, config.routingMode.name)
            .putString(KEY_PROXY_TYPE, config.proxy.type.name)
            .putString(KEY_PROXY_HOST, config.proxy.host)
            .putInt(KEY_PROXY_PORT, config.proxy.port.coerceIn(1, 65535))
            .putBoolean(KEY_USE_BUILTIN_HOSTS, config.useBuiltinHosts)
            .putBoolean(KEY_SNI_BYPASS, config.sniBypassEnabled)
            .putBoolean(KEY_DOH_ENABLED, config.dohEnabled)
            .putString(KEY_DOH_SERVER, config.dohServerId)
            .putString(KEY_CUSTOM_DOH, config.customDohUrl)
            .putBoolean(KEY_PREFER_IPV6, config.preferIpv6)
            .putString(KEY_CUSTOM_HOSTS, CustomHostsParser.format(config.customHostIps))
            .putString(KEY_BASE_OVERRIDE, config.baseUrlOverride.orEmpty())

    fun loadAuthCookie(): EhAuthCookie = EhAuthCookie(
        memberId = prefs.getString(KEY_COOKIE_MEMBER, "").orEmpty(),
        passHash = prefs.getString(KEY_COOKIE_PASS, "").orEmpty(),
        igneous = prefs.getString(KEY_COOKIE_IGNEOUS, "").orEmpty(),
        sk = prefs.getString(KEY_COOKIE_SK, "").orEmpty(),
        uconfig = prefs.getString(KEY_COOKIE_UCONFIG, "").orEmpty(),
    )

    fun saveAuthCookie(cookie: EhAuthCookie) {
        prefs.edit().applyAuthCookie(cookie).apply()
    }

    private fun SharedPreferences.Editor.applyAuthCookie(cookie: EhAuthCookie): SharedPreferences.Editor =
        putString(KEY_COOKIE_MEMBER, cookie.memberId)
            .putString(KEY_COOKIE_PASS, cookie.passHash)
            .putString(KEY_COOKIE_IGNEOUS, cookie.igneous)
            .putString(KEY_COOKIE_SK, cookie.sk)
            .putString(KEY_COOKIE_UCONFIG, cookie.uconfig)

    fun loadPaletteId(): String = prefs.getString(KEY_PALETTE, "linear") ?: "linear"

    fun savePaletteId(id: String) {
        prefs.edit().putString(KEY_PALETTE, id).apply()
    }

    fun loadUiPrefs(): IgonsoUiPrefs {
        val blockedRaw = prefs.getString(KEY_BLOCKED_TAGS, "").orEmpty()
        val blocked = blockedRaw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val commentKeywords = if (prefs.contains(KEY_COMMENT_FILTER)) {
            val raw = prefs.getString(KEY_COMMENT_FILTER, "").orEmpty()
            EhCommentFilter.normalizeKeywords(raw.split('\n'))
        } else {
            EhCommentFilter.DEFAULT_KEYWORDS
        }
        return IgonsoUiPrefs(
            gridColumns = prefs.getInt(KEY_GRID_COLUMNS, 2).coerceIn(2, 3),
            onlyChinese = prefs.getBoolean(KEY_ONLY_CHINESE, false),
            hideAi = prefs.getBoolean(KEY_HIDE_AI, false),
            blockedTags = blocked,
            commentFilterKeywords = commentKeywords,
            readerModeName = sanitizeReaderMode(prefs.getString(KEY_READER_MODE, "WEBTOON")),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
            volumeKeyPaging = prefs.getBoolean(KEY_VOLUME_PAGING, true),
            showCornerHud = prefs.getBoolean(KEY_CORNER_HUD, true),
            appLockEnabled = prefs.getBoolean(KEY_APP_LOCK, false),
            tapToTurn = prefs.getBoolean(KEY_TAP_TO_TURN, true),
            orientationLock = sanitizeOrientationLock(prefs.getString(KEY_ORIENTATION_LOCK, "AUTO")),
            oledDimAlpha = prefs.getFloat(KEY_OLED_DIM_ALPHA, 0f).takeIf { it.isFinite() }?.coerceIn(0f, 0.75f) ?: 0f,
            doublePageCoverOffset = prefs.getBoolean(KEY_DOUBLE_PAGE_COVER_OFFSET, true),
            autoCropMargins = prefs.getBoolean(KEY_AUTO_CROP_MARGINS, false),
            readerBrightness = sanitizeReaderBrightness(prefs.getFloat(KEY_READER_BRIGHTNESS, -1f)),
            readerBgMode = sanitizeReaderBgMode(prefs.getString(KEY_READER_BG_MODE, "BLACK")),
            autoScrollSpeed = prefs.getInt(KEY_AUTO_SCROLL_SPEED, 4).coerceIn(1, 10),
        )
    }

    fun saveUiPrefs(ui: IgonsoUiPrefs) {
        prefs.edit().applyUiPrefs(ui).apply()
    }

    private fun SharedPreferences.Editor.applyUiPrefs(ui: IgonsoUiPrefs): SharedPreferences.Editor =
        putInt(KEY_GRID_COLUMNS, ui.gridColumns.coerceIn(2, 3))
            .putBoolean(KEY_ONLY_CHINESE, ui.onlyChinese)
            .putBoolean(KEY_HIDE_AI, ui.hideAi)
            .putString(KEY_BLOCKED_TAGS, ui.blockedTags.map(::stripNewlines).filter { it.isNotEmpty() }.distinct().joinToString("\n"))
            .putString(KEY_COMMENT_FILTER, EhCommentFilter.normalizeKeywords(ui.commentFilterKeywords.map(::stripNewlines)).joinToString("\n"))
            .putString(KEY_READER_MODE, sanitizeReaderMode(ui.readerModeName))
            .putBoolean(KEY_KEEP_SCREEN_ON, ui.keepScreenOn)
            .putBoolean(KEY_VOLUME_PAGING, ui.volumeKeyPaging)
            .putBoolean(KEY_CORNER_HUD, ui.showCornerHud)
            .putBoolean(KEY_APP_LOCK, ui.appLockEnabled)
            .putBoolean(KEY_TAP_TO_TURN, ui.tapToTurn)
            .putString(KEY_ORIENTATION_LOCK, sanitizeOrientationLock(ui.orientationLock))
            .putFloat(KEY_OLED_DIM_ALPHA, ui.oledDimAlpha.takeIf { it.isFinite() }?.coerceIn(0f, 0.75f) ?: 0f)
            .putBoolean(KEY_DOUBLE_PAGE_COVER_OFFSET, ui.doublePageCoverOffset)
            .putBoolean(KEY_AUTO_CROP_MARGINS, ui.autoCropMargins)
            .putFloat(KEY_READER_BRIGHTNESS, sanitizeReaderBrightness(ui.readerBrightness))
            .putString(KEY_READER_BG_MODE, sanitizeReaderBgMode(ui.readerBgMode))
            .putInt(KEY_AUTO_SCROLL_SPEED, ui.autoScrollSpeed.coerceIn(1, 10))

    fun loadTagDbUpdatedAtMs(): Long = prefs.getLong(KEY_TAG_DB_UPDATED_AT, 0L)

    fun saveTagDbUpdatedAtMs(ts: Long) {
        prefs.edit().putLong(KEY_TAG_DB_UPDATED_AT, ts).apply()
    }

    /** Exports full settings, filters, palette, search & reading history as portable JSON (optionally sanitized). */
    fun exportBackupJson(includeAuthCookies: Boolean = false): String {
        val root = JsonObject()
        root.addProperty("schemaVersion", SUPPORTED_SCHEMA_VERSION)
        root.addProperty("exportedAtMs", System.currentTimeMillis())
        root.addProperty("paletteId", loadPaletteId())
        root.add("networkConfig", gson.toJsonTree(loadNetworkConfig()))
        root.add("uiPrefs", gson.toJsonTree(loadUiPrefs()))
        root.add("searchHistory", gson.toJsonTree(loadSearchHistory()))
        root.add("readHistory", gson.toJsonTree(loadReadHistory()))
        root.add("pageBookmarks", gson.toJsonTree(loadPageBookmarks()))
        if (includeAuthCookies) {
            root.add("authCookie", gson.toJsonTree(loadAuthCookie()))
        }
        return gson.toJson(root)
    }

    /**
     * Validates and atomically restores a backup JSON file created by [exportBackupJson].
     * Manually parses every field with null-safe defaults so missing/malformed keys can never
     * NPE Kotlin non-null properties or leave preferences half-written.
     */
    fun importBackupJson(rawJson: String): String {
        val root = runCatching { gson.fromJson(rawJson, JsonObject::class.java) }.getOrNull()
            ?: throw IllegalArgumentException("备份文件 JSON 格式无效")
        val schema = root.optInt("schemaVersion", -1)
        if (schema !in 1..SUPPORTED_SCHEMA_VERSION) {
            throw IllegalArgumentException("不受支持的备份文件版本（schemaVersion=$schema）")
        }
        val knownKeys = listOf("paletteId", "networkConfig", "uiPrefs", "searchHistory", "readHistory", "pageBookmarks", "authCookie")
        if (knownKeys.none { root.has(it) }) {
            throw IllegalArgumentException("备份文件缺少有效配置项")
        }

        val currentNet = loadNetworkConfig()
        val currentUi = loadUiPrefs()
        val editor = prefs.edit()

        root.optString("paletteId")?.takeIf { it.isNotBlank() }?.let { editor.putString(KEY_PALETTE, it) }

        root.optObject("networkConfig")?.let { obj ->
            val net = parseNetworkConfigSafe(obj, currentNet)
            editor.applyNetworkConfig(net)
        }

        root.optObject("uiPrefs")?.let { obj ->
            val ui = parseUiPrefsSafe(obj, currentUi)
            editor.applyUiPrefs(ui)
        }

        var newSearchHistory: List<String>? = null
        root.get("searchHistory")?.takeIf { it.isJsonArray }?.let { el ->
            val list = el.asJsonArray.mapNotNull { item ->
                if (item.isJsonPrimitive) stripNewlines(item.asString).takeIf { it.isNotEmpty() } else null
            }.distinct().take(20)
            newSearchHistory = list
            editor.putString(KEY_SEARCH_HISTORY, list.joinToString("\n"))
        }

        var restoredHistory = 0
        var newReadHistory: List<ReadHistoryEntry>? = null
        root.get("readHistory")?.takeIf { it.isJsonArray }?.let { el ->
            val parsed = el.asJsonArray.mapNotNull { item ->
                if (item.isJsonObject) parseReadHistorySafe(item.asJsonObject) else null
            }.distinctBy { it.gid }.take(120)
            restoredHistory = parsed.size
            newReadHistory = parsed
            editor.putString(KEY_READ_HISTORY, gson.toJson(parsed))
        }

        var restoredBookmarks = 0
        var newBookmarks: List<PageBookmark>? = null
        root.get("pageBookmarks")?.takeIf { it.isJsonArray }?.let { el ->
            val parsed = el.asJsonArray.mapNotNull { item ->
                if (item.isJsonObject) parsePageBookmarkSafe(item.asJsonObject) else null
            }.distinctBy { it.gid to it.pageIndex }.take(300)
            restoredBookmarks = parsed.size
            newBookmarks = parsed
            editor.putString(KEY_PAGE_BOOKMARKS, gson.toJson(parsed))
        }

        var restoredCookie = false
        root.optObject("authCookie")?.let { obj ->
            val cookie = EhAuthCookie(
                memberId = obj.optString("memberId").orEmpty(),
                passHash = obj.optString("passHash").orEmpty(),
                igneous = obj.optString("igneous").orEmpty(),
                sk = obj.optString("sk").orEmpty(),
                uconfig = obj.optString("uconfig").orEmpty(),
            )
            if (cookie.isLoggedIn) {
                editor.applyAuthCookie(cookie)
                restoredCookie = true
            }
        }

        // Cancel any queued debounced history flush & update RAM BEFORE commit so ioScheduler cannot overwrite!
        synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
            newSearchHistory?.let { cachedSearchHistory = it }
            newReadHistory?.let { cachedReadHistory = it }
            newBookmarks?.let { cachedPageBookmarks = it }
        }
        editor.commit()
        val bmText = if (restoredBookmarks > 0) "、$restoredBookmarks 条书签" else ""
        return "已恢复设置、筛选词、$restoredHistory 条历史$bmText${if (restoredCookie) "（含登录态）" else ""}"
    }

    fun loadSearchHistory(): List<String> = synchronized(historyLock) {
        cachedSearchHistory ?: run {
            val raw = prefs.getString(KEY_SEARCH_HISTORY, "").orEmpty()
            raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20)
                .also { cachedSearchHistory = it }
        }
    }

    fun addSearchHistory(query: String): List<String> {
        val clean = stripNewlines(query)
        if (clean.isBlank()) return loadSearchHistory()
        val next = synchronized(historyLock) {
            val base = loadSearchHistory()
            (listOf(clean) + base.filterNot { it.equals(clean, ignoreCase = true) }).take(20).also {
                cachedSearchHistory = it
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedSearchHistory ?: next }
            prefs.edit().putString(KEY_SEARCH_HISTORY, latest.joinToString("\n")).apply()
        }
        return next
    }

    fun clearSearchHistory() {
        synchronized(historyLock) { cachedSearchHistory = emptyList() }
        ioScheduler.execute { prefs.edit().remove(KEY_SEARCH_HISTORY).apply() }
    }

    fun loadReadHistory(): List<ReadHistoryEntry> = synchronized(historyLock) {
        cachedReadHistory ?: run {
            val raw = prefs.getString(KEY_READ_HISTORY, "").orEmpty()
            val list = if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching {
                    val type = object : TypeToken<List<ReadHistoryEntry>>() {}.type
                    gson.fromJson<List<ReadHistoryEntry>>(raw, type).orEmpty()
                }.getOrDefault(emptyList())
            }
            cachedReadHistory = list
            list
        }
    }

    fun loadReadProgress(gid: Long): Int =
        loadReadHistory().firstOrNull { it.gid == gid }?.lastPage ?: 1

    /** O(1) in-memory update + debounced background disk write so swiping pages NEVER blocks Main thread! */
    fun recordReadHistory(entry: ReadHistoryEntry): List<ReadHistoryEntry> {
        val updated = synchronized(historyLock) {
            val existing = loadReadHistory().filterNot { it.gid == entry.gid }
            (listOf(entry.copy(updatedAtMs = System.currentTimeMillis())) + existing).take(120).also {
                cachedReadHistory = it
            }
        }
        scheduleReadHistoryFlush()
        return updated
    }

    fun removeReadHistory(gid: Long): List<ReadHistoryEntry> {
        val updated = synchronized(historyLock) {
            loadReadHistory().filterNot { it.gid == gid }.also { cachedReadHistory = it }
        }
        flushPendingWrites(sync = false)
        return updated
    }

    fun clearReadHistory() {
        synchronized(historyLock) {
            cachedReadHistory = emptyList()
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
        }
        ioScheduler.execute { prefs.edit().remove(KEY_READ_HISTORY).apply() }
    }

    // ---- Single-Page Bookmarks (Account-free favorite pages) ----

    fun loadPageBookmarks(): List<PageBookmark> = synchronized(historyLock) {
        cachedPageBookmarks ?: run {
            val raw = prefs.getString(KEY_PAGE_BOOKMARKS, "").orEmpty()
            val list = if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching {
                    val type = object : TypeToken<List<PageBookmark>>() {}.type
                    gson.fromJson<List<PageBookmark>>(raw, type).orEmpty()
                }.getOrDefault(emptyList())
            }
            cachedPageBookmarks = list
            list
        }
    }

    fun togglePageBookmark(bookmark: PageBookmark): Pair<Boolean, List<PageBookmark>> {
        var added = false
        val updated = synchronized(historyLock) {
            val base = loadPageBookmarks()
            val exists = base.any { it.gid == bookmark.gid && it.pageIndex == bookmark.pageIndex }
            val next = if (exists) {
                added = false
                base.filterNot { it.gid == bookmark.gid && it.pageIndex == bookmark.pageIndex }
            } else {
                added = true
                (listOf(bookmark.copy(createdAtMs = System.currentTimeMillis())) + base).take(300)
            }
            cachedPageBookmarks = next
            next
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedPageBookmarks ?: updated }
            prefs.edit().putString(KEY_PAGE_BOOKMARKS, gson.toJson(latest)).apply()
        }
        return added to updated
    }

    fun removePageBookmark(gid: Long, pageIndex: Int): List<PageBookmark> {
        val updated = synchronized(historyLock) {
            loadPageBookmarks().filterNot { it.gid == gid && it.pageIndex == pageIndex }.also {
                cachedPageBookmarks = it
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedPageBookmarks ?: updated }
            prefs.edit().putString(KEY_PAGE_BOOKMARKS, gson.toJson(latest)).apply()
        }
        return updated
    }

    fun clearPageBookmarks() {
        synchronized(historyLock) { cachedPageBookmarks = emptyList() }
        ioScheduler.execute { prefs.edit().remove(KEY_PAGE_BOOKMARKS).apply() }
    }

    // ---- 0ms Cold-Start Browse Snapshot Cache ----

    fun saveBrowseSnapshotAsync(site: EhSite, tab: SearchTab, items: List<GallerySummary>) {
        if (items.isEmpty()) return
        val snapshot = BrowseSnapshotCache(
            siteName = site.name,
            tabName = tab.name,
            savedAtMs = System.currentTimeMillis(),
            items = items.take(30),
        )
        ioScheduler.execute {
            runCatching {
                val tmp = File(appContext.cacheDir, "browse_snapshot_v1.tmp")
                tmp.writeText(gson.toJson(snapshot))
                if (!tmp.renameTo(browseSnapshotFile)) {
                    tmp.copyTo(browseSnapshotFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    fun loadBrowseSnapshot(site: EhSite, tab: SearchTab): List<GallerySummary> {
        if (!browseSnapshotFile.exists() || browseSnapshotFile.length() <= 16L) return emptyList()
        return runCatching {
            val snap = gson.fromJson(browseSnapshotFile.readText(), BrowseSnapshotCache::class.java)
                ?: return@runCatching emptyList()
            val ageMs = System.currentTimeMillis() - snap.savedAtMs
            if (snap.siteName == site.name && snap.tabName == tab.name && ageMs in 0L..BROWSE_SNAPSHOT_TTL_MS) {
                snap.items
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
    }

    fun clearBrowseSnapshot() {
        ioScheduler.execute { runCatching { browseSnapshotFile.delete() } }
    }

    /**
     * Flushes any debounced reading/search history updates to disk.
     * Pass `sync = true` from `Activity.onStop()` so rapid background kills never lose the last page!
     */
    fun flushPendingWrites(sync: Boolean = false) {
        val (readSnap, searchSnap) = synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
            cachedReadHistory to cachedSearchHistory
        }
        if (readSnap == null && searchSnap == null) return
        val writeBlock = {
            val latestRead = synchronized(historyLock) { cachedReadHistory }
            val latestSearch = synchronized(historyLock) { cachedSearchHistory }
            val ed = prefs.edit()
            latestRead?.let { ed.putString(KEY_READ_HISTORY, gson.toJson(it)) }
            latestSearch?.let { ed.putString(KEY_SEARCH_HISTORY, it.joinToString("\n")) }
            if (sync) ed.commit() else ed.apply()
        }
        if (sync) {
            writeBlock()
        } else {
            ioScheduler.execute { writeBlock() }
        }
    }

    private fun scheduleReadHistoryFlush() {
        synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = ioScheduler.schedule({
                val snapshot = synchronized(historyLock) { cachedReadHistory ?: emptyList() }
                prefs.edit().putString(KEY_READ_HISTORY, gson.toJson(snapshot)).apply()
            }, 600L, TimeUnit.MILLISECONDS)
        }
    }

    private fun parseNetworkConfigSafe(obj: JsonObject, fallback: EhNetworkConfig): EhNetworkConfig {
        val site = obj.optString("site")?.let { runCatching { EhSite.valueOf(it) }.getOrNull() } ?: fallback.site
        val routing = obj.optString("routingMode")?.let { runCatching { EhRoutingMode.valueOf(it) }.getOrNull() } ?: fallback.routingMode
        val proxyObj = obj.optObject("proxy")
        val proxy = EhProxyConfig(
            type = proxyObj?.optString("type")?.let { runCatching { EhProxyType.valueOf(it) }.getOrNull() } ?: fallback.proxy.type,
            host = proxyObj?.optString("host")?.trim()?.takeIf { it.isNotBlank() } ?: fallback.proxy.host,
            port = (proxyObj?.optInt("port", fallback.proxy.port) ?: fallback.proxy.port).coerceIn(1, 65535),
        )
        val customHostIps = linkedMapOf<String, List<String>>()
        obj.optObject("customHostIps")?.entrySet()?.forEach { (host, v) ->
            val cleanHost = CustomHostsParser.sanitizeHost(host) ?: return@forEach
            if (v.isJsonArray) {
                val ips = v.asJsonArray.mapNotNull { el ->
                    if (el.isJsonPrimitive) el.asString.trim().takeIf { CustomHostsParser.looksLikeIp(it) } else null
                }.distinct()
                if (ips.isNotEmpty()) customHostIps[cleanHost] = ips
            }
        }
        val baseOverride = if (obj.has("baseUrlOverride")) {
            obj.optString("baseUrlOverride")?.trim()?.takeIf { it.isNotBlank() }
        } else {
            fallback.baseUrlOverride
        }
        return EhNetworkConfig(
            site = site,
            routingMode = routing,
            proxy = proxy,
            useBuiltinHosts = obj.optBoolean("useBuiltinHosts", fallback.useBuiltinHosts),
            sniBypassEnabled = obj.optBoolean("sniBypassEnabled", fallback.sniBypassEnabled),
            dohEnabled = obj.optBoolean("dohEnabled", fallback.dohEnabled),
            dohServerId = obj.optString("dohServerId")?.trim()?.takeIf { it.isNotBlank() } ?: fallback.dohServerId,
            customDohUrl = obj.optString("customDohUrl")?.trim() ?: fallback.customDohUrl,
            preferIpv6 = obj.optBoolean("preferIpv6", fallback.preferIpv6),
            customHostIps = if (obj.has("customHostIps")) customHostIps else fallback.customHostIps,
            baseUrlOverride = baseOverride,
        )
    }

    private fun parseUiPrefsSafe(obj: JsonObject, fallback: IgonsoUiPrefs): IgonsoUiPrefs {
        val blocked = obj.optStringList("blockedTags")?.map(::stripNewlines)?.filter { it.isNotEmpty() } ?: fallback.blockedTags
        val commentKw = obj.optStringList("commentFilterKeywords")?.map(::stripNewlines)?.let { EhCommentFilter.normalizeKeywords(it) }
            ?: fallback.commentFilterKeywords
        return IgonsoUiPrefs(
            gridColumns = obj.optInt("gridColumns", fallback.gridColumns).coerceIn(2, 3),
            onlyChinese = obj.optBoolean("onlyChinese", fallback.onlyChinese),
            hideAi = obj.optBoolean("hideAi", fallback.hideAi),
            blockedTags = blocked.distinct(),
            commentFilterKeywords = commentKw,
            readerModeName = sanitizeReaderMode(obj.optString("readerModeName") ?: fallback.readerModeName),
            keepScreenOn = obj.optBoolean("keepScreenOn", fallback.keepScreenOn),
            volumeKeyPaging = obj.optBoolean("volumeKeyPaging", fallback.volumeKeyPaging),
            showCornerHud = obj.optBoolean("showCornerHud", fallback.showCornerHud),
            appLockEnabled = obj.optBoolean("appLockEnabled", fallback.appLockEnabled),
            tapToTurn = obj.optBoolean("tapToTurn", fallback.tapToTurn),
            orientationLock = sanitizeOrientationLock(obj.optString("orientationLock") ?: fallback.orientationLock),
            oledDimAlpha = obj.optFloat("oledDimAlpha", fallback.oledDimAlpha).takeIf { it.isFinite() }?.coerceIn(0f, 0.75f) ?: 0f,
            doublePageCoverOffset = obj.optBoolean("doublePageCoverOffset", fallback.doublePageCoverOffset),
            autoCropMargins = obj.optBoolean("autoCropMargins", fallback.autoCropMargins),
            readerBrightness = sanitizeReaderBrightness(obj.optFloat("readerBrightness", fallback.readerBrightness)),
            readerBgMode = sanitizeReaderBgMode(obj.optString("readerBgMode") ?: fallback.readerBgMode),
            autoScrollSpeed = obj.optInt("autoScrollSpeed", fallback.autoScrollSpeed).coerceIn(1, 10),
        )
    }

    private fun parsePageBookmarkSafe(obj: JsonObject): PageBookmark? {
        val gid = obj.optLong("gid", 0L)
        val token = obj.optString("token").orEmpty()
        val pageIndex = obj.optInt("pageIndex", 0)
        if (gid <= 0L || token.isBlank() || pageIndex <= 0) return null
        return PageBookmark(
            gid = gid,
            token = token,
            title = obj.optString("title").orEmpty().ifBlank { "#$gid" },
            coverUrl = obj.optString("coverUrl").orEmpty(),
            pageIndex = pageIndex,
            totalPages = obj.optInt("totalPages", pageIndex).coerceAtLeast(pageIndex),
            note = obj.optString("note").orEmpty().take(120),
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
        )
    }

    private fun parseReadHistorySafe(obj: JsonObject): ReadHistoryEntry? {
        val gid = obj.optLong("gid", 0L)
        val token = obj.optString("token").orEmpty()
        if (gid <= 0L || token.isBlank()) return null
        return ReadHistoryEntry(
            gid = gid,
            token = token,
            title = obj.optString("title").orEmpty().ifBlank { "#$gid" },
            coverUrl = obj.optString("coverUrl").orEmpty(),
            categoryName = obj.optString("categoryName")?.takeIf { runCatching { EhCategory.valueOf(it) }.isSuccess }
                ?: EhCategory.MISC.name,
            pages = obj.optInt("pages", 0).coerceAtLeast(0),
            rating = obj.optFloat("rating", 0f).takeIf { it.isFinite() }?.coerceIn(0f, 5f) ?: 0f,
            language = obj.optString("language").orEmpty(),
            lastPage = obj.optInt("lastPage", 1).coerceAtLeast(1),
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
        )
    }

    private fun stripNewlines(raw: String): String =
        raw.replace("\r", "").replace("\n", "").trim()

    private fun sanitizeReaderMode(raw: String?): String = when (raw) {
        "PAGER_LTR", "PAGER_RTL", "DOUBLE_LTR", "DOUBLE_RTL", "WEBTOON" -> raw
        else -> "WEBTOON"
    }

    private fun sanitizeOrientationLock(raw: String?): String = when (raw) {
        "AUTO", "PORTRAIT", "LANDSCAPE" -> raw
        else -> "AUTO"
    }

    private fun sanitizeReaderBgMode(raw: String?): String = when (raw) {
        "BLACK", "DARK_GRAY", "SEPIA_DARK" -> raw
        else -> "BLACK"
    }

    private fun sanitizeReaderBrightness(raw: Float): Float = when {
        !raw.isFinite() || raw < 0f -> -1f
        else -> raw.coerceIn(0.02f, 1.0f)
    }

    private fun JsonObject.optObject(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.optString(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.optInt(key: String, default: Int): Int =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: default }.getOrDefault(default)

    private fun JsonObject.optLong(key: String, default: Long): Long =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong ?: default }.getOrDefault(default)

    private fun JsonObject.optFloat(key: String, default: Float): Float =
        runCatching {
            val v = get(key)?.takeIf { it.isJsonPrimitive }?.asFloat ?: default
            if (v.isFinite()) v else default
        }.getOrDefault(default)

    private fun JsonObject.optBoolean(key: String, default: Boolean): Boolean =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: default }.getOrDefault(default)

    private fun JsonObject.optStringList(key: String): List<String>? {
        val el: JsonElement = get(key) ?: return null
        if (!el.isJsonArray) return null
        return el.asJsonArray.mapNotNull { item ->
            if (item.isJsonPrimitive) item.asString.trim().takeIf { it.isNotEmpty() } else null
        }
    }

    private companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1
        const val KEY_SITE = "site"
        const val KEY_ROUTING = "routing"
        const val KEY_PROXY_TYPE = "proxy_type"
        const val KEY_PROXY_HOST = "proxy_host"
        const val KEY_PROXY_PORT = "proxy_port"
        const val KEY_USE_BUILTIN_HOSTS = "use_builtin_hosts"
        const val KEY_SNI_BYPASS = "sni_bypass"
        const val KEY_DOH_ENABLED = "doh_enabled"
        const val KEY_DOH_SERVER = "doh_server"
        const val KEY_CUSTOM_DOH = "custom_doh"
        const val KEY_PREFER_IPV6 = "prefer_ipv6"
        const val KEY_CUSTOM_HOSTS = "custom_hosts"
        const val KEY_BASE_OVERRIDE = "base_override"
        const val KEY_COOKIE_MEMBER = "cookie_member"
        const val KEY_COOKIE_PASS = "cookie_pass"
        const val KEY_COOKIE_IGNEOUS = "cookie_igneous"
        const val KEY_COOKIE_SK = "cookie_sk"
        const val KEY_COOKIE_UCONFIG = "cookie_uconfig"
        const val KEY_PALETTE = "palette"
        const val KEY_GRID_COLUMNS = "grid_columns"
        const val KEY_ONLY_CHINESE = "only_chinese"
        const val KEY_HIDE_AI = "hide_ai"
        const val KEY_BLOCKED_TAGS = "blocked_tags"
        const val KEY_COMMENT_FILTER = "comment_filter"
        const val KEY_READER_MODE = "reader_mode"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        const val KEY_VOLUME_PAGING = "volume_paging"
        const val KEY_CORNER_HUD = "corner_hud"
        const val KEY_APP_LOCK = "app_lock"
        const val KEY_TAP_TO_TURN = "tap_to_turn"
        const val KEY_ORIENTATION_LOCK = "orientation_lock"
        const val KEY_OLED_DIM_ALPHA = "oled_dim_alpha"
        const val KEY_DOUBLE_PAGE_COVER_OFFSET = "double_page_cover_offset"
        const val KEY_AUTO_CROP_MARGINS = "auto_crop_margins"
        const val KEY_READER_BRIGHTNESS = "reader_brightness"
        const val KEY_READER_BG_MODE = "reader_bg_mode"
        const val KEY_AUTO_SCROLL_SPEED = "auto_scroll_speed"
        const val KEY_TAG_DB_UPDATED_AT = "tag_db_updated_at"
        const val KEY_SEARCH_HISTORY = "search_history"
        const val KEY_READ_HISTORY = "read_history_json"
        const val KEY_PAGE_BOOKMARKS = "page_bookmarks_json"
        const val BROWSE_SNAPSHOT_TTL_MS = 24L * 60L * 60L * 1_000L
    }
}
