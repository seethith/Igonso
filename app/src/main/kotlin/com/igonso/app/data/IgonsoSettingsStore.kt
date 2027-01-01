package com.igonso.app.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import com.igonso.app.data.store.AtomicJsonFileStore
import com.igonso.app.data.store.BrowseSnapshotDto
import com.igonso.app.data.store.EncryptedCookieStore
import com.igonso.app.data.store.GalleryReadProgressDto
import com.igonso.app.data.store.GalleryReaderModeDto
import com.igonso.app.data.store.GallerySummaryDto
import com.igonso.app.data.store.PageBookmarkDto
import com.igonso.app.data.store.QuickSearchBookmarkDto
import com.igonso.app.data.store.ReadHistoryEntryDto
import com.igonso.app.data.store.StoreEnvelope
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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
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

/** EhViewer-style Quick Search / Saved View bookmark (remembers filter combo + optional list cursor / date jump). */
data class QuickSearchBookmark(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val tabName: String = SearchTab.FRONT.name,
    val toplistPeriodName: String = "YESTERDAY",
    val keyword: String = "",
    val categoryNames: List<String> = emptyList(),
    val minRating: Int = 0,
    val minPages: Int = 0,
    val maxPages: Int = 0,
    val showExpunged: Boolean = false,
    val onlyChinese: Boolean = false,
    val hideAi: Boolean = false,
    val nextCursor: String? = null,
    val jump: String? = null,
    val range: Int? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    fun categories(): Set<EhCategory> =
        categoryNames.mapNotNull { runCatching { EhCategory.valueOf(it) }.getOrNull() }.toSet()

    fun summarySubtitle(): String = buildList {
        val tab = runCatching { SearchTab.valueOf(tabName) }.getOrDefault(SearchTab.FRONT)
        add(tab.label)
        if (keyword.isNotBlank()) add(keyword.take(24))
        val cats = categories()
        if (cats.isNotEmpty()) {
            add(cats.take(2).joinToString("/") { it.zhLabel } + if (cats.size > 2) "+${cats.size - 2}" else "")
        }
        if (onlyChinese) add("仅中文")
        if (hideAi) add("无AI")
        if (minRating in 2..5) add("≥${minRating}★")
        if (minPages > 0 || maxPages > 0) add("${if (minPages > 0) minPages else 0}-${if (maxPages > 0) maxPages else "∞"}P")
        if (!jump.isNullOrBlank()) add("跳转:$jump")
        if (range != null) add("位置:$range%")
        if (!nextCursor.isNullOrBlank()) add("含续刷位置")
    }.joinToString(" · ")
}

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
    val gridColumnsHome: Int = 0, // 0 = 自适应, 1..6 = 固定列数
    val gridColumnsFavorites: Int = 0,
    val gridColumnsSearch: Int = 0,
    val gridColumnsHistory: Int = 0,
    val gridColumnsDetailPreview: Int = 0,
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
    val readerBgMode: String = "BLACK", // BLACK | DARK_GRAY | WHITE | SEPIA_DARK
    val autoScrollSpeed: Int = 4, // 1..10
    val showReaderTelemetry: Boolean = false, // Geek H@H node/latency subtitle in Reader HUD
    // Hitonsee 1:1 Reader Settings parity:
    val readerCustomBrightnessEnabled: Boolean = false,
    val readerBrightnessLevel: Int = 50, // -75..100 (negative = night dim overlay, 0 = min, 1..100 = brightness %)
    val readerShowPageGap: Boolean = false,
    val readerWidthPercent: Int = 100, // 70..100 (Webtoon width %)
    val readerPrefetchCount: Int = 3, // 0..6
    val readerSplitWidePages: Boolean = false, // Auto-split wide 2-page scans into 2 half-pages
    val volumeKeyInvert: Boolean = false, // Invert volume up/down page turn direction
    val hideBottomNavBar: Boolean = false, // Hide bottom nav bar & use horizontal swipe between main tabs
    val tabletSplitLayout: Boolean = true, // 2-pane adaptive Detail layout on wide/tablet screens (>=600dp)
    val customDownloadTreeUri: String = "", // Persisted SAF tree URI for offline archive sync/restore
    val webDavAutoSyncOnStart: Boolean = false,
    val autoCheckUpdateEnabled: Boolean = true,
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
    private val storeDir = File(appContext.filesDir, "store").apply { mkdirs() }

    // Crash-safe independent kotlinx.serialization atomic JSON stores (immune to Gson Unsafe NPE on upgrades!)
    private val readHistoryStore = AtomicJsonFileStore(
        File(storeDir, "read_history.json"),
        StoreEnvelope.serializer(ListSerializer(ReadHistoryEntryDto.serializer())),
    )
    private val readProgressStore = AtomicJsonFileStore(
        File(storeDir, "read_progress.json"),
        StoreEnvelope.serializer(MapSerializer(Long.serializer(), GalleryReadProgressDto.serializer())),
    )
    private val pageBookmarksStore = AtomicJsonFileStore(
        File(storeDir, "page_bookmarks.json"),
        StoreEnvelope.serializer(ListSerializer(PageBookmarkDto.serializer())),
    )
    private val quickSearchBookmarksStore = AtomicJsonFileStore(
        File(storeDir, "quick_search_bookmarks.json"),
        StoreEnvelope.serializer(ListSerializer(QuickSearchBookmarkDto.serializer())),
    )
    private val blockedTagsStore = AtomicJsonFileStore(
        File(storeDir, "blocked_tags.json"),
        StoreEnvelope.serializer(ListSerializer(String.serializer())),
    )
    private val galleryReaderModesStore = AtomicJsonFileStore(
        File(storeDir, "gallery_reader_modes.json"),
        StoreEnvelope.serializer(MapSerializer(Long.serializer(), GalleryReaderModeDto.serializer())),
    )
    private val browseSnapshotStore = AtomicJsonFileStore(
        File(appContext.cacheDir, "browse_snapshot_v2.json"),
        BrowseSnapshotDto.serializer(),
    )
    private val legacyBrowseSnapshotFile = File(appContext.cacheDir, "browse_snapshot_v1.json")
    private val encryptedCookieStore = EncryptedCookieStore(File(storeDir, "auth_cookie.enc.json"))
    private val encryptedWebDavStore = EncryptedWebDavConfigStore(File(storeDir, "webdav_config.enc.json"))

    // In-memory caches + serialized background disk persistence (zero Main-thread I/O on page swipe!)
    private val historyLock = Any()
    private var cachedReadHistory: List<ReadHistoryEntry>? = null
    private var cachedReadProgress: LinkedHashMap<Long, GalleryReadProgressDto>? = null
    private var cachedGalleryReaderModes: LinkedHashMap<Long, GalleryReaderModeDto>? = null
    private var cachedBlockedTags: List<String>? = null
    private var cachedSearchHistory: List<String>? = null
    private var cachedPageBookmarks: List<PageBookmark>? = null
    private var cachedQuickSearchBookmarks: List<QuickSearchBookmark>? = null
    private var dirtyReadHistory = false
    private var dirtyReadProgress = false
    private var dirtyPageBookmarks = false
    private var dirtyGalleryReaderModes = false
    private var dirtySearchHistory = false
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

    fun loadAuthCookie(): EhAuthCookie {
        encryptedCookieStore.load()?.let { encrypted ->
            // Clean up any leftover legacy plaintext keys if already migrated
            if (hasLegacyPlaintextCookie()) {
                clearLegacyPlaintextCookie()
            }
            return encrypted
        }
        if (!hasLegacyPlaintextCookie()) return EhAuthCookie()
        val legacy = EhAuthCookie(
            memberId = prefs.getString(KEY_COOKIE_MEMBER, "").orEmpty(),
            passHash = prefs.getString(KEY_COOKIE_PASS, "").orEmpty(),
            igneous = prefs.getString(KEY_COOKIE_IGNEOUS, "").orEmpty(),
            sk = prefs.getString(KEY_COOKIE_SK, "").orEmpty(),
            uconfig = prefs.getString(KEY_COOKIE_UCONFIG, "").orEmpty(),
        )
        // Lossless auto-upgrade: encrypt -> read back & verify -> ONLY then clear legacy plaintext keys
        if (encryptedCookieStore.save(legacy) && encryptedCookieStore.load() == legacy) {
            clearLegacyPlaintextCookie()
        }
        return legacy
    }

    fun saveAuthCookie(cookie: EhAuthCookie) {
        val saved = encryptedCookieStore.save(cookie)
        if (saved) {
            clearLegacyPlaintextCookie()
        } else {
            // Delete any older ciphertext first so stale encrypted cookies cannot resurrect on next launch!
            encryptedCookieStore.delete()
            // Emergency fallback if Keystore fails on an exotic ROM: keep login working instead of silent loss
            prefs.edit().applyAuthCookie(cookie).apply()
        }
    }

    /** Non-blocking cookie persistence for OkHttp Set-Cookie callbacks and UI-thread updates. */
    fun saveAuthCookieAsync(cookie: EhAuthCookie) {
        ioScheduler.execute { saveAuthCookie(cookie) }
    }

    private fun hasLegacyPlaintextCookie(): Boolean =
        prefs.contains(KEY_COOKIE_MEMBER) ||
            prefs.contains(KEY_COOKIE_PASS) ||
            prefs.contains(KEY_COOKIE_IGNEOUS) ||
            prefs.contains(KEY_COOKIE_SK) ||
            prefs.contains(KEY_COOKIE_UCONFIG)

    private fun clearLegacyPlaintextCookie() {
        prefs.edit()
            .remove(KEY_COOKIE_MEMBER)
            .remove(KEY_COOKIE_PASS)
            .remove(KEY_COOKIE_IGNEOUS)
            .remove(KEY_COOKIE_SK)
            .remove(KEY_COOKIE_UCONFIG)
            .commit()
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
        val blocked = loadBlockedTags()
        val commentKeywords = if (prefs.contains(KEY_COMMENT_FILTER)) {
            val raw = prefs.getString(KEY_COMMENT_FILTER, "").orEmpty()
            EhCommentFilter.normalizeKeywords(raw.split('\n'))
        } else {
            EhCommentFilter.DEFAULT_KEYWORDS
        }
        val legacyCols = prefs.getInt(KEY_GRID_COLUMNS, 2).coerceIn(2, 3)
        val migratedGalleryDefault = if (prefs.contains(KEY_GRID_COLUMNS) && legacyCols == 3) 3 else 0
        return IgonsoUiPrefs(
            gridColumns = legacyCols,
            gridColumnsHome = prefs.getInt(KEY_GRID_COLUMNS_HOME, migratedGalleryDefault).coerceIn(0, 6),
            gridColumnsFavorites = prefs.getInt(KEY_GRID_COLUMNS_FAVORITES, migratedGalleryDefault).coerceIn(0, 6),
            gridColumnsSearch = prefs.getInt(KEY_GRID_COLUMNS_SEARCH, migratedGalleryDefault).coerceIn(0, 6),
            gridColumnsHistory = prefs.getInt(KEY_GRID_COLUMNS_HISTORY, migratedGalleryDefault).coerceIn(0, 6),
            gridColumnsDetailPreview = prefs.getInt(KEY_GRID_COLUMNS_DETAIL_PREVIEW, 0).coerceIn(0, 6),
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
            showReaderTelemetry = prefs.getBoolean(KEY_SHOW_READER_TELEMETRY, false),
            readerCustomBrightnessEnabled = prefs.getBoolean(
                KEY_READER_CUSTOM_BRIGHTNESS_ENABLED,
                prefs.getFloat(KEY_READER_BRIGHTNESS, -1f) >= 0f || prefs.getFloat(KEY_OLED_DIM_ALPHA, 0f) > 0.01f,
            ),
            readerBrightnessLevel = if (prefs.contains(KEY_READER_BRIGHTNESS_LEVEL)) {
                prefs.getInt(KEY_READER_BRIGHTNESS_LEVEL, 50).coerceIn(-75, 100)
            } else {
                val legacyDim = prefs.getFloat(KEY_OLED_DIM_ALPHA, 0f)
                val legacyBri = prefs.getFloat(KEY_READER_BRIGHTNESS, -1f)
                when {
                    legacyDim > 0.01f -> -(legacyDim * 100f).toInt().coerceIn(1, 75)
                    legacyBri >= 0f -> (legacyBri * 100f).toInt().coerceIn(0, 100)
                    else -> 50
                }
            },
            readerShowPageGap = prefs.getBoolean(KEY_READER_SHOW_PAGE_GAP, false),
            readerWidthPercent = prefs.getInt(KEY_READER_WIDTH_PERCENT, 100).coerceIn(70, 100),
            readerPrefetchCount = prefs.getInt(KEY_READER_PREFETCH_COUNT, 3).coerceIn(0, 6),
            readerSplitWidePages = prefs.getBoolean(KEY_READER_SPLIT_WIDE_PAGES, false),
            volumeKeyInvert = prefs.getBoolean(KEY_VOLUME_KEY_INVERT, false),
            hideBottomNavBar = prefs.getBoolean(KEY_HIDE_BOTTOM_NAV_BAR, false),
            tabletSplitLayout = prefs.getBoolean(KEY_TABLET_SPLIT_LAYOUT, true),
            customDownloadTreeUri = prefs.getString(KEY_CUSTOM_DOWNLOAD_TREE_URI, "").orEmpty(),
            webDavAutoSyncOnStart = prefs.getBoolean(KEY_WEBDAV_AUTO_SYNC, false),
            autoCheckUpdateEnabled = prefs.getBoolean(KEY_AUTO_CHECK_UPDATE, true),
        )
    }

    fun saveUiPrefs(ui: IgonsoUiPrefs) {
        val cleanBlocked = ui.blockedTags.map(::stripNewlines).filter { it.isNotEmpty() }.distinct()
        synchronized(historyLock) { cachedBlockedTags = cleanBlocked }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedBlockedTags ?: cleanBlocked }
            blockedTagsStore.write(StoreEnvelope(1, System.currentTimeMillis(), latest))
        }
        prefs.edit().applyUiPrefs(ui).apply()
    }

    private fun loadBlockedTags(): List<String> = synchronized(historyLock) {
        cachedBlockedTags ?: run {
            val fromFile = blockedTagsStore.readOrNull()?.data
            val resolved = if (fromFile != null) {
                if (prefs.contains(KEY_BLOCKED_TAGS)) {
                    prefs.edit().remove(KEY_BLOCKED_TAGS).apply()
                }
                fromFile.map(::stripNewlines).filter { it.isNotEmpty() }.distinct()
            } else if (prefs.contains(KEY_BLOCKED_TAGS)) {
                val legacy = prefs.getString(KEY_BLOCKED_TAGS, "").orEmpty()
                    .split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                if (blockedTagsStore.write(StoreEnvelope(1, System.currentTimeMillis(), legacy))) {
                    prefs.edit().remove(KEY_BLOCKED_TAGS).apply()
                }
                legacy
            } else {
                emptyList()
            }
            cachedBlockedTags = resolved
            resolved
        }
    }

    private fun SharedPreferences.Editor.applyUiPrefs(ui: IgonsoUiPrefs): SharedPreferences.Editor =
        putInt(KEY_GRID_COLUMNS, ui.gridColumns.coerceIn(2, 3))
            .putInt(KEY_GRID_COLUMNS_HOME, ui.gridColumnsHome.coerceIn(0, 6))
            .putInt(KEY_GRID_COLUMNS_FAVORITES, ui.gridColumnsFavorites.coerceIn(0, 6))
            .putInt(KEY_GRID_COLUMNS_SEARCH, ui.gridColumnsSearch.coerceIn(0, 6))
            .putInt(KEY_GRID_COLUMNS_HISTORY, ui.gridColumnsHistory.coerceIn(0, 6))
            .putInt(KEY_GRID_COLUMNS_DETAIL_PREVIEW, ui.gridColumnsDetailPreview.coerceIn(0, 6))
            .putBoolean(KEY_ONLY_CHINESE, ui.onlyChinese)
            .putBoolean(KEY_HIDE_AI, ui.hideAi)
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
            .putBoolean(KEY_SHOW_READER_TELEMETRY, ui.showReaderTelemetry)
            .putBoolean(KEY_READER_CUSTOM_BRIGHTNESS_ENABLED, ui.readerCustomBrightnessEnabled)
            .putInt(KEY_READER_BRIGHTNESS_LEVEL, ui.readerBrightnessLevel.coerceIn(-75, 100))
            .putBoolean(KEY_READER_SHOW_PAGE_GAP, ui.readerShowPageGap)
            .putInt(KEY_READER_WIDTH_PERCENT, ui.readerWidthPercent.coerceIn(70, 100))
            .putInt(KEY_READER_PREFETCH_COUNT, ui.readerPrefetchCount.coerceIn(0, 6))
            .putBoolean(KEY_READER_SPLIT_WIDE_PAGES, ui.readerSplitWidePages)
            .putBoolean(KEY_VOLUME_KEY_INVERT, ui.volumeKeyInvert)
            .putBoolean(KEY_HIDE_BOTTOM_NAV_BAR, ui.hideBottomNavBar)
            .putBoolean(KEY_TABLET_SPLIT_LAYOUT, ui.tabletSplitLayout)
            .putString(KEY_CUSTOM_DOWNLOAD_TREE_URI, ui.customDownloadTreeUri)
            .putBoolean(KEY_WEBDAV_AUTO_SYNC, ui.webDavAutoSyncOnStart)
            .putBoolean(KEY_AUTO_CHECK_UPDATE, ui.autoCheckUpdateEnabled)

    fun loadTagDbUpdatedAtMs(): Long = prefs.getLong(KEY_TAG_DB_UPDATED_AT, 0L)

    fun saveTagDbUpdatedAtMs(ts: Long) {
        prefs.edit().putLong(KEY_TAG_DB_UPDATED_AT, ts).apply()
    }

    // ---- WebDAV Encrypted Config & Credential-Free Sync Snapshots ----

    fun loadWebDavConfig(): WebDavConfig = encryptedWebDavStore.load()

    fun saveWebDavConfig(config: WebDavConfig): Boolean = encryptedWebDavStore.save(config)

    fun buildWebDavSyncSnapshot(): WebDavSyncSnapshot {
        val ui = loadUiPrefs()
        return WebDavSyncSnapshot(
            schemaVersion = 1,
            updatedAtMs = System.currentTimeMillis(),
            readProgress = loadAllReadProgressMap().toMap(),
            readHistory = loadReadHistory().map(ReadHistoryEntryDto::fromDomain),
            quickSearchBookmarks = loadQuickSearchBookmarks().map(QuickSearchBookmarkDto::fromDomain),
            pageBookmarks = loadPageBookmarks().map(PageBookmarkDto::fromDomain),
            blockedTags = ui.blockedTags,
            commentFilterKeywords = ui.commentFilterKeywords,
        )
    }

    fun applyMergedWebDavSnapshot(merged: WebDavSyncSnapshot) {
        val nextHistory = merged.readHistory.mapNotNull { it.toDomain() }.distinctBy { it.gid }.take(MAX_READ_HISTORY)
        val nextProgress = LinkedHashMap(trimProgressMap(merged.readProgress))
        val nextQuick = merged.quickSearchBookmarks.mapNotNull { it.toDomain() }.distinctBy { it.id }.take(MAX_QUICK_SEARCH_BOOKMARKS)
        val nextPages = merged.pageBookmarks.mapNotNull { it.toDomain() }.distinctBy { it.gid to it.pageIndex }.take(MAX_PAGE_BOOKMARKS)
        val nextBlocked = merged.blockedTags.map(::stripNewlines).filter { it.isNotEmpty() }.distinct()
        val nextComments = EhCommentFilter.normalizeKeywords(merged.commentFilterKeywords.map(::stripNewlines))

        synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
            cachedReadHistory = nextHistory
            cachedReadProgress = nextProgress
            cachedQuickSearchBookmarks = nextQuick
            cachedPageBookmarks = nextPages
            cachedBlockedTags = nextBlocked
            dirtyReadHistory = false
            dirtyReadProgress = false
            dirtyPageBookmarks = false
        }

        val progressSnapshotForDisk = LinkedHashMap(nextProgress)
        ioScheduler.submit {
            val now = System.currentTimeMillis()
            readHistoryStore.write(StoreEnvelope(1, now, nextHistory.map(ReadHistoryEntryDto::fromDomain)))
            readProgressStore.write(StoreEnvelope(1, now, progressSnapshotForDisk))
            quickSearchBookmarksStore.write(StoreEnvelope(1, now, nextQuick.map(QuickSearchBookmarkDto::fromDomain)))
            pageBookmarksStore.write(StoreEnvelope(1, now, nextPages.map(PageBookmarkDto::fromDomain)))
            blockedTagsStore.write(StoreEnvelope(1, now, nextBlocked))
            prefs.edit().putString(KEY_COMMENT_FILTER, nextComments.joinToString("\n")).commit()
        }.get()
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
        root.add("readProgress", gson.toJsonTree(loadAllReadProgressMap().mapKeys { it.key.toString() }))
        root.add("galleryReaderModes", gson.toJsonTree(loadAllGalleryReaderModesMap().mapKeys { it.key.toString() }))
        root.add("pageBookmarks", gson.toJsonTree(loadPageBookmarks()))
        root.add("quickSearchBookmarks", gson.toJsonTree(loadQuickSearchBookmarks()))
        if (includeAuthCookies) {
            root.add("authCookie", gson.toJsonTree(loadAuthCookie()))
        }
        return gson.toJson(root)
    }

    /**
     * Validates and atomically restores a backup JSON file created by [exportBackupJson].
     * Compatible with both v1 and v2 backup schemas; runs disk writes serialized on [ioScheduler]
     * so queued background writes can never overwrite restored state.
     */
    fun importBackupJson(rawJson: String): String {
        val root = runCatching { gson.fromJson(rawJson, JsonObject::class.java) }.getOrNull()
            ?: throw IllegalArgumentException("备份文件 JSON 格式无效")
        val schema = root.optInt("schemaVersion", -1)
        if (schema !in 1..SUPPORTED_SCHEMA_VERSION) {
            throw IllegalArgumentException("不受支持的备份文件版本（schemaVersion=$schema）")
        }
        val knownKeys = listOf(
            "paletteId", "networkConfig", "uiPrefs", "searchHistory",
            "readHistory", "readProgress", "galleryReaderModes", "pageBookmarks", "authCookie",
        )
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

        var newBlockedTags: List<String>? = null
        root.optObject("uiPrefs")?.let { obj ->
            val ui = parseUiPrefsSafe(obj, currentUi)
            editor.applyUiPrefs(ui)
            newBlockedTags = ui.blockedTags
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
            }.distinctBy { it.gid }.take(MAX_READ_HISTORY)
            restoredHistory = parsed.size
            newReadHistory = parsed
        }

        var newReadProgress: LinkedHashMap<Long, GalleryReadProgressDto>? = null
        root.optObject("readProgress")?.let { obj ->
            val map = LinkedHashMap<Long, GalleryReadProgressDto>()
            obj.entrySet().forEach { (k, v) ->
                val gid = k.toLongOrNull() ?: return@forEach
                if (gid > 0L && v.isJsonObject) {
                    val pObj = v.asJsonObject
                    val lastPage = pObj.optInt("lastPage", 1).coerceAtLeast(1)
                    val totalPages = pObj.optInt("totalPages", 0).coerceAtLeast(0)
                    val ts = pObj.optLong("updatedAtMs", System.currentTimeMillis())
                    map[gid] = GalleryReadProgressDto(lastPage, totalPages, ts)
                }
            }
            newReadProgress = map
        }
        if (newReadProgress == null && newReadHistory != null) {
            val seeded = LinkedHashMap(loadAllReadProgressMap())
            newReadHistory.forEach { h ->
                seeded[h.gid] = GalleryReadProgressDto(h.lastPage, h.pages, h.updatedAtMs)
            }
            newReadProgress = seeded
        }

        var newGalleryModes: LinkedHashMap<Long, GalleryReaderModeDto>? = null
        root.optObject("galleryReaderModes")?.let { obj ->
            val map = LinkedHashMap<Long, GalleryReaderModeDto>()
            obj.entrySet().forEach { (k, v) ->
                val gid = k.toLongOrNull() ?: return@forEach
                if (gid > 0L && v.isJsonObject) {
                    val mObj = v.asJsonObject
                    val mode = sanitizeReaderMode(mObj.optString("modeName"))
                    val ts = mObj.optLong("updatedAtMs", System.currentTimeMillis())
                    map[gid] = GalleryReaderModeDto(mode, ts)
                }
            }
            newGalleryModes = map
        }

        var restoredBookmarks = 0
        var newBookmarks: List<PageBookmark>? = null
        root.get("pageBookmarks")?.takeIf { it.isJsonArray }?.let { el ->
            val parsed = el.asJsonArray.mapNotNull { item ->
                if (item.isJsonObject) parsePageBookmarkSafe(item.asJsonObject) else null
            }.distinctBy { it.gid to it.pageIndex }.take(MAX_PAGE_BOOKMARKS)
            restoredBookmarks = parsed.size
            newBookmarks = parsed
        }

        var newQuickSearchBookmarks: List<QuickSearchBookmark>? = null
        root.get("quickSearchBookmarks")?.takeIf { it.isJsonArray }?.let { el ->
            val parsed = el.asJsonArray.mapNotNull { item ->
                if (item.isJsonObject) parseQuickSearchBookmarkSafe(item.asJsonObject) else null
            }.distinctBy { it.id }.take(MAX_QUICK_SEARCH_BOOKMARKS)
            newQuickSearchBookmarks = parsed
        }

        var restoredCookie: EhAuthCookie? = null
        root.optObject("authCookie")?.let { obj ->
            val cookie = EhAuthCookie(
                memberId = obj.optString("memberId").orEmpty(),
                passHash = obj.optString("passHash").orEmpty(),
                igneous = obj.optString("igneous").orEmpty(),
                sk = obj.optString("sk").orEmpty(),
                uconfig = obj.optString("uconfig").orEmpty(),
            )
            if (cookie.isLoggedIn) {
                restoredCookie = cookie
            }
        }

        // Update RAM caches first, then drain & run all file/pref commits synchronously on ioScheduler to prevent races!
        synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
            newSearchHistory?.let { cachedSearchHistory = it }
            newBlockedTags?.let { cachedBlockedTags = it }
            newReadHistory?.let { cachedReadHistory = it }
            newReadProgress?.let { cachedReadProgress = trimProgressMap(it) }
            newGalleryModes?.let { cachedGalleryReaderModes = trimReaderModesMap(it) }
            newBookmarks?.let { cachedPageBookmarks = it }
            newQuickSearchBookmarks?.let { cachedQuickSearchBookmarks = it }
        }

        ioScheduler.submit {
            val now = System.currentTimeMillis()
            newBlockedTags?.let { blockedTagsStore.write(StoreEnvelope(1, now, it)) }
            newReadHistory?.let { list ->
                readHistoryStore.write(StoreEnvelope(1, now, list.map(ReadHistoryEntryDto::fromDomain)))
            }
            newReadProgress?.let { map ->
                readProgressStore.write(StoreEnvelope(1, now, trimProgressMap(map)))
            }
            newGalleryModes?.let { map ->
                galleryReaderModesStore.write(StoreEnvelope(1, now, trimReaderModesMap(map)))
            }
            newQuickSearchBookmarks?.let { list ->
                quickSearchBookmarksStore.write(StoreEnvelope(1, now, list.map(QuickSearchBookmarkDto::fromDomain)))
            }
            newBookmarks?.let { list ->
                pageBookmarksStore.write(StoreEnvelope(1, now, list.map(PageBookmarkDto::fromDomain)))
            }
            restoredCookie?.let { saveAuthCookie(it) }
            editor.commit()
        }.get()

        val bmText = if (restoredBookmarks > 0) "、$restoredBookmarks 条书签" else ""
        return "已恢复设置、筛选词、$restoredHistory 条历史$bmText${if (restoredCookie != null) "（含登录态）" else ""}"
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
                dirtySearchHistory = true
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) {
                dirtySearchHistory = false
                cachedSearchHistory ?: next
            }
            prefs.edit().putString(KEY_SEARCH_HISTORY, latest.joinToString("\n")).apply()
        }
        return next
    }

    fun clearSearchHistory() {
        synchronized(historyLock) {
            cachedSearchHistory = emptyList()
            dirtySearchHistory = true
        }
        ioScheduler.execute {
            synchronized(historyLock) { dirtySearchHistory = false }
            prefs.edit().remove(KEY_SEARCH_HISTORY).apply()
        }
    }

    fun loadReadHistory(): List<ReadHistoryEntry> = synchronized(historyLock) {
        cachedReadHistory ?: run {
            val fromFile = readHistoryStore.readOrNull()?.data
            val list = if (fromFile != null) {
                if (prefs.contains(KEY_READ_HISTORY)) prefs.edit().remove(KEY_READ_HISTORY).apply()
                fromFile.mapNotNull { it.toDomain() }.distinctBy { it.gid }.take(MAX_READ_HISTORY)
            } else if (prefs.contains(KEY_READ_HISTORY)) {
                val raw = prefs.getString(KEY_READ_HISTORY, "").orEmpty()
                val legacy = if (raw.isBlank()) {
                    emptyList()
                } else {
                    runCatching {
                        val arr = gson.fromJson(raw, com.google.gson.JsonArray::class.java)
                        arr?.mapNotNull { el ->
                            if (el.isJsonObject) parseReadHistorySafe(el.asJsonObject) else null
                        }.orEmpty()
                    }.getOrDefault(emptyList())
                }.distinctBy { it.gid }.take(MAX_READ_HISTORY)
                if (readHistoryStore.write(StoreEnvelope(1, System.currentTimeMillis(), legacy.map(ReadHistoryEntryDto::fromDomain)))) {
                    // Seed independent read_progress store from legacy history before dropping old key
                    val prog = loadAllReadProgressMap()
                    var seeded = false
                    legacy.forEach { h ->
                        if (!prog.containsKey(h.gid)) {
                            prog[h.gid] = GalleryReadProgressDto(h.lastPage, h.pages, h.updatedAtMs)
                            seeded = true
                        }
                    }
                    if (seeded) {
                        readProgressStore.write(StoreEnvelope(1, System.currentTimeMillis(), trimProgressMap(prog)))
                    }
                    prefs.edit().remove(KEY_READ_HISTORY).apply()
                }
                legacy
            } else {
                emptyList()
            }
            cachedReadHistory = list
            list
        }
    }

    private fun loadAllReadProgressMap(): LinkedHashMap<Long, GalleryReadProgressDto> = synchronized(historyLock) {
        cachedReadProgress ?: run {
            val loaded = readProgressStore.readOrNull()?.data.orEmpty()
            LinkedHashMap(loaded).also { cachedReadProgress = it }
        }
    }

    /** Independent reading progress lookup: never lost even if history > 120 items or user clears history! */
    fun loadReadProgress(gid: Long): Int = synchronized(historyLock) {
        loadAllReadProgressMap()[gid]?.lastPage?.coerceAtLeast(1)
            ?: loadReadHistory().firstOrNull { it.gid == gid }?.lastPage?.coerceAtLeast(1)
            ?: 1
    }

    fun recordReadProgress(gid: Long, lastPage: Int, totalPages: Int = 0) {
        if (gid <= 0L) return
        val safePage = lastPage.coerceAtLeast(1)
        synchronized(historyLock) {
            val map = loadAllReadProgressMap()
            val prev = map[gid]
            map[gid] = GalleryReadProgressDto(
                lastPage = safePage,
                totalPages = totalPages.coerceAtLeast(prev?.totalPages ?: 0),
                updatedAtMs = System.currentTimeMillis(),
            )
            if (map.size > MAX_READ_PROGRESS) {
                cachedReadProgress = trimProgressMap(map)
            }
            dirtyReadProgress = true
        }
        scheduleReadHistoryFlush()
    }

    // ---- Per-Gallery Remembered Reader Mode ----

    private fun loadAllGalleryReaderModesMap(): LinkedHashMap<Long, GalleryReaderModeDto> = synchronized(historyLock) {
        cachedGalleryReaderModes ?: run {
            val loaded = galleryReaderModesStore.readOrNull()?.data.orEmpty()
            LinkedHashMap(loaded).also { cachedGalleryReaderModes = it }
        }
    }

    fun loadGalleryReaderMode(gid: Long): String? = synchronized(historyLock) {
        loadAllGalleryReaderModesMap()[gid]?.modeName?.let(::sanitizeReaderMode)
    }

    fun saveGalleryReaderMode(gid: Long, modeName: String) {
        if (gid <= 0L) return
        val clean = sanitizeReaderMode(modeName)
        synchronized(historyLock) {
            val map = loadAllGalleryReaderModesMap()
            map[gid] = GalleryReaderModeDto(clean, System.currentTimeMillis())
            cachedGalleryReaderModes = trimReaderModesMap(map)
            dirtyGalleryReaderModes = true
        }
        ioScheduler.execute {
            val snapshot = synchronized(historyLock) {
                dirtyGalleryReaderModes = false
                cachedGalleryReaderModes?.let { LinkedHashMap(it) }
            } ?: return@execute
            galleryReaderModesStore.write(StoreEnvelope(1, System.currentTimeMillis(), snapshot))
        }
    }

    fun clearGalleryReaderMode(gid: Long) {
        synchronized(historyLock) {
            val map = loadAllGalleryReaderModesMap()
            if (map.remove(gid) == null) return
            dirtyGalleryReaderModes = true
        }
        ioScheduler.execute {
            val snapshot = synchronized(historyLock) {
                dirtyGalleryReaderModes = false
                cachedGalleryReaderModes?.let { LinkedHashMap(it) }
            } ?: return@execute
            galleryReaderModesStore.write(StoreEnvelope(1, System.currentTimeMillis(), snapshot))
        }
    }

    /** O(1) in-memory update + debounced background disk write so swiping pages NEVER blocks Main thread! */
    fun recordReadHistory(entry: ReadHistoryEntry): List<ReadHistoryEntry> {
        val now = System.currentTimeMillis()
        val updated = synchronized(historyLock) {
            val existing = loadReadHistory().filterNot { it.gid == entry.gid }
            val next = (listOf(entry.copy(updatedAtMs = now)) + existing).take(MAX_READ_HISTORY)
            cachedReadHistory = next
            val prog = loadAllReadProgressMap()
            prog[entry.gid] = GalleryReadProgressDto(
                lastPage = entry.lastPage.coerceAtLeast(1),
                totalPages = entry.pages.coerceAtLeast(prog[entry.gid]?.totalPages ?: 0),
                updatedAtMs = now,
            )
            if (prog.size > MAX_READ_PROGRESS) {
                cachedReadProgress = trimProgressMap(prog)
            }
            dirtyReadHistory = true
            dirtyReadProgress = true
            next
        }
        scheduleReadHistoryFlush()
        return updated
    }

    fun removeReadHistory(gid: Long): List<ReadHistoryEntry> {
        val updated = synchronized(historyLock) {
            loadReadHistory().filterNot { it.gid == gid }.also {
                cachedReadHistory = it
                dirtyReadHistory = true
            }
        }
        flushPendingWrites(sync = false)
        return updated
    }

    fun clearReadHistory() {
        synchronized(historyLock) {
            cachedReadHistory = emptyList()
            dirtyReadHistory = false
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
        }
        ioScheduler.execute {
            readHistoryStore.write(StoreEnvelope(1, System.currentTimeMillis(), emptyList()))
            prefs.edit().remove(KEY_READ_HISTORY).apply()
        }
    }

    // ---- Single-Page Bookmarks (Account-free favorite pages) ----

    fun loadPageBookmarks(): List<PageBookmark> = synchronized(historyLock) {
        cachedPageBookmarks ?: run {
            val fromFile = pageBookmarksStore.readOrNull()?.data
            val list = if (fromFile != null) {
                if (prefs.contains(KEY_PAGE_BOOKMARKS)) prefs.edit().remove(KEY_PAGE_BOOKMARKS).apply()
                fromFile.mapNotNull { it.toDomain() }.distinctBy { it.gid to it.pageIndex }.take(MAX_PAGE_BOOKMARKS)
            } else if (prefs.contains(KEY_PAGE_BOOKMARKS)) {
                val raw = prefs.getString(KEY_PAGE_BOOKMARKS, "").orEmpty()
                val legacy = if (raw.isBlank()) {
                    emptyList()
                } else {
                    runCatching {
                        val arr = gson.fromJson(raw, com.google.gson.JsonArray::class.java)
                        arr?.mapNotNull { el ->
                            if (el.isJsonObject) parsePageBookmarkSafe(el.asJsonObject) else null
                        }.orEmpty()
                    }.getOrDefault(emptyList())
                }.distinctBy { it.gid to it.pageIndex }.take(MAX_PAGE_BOOKMARKS)
                if (pageBookmarksStore.write(StoreEnvelope(1, System.currentTimeMillis(), legacy.map(PageBookmarkDto::fromDomain)))) {
                    prefs.edit().remove(KEY_PAGE_BOOKMARKS).apply()
                }
                legacy
            } else {
                emptyList()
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
                (listOf(bookmark.copy(createdAtMs = System.currentTimeMillis())) + base).take(MAX_PAGE_BOOKMARKS)
            }
            cachedPageBookmarks = next
            dirtyPageBookmarks = true
            next
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) {
                dirtyPageBookmarks = false
                cachedPageBookmarks ?: updated
            }
            pageBookmarksStore.write(StoreEnvelope(1, System.currentTimeMillis(), latest.map(PageBookmarkDto::fromDomain)))
        }
        return added to updated
    }

    fun removePageBookmark(gid: Long, pageIndex: Int): List<PageBookmark> {
        val updated = synchronized(historyLock) {
            loadPageBookmarks().filterNot { it.gid == gid && it.pageIndex == pageIndex }.also {
                cachedPageBookmarks = it
                dirtyPageBookmarks = true
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) {
                dirtyPageBookmarks = false
                cachedPageBookmarks ?: updated
            }
            pageBookmarksStore.write(StoreEnvelope(1, System.currentTimeMillis(), latest.map(PageBookmarkDto::fromDomain)))
        }
        return updated
    }

    fun clearPageBookmarks() {
        synchronized(historyLock) {
            cachedPageBookmarks = emptyList()
            dirtyPageBookmarks = false
        }
        ioScheduler.execute {
            pageBookmarksStore.write(StoreEnvelope(1, System.currentTimeMillis(), emptyList()))
            prefs.edit().remove(KEY_PAGE_BOOKMARKS).apply()
        }
    }

    // ---- Quick Search / Saved View Bookmarks (EhViewer-style Bookmark Bar) ----

    fun loadQuickSearchBookmarks(): List<QuickSearchBookmark> = synchronized(historyLock) {
        cachedQuickSearchBookmarks ?: run {
            val loaded = quickSearchBookmarksStore.readOrNull()?.data
                ?.mapNotNull { it.toDomain() }
                ?.distinctBy { it.id }
                ?.take(MAX_QUICK_SEARCH_BOOKMARKS)
                .orEmpty()
            cachedQuickSearchBookmarks = loaded
            loaded
        }
    }

    fun addQuickSearchBookmark(bookmark: QuickSearchBookmark): List<QuickSearchBookmark> {
        val clean = bookmark.copy(
            id = bookmark.id.ifBlank { java.util.UUID.randomUUID().toString() },
            name = bookmark.name.trim().take(64).ifBlank { "未命名书签" },
            createdAtMs = System.currentTimeMillis(),
        )
        val updated = synchronized(historyLock) {
            val base = loadQuickSearchBookmarks().filterNot { it.id == clean.id }
            (listOf(clean) + base).take(MAX_QUICK_SEARCH_BOOKMARKS).also {
                cachedQuickSearchBookmarks = it
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedQuickSearchBookmarks ?: updated }
            quickSearchBookmarksStore.write(
                StoreEnvelope(1, System.currentTimeMillis(), latest.map(QuickSearchBookmarkDto::fromDomain))
            )
        }
        return updated
    }

    fun renameQuickSearchBookmark(id: String, newName: String): List<QuickSearchBookmark> {
        val trimmed = newName.trim().take(64)
        if (trimmed.isEmpty()) return loadQuickSearchBookmarks()
        val updated = synchronized(historyLock) {
            loadQuickSearchBookmarks().map { if (it.id == id) it.copy(name = trimmed) else it }.also {
                cachedQuickSearchBookmarks = it
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedQuickSearchBookmarks ?: updated }
            quickSearchBookmarksStore.write(
                StoreEnvelope(1, System.currentTimeMillis(), latest.map(QuickSearchBookmarkDto::fromDomain))
            )
        }
        return updated
    }

    fun updateQuickSearchBookmark(bookmark: QuickSearchBookmark): List<QuickSearchBookmark> {
        val clean = bookmark.copy(
            name = bookmark.name.trim().take(64).ifBlank { "未命名书签" },
        )
        val updated = synchronized(historyLock) {
            val base = loadQuickSearchBookmarks()
            val exists = base.any { it.id == clean.id }
            val next = if (exists) {
                base.map { if (it.id == clean.id) clean else it }
            } else {
                (listOf(clean) + base).take(MAX_QUICK_SEARCH_BOOKMARKS)
            }
            next.also { cachedQuickSearchBookmarks = it }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedQuickSearchBookmarks ?: updated }
            quickSearchBookmarksStore.write(
                StoreEnvelope(1, System.currentTimeMillis(), latest.map(QuickSearchBookmarkDto::fromDomain))
            )
        }
        return updated
    }

    fun pinQuickSearchBookmarkToTop(id: String): List<QuickSearchBookmark> {
        val updated = synchronized(historyLock) {
            val base = loadQuickSearchBookmarks()
            val target = base.firstOrNull { it.id == id } ?: return@synchronized base
            (listOf(target) + base.filterNot { it.id == id }).also {
                cachedQuickSearchBookmarks = it
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedQuickSearchBookmarks ?: updated }
            quickSearchBookmarksStore.write(
                StoreEnvelope(1, System.currentTimeMillis(), latest.map(QuickSearchBookmarkDto::fromDomain))
            )
        }
        return updated
    }

    fun moveQuickSearchBookmark(id: String, delta: Int): List<QuickSearchBookmark> {
        val updated = synchronized(historyLock) {
            val base = loadQuickSearchBookmarks().toMutableList()
            val idx = base.indexOfFirst { it.id == id }
            if (idx < 0) return@synchronized base
            val targetIdx = (idx + delta).coerceIn(0, base.lastIndex)
            if (targetIdx == idx) return@synchronized base
            val item = base.removeAt(idx)
            base.add(targetIdx, item)
            base.toList().also { cachedQuickSearchBookmarks = it }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedQuickSearchBookmarks ?: updated }
            quickSearchBookmarksStore.write(
                StoreEnvelope(1, System.currentTimeMillis(), latest.map(QuickSearchBookmarkDto::fromDomain))
            )
        }
        return updated
    }

    fun removeQuickSearchBookmark(id: String): List<QuickSearchBookmark> {
        val updated = synchronized(historyLock) {
            loadQuickSearchBookmarks().filterNot { it.id == id }.also {
                cachedQuickSearchBookmarks = it
            }
        }
        ioScheduler.execute {
            val latest = synchronized(historyLock) { cachedQuickSearchBookmarks ?: updated }
            quickSearchBookmarksStore.write(
                StoreEnvelope(1, System.currentTimeMillis(), latest.map(QuickSearchBookmarkDto::fromDomain))
            )
        }
        return updated
    }

    fun clearQuickSearchBookmarks() {
        synchronized(historyLock) {
            cachedQuickSearchBookmarks = emptyList()
        }
        ioScheduler.execute {
            quickSearchBookmarksStore.write(StoreEnvelope(1, System.currentTimeMillis(), emptyList()))
        }
    }

    // ---- 0ms Cold-Start Browse Snapshot Cache ----

    fun saveBrowseSnapshotAsync(site: EhSite, tab: SearchTab, items: List<GallerySummary>) {
        if (items.isEmpty()) return
        val snapshot = BrowseSnapshotDto(
            siteName = site.name,
            tabName = tab.name,
            savedAtMs = System.currentTimeMillis(),
            items = items.take(30).map(GallerySummaryDto::fromDomain),
        )
        ioScheduler.execute {
            browseSnapshotStore.write(snapshot)
        }
    }

    fun loadBrowseSnapshot(site: EhSite, tab: SearchTab): List<GallerySummary> {
        val snap = browseSnapshotStore.readOrNull() ?: return emptyList()
        val ageMs = System.currentTimeMillis() - snap.savedAtMs
        return if (snap.siteName == site.name && snap.tabName == tab.name && ageMs in 0L..BROWSE_SNAPSHOT_TTL_MS) {
            snap.items.mapNotNull { it.toDomain() }
        } else {
            emptyList()
        }
    }

    fun clearBrowseSnapshot() {
        ioScheduler.execute {
            browseSnapshotStore.delete()
            runCatching { legacyBrowseSnapshotFile.delete() }
        }
    }

    /**
     * Flushes any dirty debounced stores to disk on the serialized `ioScheduler` thread.
     * Pass `sync = true` from `Activity.onStop()` to wait briefly (bounded) for dirty writes without stalling clean stops!
     */
    fun flushPendingWrites(sync: Boolean = false) {
        val anyDirty = synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = null
            dirtyReadHistory || dirtyReadProgress || dirtyPageBookmarks || dirtyGalleryReaderModes || dirtySearchHistory
        }
        if (!anyDirty) return

        val writeBlock = Runnable {
            val now = System.currentTimeMillis()
            var readSnap: List<ReadHistoryEntry>? = null
            var progSnap: LinkedHashMap<Long, GalleryReadProgressDto>? = null
            var bmSnap: List<PageBookmark>? = null
            var modeSnap: LinkedHashMap<Long, GalleryReaderModeDto>? = null
            var searchSnap: List<String>? = null

            synchronized(historyLock) {
                if (dirtyReadHistory) {
                    readSnap = cachedReadHistory
                    dirtyReadHistory = false
                }
                if (dirtyReadProgress) {
                    progSnap = cachedReadProgress?.let { LinkedHashMap(it) }
                    dirtyReadProgress = false
                }
                if (dirtyPageBookmarks) {
                    bmSnap = cachedPageBookmarks
                    dirtyPageBookmarks = false
                }
                if (dirtyGalleryReaderModes) {
                    modeSnap = cachedGalleryReaderModes?.let { LinkedHashMap(it) }
                    dirtyGalleryReaderModes = false
                }
                if (dirtySearchHistory) {
                    searchSnap = cachedSearchHistory
                    dirtySearchHistory = false
                }
            }

            readSnap?.let {
                readHistoryStore.write(StoreEnvelope(1, now, it.map(ReadHistoryEntryDto::fromDomain)))
            }
            progSnap?.let {
                readProgressStore.write(StoreEnvelope(1, now, trimProgressMap(it)))
            }
            bmSnap?.let {
                pageBookmarksStore.write(StoreEnvelope(1, now, it.map(PageBookmarkDto::fromDomain)))
            }
            modeSnap?.let {
                galleryReaderModesStore.write(StoreEnvelope(1, now, trimReaderModesMap(it)))
            }
            searchSnap?.let {
                val ed = prefs.edit().putString(KEY_SEARCH_HISTORY, it.joinToString("\n"))
                if (sync) ed.commit() else ed.apply()
            }
        }
        if (sync) {
            runCatching { ioScheduler.submit(writeBlock).get(1_500L, TimeUnit.MILLISECONDS) }
        } else {
            ioScheduler.execute(writeBlock)
        }
    }

    private fun scheduleReadHistoryFlush() {
        synchronized(historyLock) {
            pendingReadHistoryFlush?.cancel(false)
            pendingReadHistoryFlush = ioScheduler.schedule({
                val now = System.currentTimeMillis()
                var readSnap: List<ReadHistoryEntry>? = null
                var progSnap: LinkedHashMap<Long, GalleryReadProgressDto>? = null
                synchronized(historyLock) {
                    if (dirtyReadHistory) {
                        readSnap = cachedReadHistory
                        dirtyReadHistory = false
                    }
                    if (dirtyReadProgress) {
                        progSnap = cachedReadProgress?.let { LinkedHashMap(it) }
                        dirtyReadProgress = false
                    }
                }
                readSnap?.let {
                    readHistoryStore.write(StoreEnvelope(1, now, it.map(ReadHistoryEntryDto::fromDomain)))
                }
                progSnap?.let {
                    readProgressStore.write(StoreEnvelope(1, now, trimProgressMap(it)))
                }
            }, 600L, TimeUnit.MILLISECONDS)
        }
    }

    private fun trimProgressMap(map: Map<Long, GalleryReadProgressDto>): LinkedHashMap<Long, GalleryReadProgressDto> {
        if (map.size <= MAX_READ_PROGRESS) return LinkedHashMap(map)
        val sorted = map.entries.sortedByDescending { it.value.updatedAtMs }.take(MAX_READ_PROGRESS)
        return LinkedHashMap<Long, GalleryReadProgressDto>(sorted.size).apply {
            sorted.forEach { put(it.key, it.value) }
        }
    }

    private fun trimReaderModesMap(map: Map<Long, GalleryReaderModeDto>): LinkedHashMap<Long, GalleryReaderModeDto> {
        if (map.size <= MAX_GALLERY_MODES) return LinkedHashMap(map)
        val sorted = map.entries.sortedByDescending { it.value.updatedAtMs }.take(MAX_GALLERY_MODES)
        return LinkedHashMap<Long, GalleryReaderModeDto>(sorted.size).apply {
            sorted.forEach { put(it.key, it.value) }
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
            gridColumnsHome = obj.optInt("gridColumnsHome", fallback.gridColumnsHome).coerceIn(0, 6),
            gridColumnsFavorites = obj.optInt("gridColumnsFavorites", fallback.gridColumnsFavorites).coerceIn(0, 6),
            gridColumnsSearch = obj.optInt("gridColumnsSearch", fallback.gridColumnsSearch).coerceIn(0, 6),
            gridColumnsHistory = obj.optInt("gridColumnsHistory", fallback.gridColumnsHistory).coerceIn(0, 6),
            gridColumnsDetailPreview = obj.optInt("gridColumnsDetailPreview", fallback.gridColumnsDetailPreview).coerceIn(0, 6),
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
            showReaderTelemetry = obj.optBoolean("showReaderTelemetry", fallback.showReaderTelemetry),
            readerCustomBrightnessEnabled = obj.optBoolean("readerCustomBrightnessEnabled", fallback.readerCustomBrightnessEnabled),
            readerBrightnessLevel = obj.optInt("readerBrightnessLevel", fallback.readerBrightnessLevel).coerceIn(-75, 100),
            readerShowPageGap = obj.optBoolean("readerShowPageGap", fallback.readerShowPageGap),
            readerWidthPercent = obj.optInt("readerWidthPercent", fallback.readerWidthPercent).coerceIn(70, 100),
            readerPrefetchCount = obj.optInt("readerPrefetchCount", fallback.readerPrefetchCount).coerceIn(0, 6),
            readerSplitWidePages = obj.optBoolean("readerSplitWidePages", fallback.readerSplitWidePages),
            volumeKeyInvert = obj.optBoolean("volumeKeyInvert", fallback.volumeKeyInvert),
            hideBottomNavBar = obj.optBoolean("hideBottomNavBar", fallback.hideBottomNavBar),
            tabletSplitLayout = obj.optBoolean("tabletSplitLayout", fallback.tabletSplitLayout),
            customDownloadTreeUri = fallback.customDownloadTreeUri, // Device-scoped SAF URI never blindly overwritten
            webDavAutoSyncOnStart = obj.optBoolean("webDavAutoSyncOnStart", fallback.webDavAutoSyncOnStart),
            autoCheckUpdateEnabled = obj.optBoolean("autoCheckUpdateEnabled", fallback.autoCheckUpdateEnabled),
        )
    }

    private fun parseQuickSearchBookmarkSafe(obj: JsonObject): QuickSearchBookmark? {
        val id = obj.optString("id").orEmpty().ifBlank { java.util.UUID.randomUUID().toString() }
        val name = obj.optString("name").orEmpty().trim()
        if (name.isEmpty()) return null
        val cats = obj.optStringList("categoryNames").orEmpty()
            .filter { runCatching { EhCategory.valueOf(it) }.isSuccess }.distinct()
        return QuickSearchBookmark(
            id = id,
            name = name.take(64),
            tabName = obj.optString("tabName").orEmpty().ifBlank { SearchTab.FRONT.name },
            toplistPeriodName = obj.optString("toplistPeriodName").orEmpty().ifBlank { "YESTERDAY" },
            keyword = obj.optString("keyword").orEmpty(),
            categoryNames = cats,
            minRating = obj.optInt("minRating", 0).coerceIn(0, 5),
            minPages = obj.optInt("minPages", 0).coerceAtLeast(0),
            maxPages = obj.optInt("maxPages", 0).coerceAtLeast(0),
            showExpunged = obj.optBoolean("showExpunged", false),
            onlyChinese = obj.optBoolean("onlyChinese", false),
            hideAi = obj.optBoolean("hideAi", false),
            nextCursor = obj.optString("nextCursor")?.takeIf { it.isNotBlank() },
            jump = obj.optString("jump")?.takeIf { it.isNotBlank() },
            range = if (obj.has("range")) obj.optInt("range", -1).takeIf { it in 0..100 } else null,
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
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
        "BLACK", "DARK_GRAY", "WHITE", "SEPIA_DARK" -> raw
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
        const val SUPPORTED_SCHEMA_VERSION = 2
        const val MAX_READ_HISTORY = 120
        const val MAX_READ_PROGRESS = 2_000
        const val MAX_GALLERY_MODES = 500
        const val MAX_PAGE_BOOKMARKS = 300
        const val MAX_QUICK_SEARCH_BOOKMARKS = 80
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
        const val KEY_GRID_COLUMNS_HOME = "grid_columns_home"
        const val KEY_GRID_COLUMNS_FAVORITES = "grid_columns_favorites"
        const val KEY_GRID_COLUMNS_SEARCH = "grid_columns_search"
        const val KEY_GRID_COLUMNS_HISTORY = "grid_columns_history"
        const val KEY_GRID_COLUMNS_DETAIL_PREVIEW = "grid_columns_detail_preview"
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
        const val KEY_SHOW_READER_TELEMETRY = "show_reader_telemetry"
        const val KEY_READER_CUSTOM_BRIGHTNESS_ENABLED = "reader_custom_brightness_enabled"
        const val KEY_READER_BRIGHTNESS_LEVEL = "reader_brightness_level"
        const val KEY_READER_SHOW_PAGE_GAP = "reader_show_page_gap"
        const val KEY_READER_WIDTH_PERCENT = "reader_width_percent"
        const val KEY_READER_PREFETCH_COUNT = "reader_prefetch_count"
        const val KEY_READER_SPLIT_WIDE_PAGES = "reader_split_wide_pages"
        const val KEY_VOLUME_KEY_INVERT = "volume_key_invert"
        const val KEY_HIDE_BOTTOM_NAV_BAR = "hide_bottom_nav_bar"
        const val KEY_TABLET_SPLIT_LAYOUT = "tablet_split_layout"
        const val KEY_CUSTOM_DOWNLOAD_TREE_URI = "custom_download_tree_uri"
        const val KEY_WEBDAV_AUTO_SYNC = "webdav_auto_sync"
        const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
        const val KEY_TAG_DB_UPDATED_AT = "tag_db_updated_at"
        const val KEY_SEARCH_HISTORY = "search_history"
        const val KEY_READ_HISTORY = "read_history_json"
        const val KEY_PAGE_BOOKMARKS = "page_bookmarks_json"
        const val BROWSE_SNAPSHOT_TTL_MS = 24L * 60L * 60L * 1_000L
    }
}
