package com.igonso.eh.model

import java.net.Proxy

enum class EhSite(val baseUrl: String, val host: String, val displayName: String) {
    E_HENTAI("https://e-hentai.org", "e-hentai.org", "E-Hentai (表站)"),
    EX_HENTAI("https://exhentai.org", "exhentai.org", "ExHentai (里站)"),
}

/** Official E-Hentai account `uconfig.php` setting for H@H image delivery (free, zero GP cost). */
enum class EhHathPolicy(val displayName: String, val description: String) {
    ANY_CLIENT(
        "全部 H@H 节点",
        "E 站默认策略，含非标准端口家宽节点（无代理易撞 3000x/19977 死端口）",
    ),
    DEFAULT_PORT_ONLY(
        "仅 443 默认端口 (推荐)",
        "由 E 站服务器端直接过滤野端口家宽死节点，只派 443/80 标准端口节点",
    ),
    DISABLED(
        "关闭 H@H 走官方源",
        "跳过志愿者节点，直接从 E 站官方服务器拉取标准画质图（不扣 GP）",
    ),
}

/**
 * Official E-Hentai `uconfig.php` Image Size (`xr`) resampling setting (free, zero GP cost,
 * reduces image payload by ~50% at 1280px for smooth zero-proxy reading while keeping full-res
 * origin available via explicit long-press "加载原图").
 */
enum class EhImageResampleSize(val shortLabel: String, val displayName: String, val uconfigValue: String) {
    AUTO("自动", "Auto (自动)", "a"),
    PX_780("780px", "780px (极速省流)", "780"),
    PX_980("980px", "980px (弱网轻快)", "980"),
    PX_1280("1280px 推荐", "1280px (免代理推荐)", "1280"),
    PX_1600("1600px", "1600px (高清)", "1600"),
    PX_2400("2400px", "2400px (超清)", "2400"),
}

data class EhAccountImageConfig(
    val hathPolicy: EhHathPolicy,
    val resampleSize: EhImageResampleSize,
)

enum class EhCategory(val bit: Int, val label: String, val zhLabel: String, val colorHex: Long) {
    MISC(1, "Misc", "杂项", 0xFF9E9E9E),
    DOUJINSHI(2, "Doujinshi", "同人志", 0xFFE53935),
    MANGA(4, "Manga", "漫画", 0xFFFB8C00),
    ARTIST_CG(8, "Artist CG", "画师CG", 0xFFFDD835),
    GAME_CG(16, "Game CG", "游戏CG", 0xFF43A047),
    IMAGE_SET(32, "Image Set", "图集", 0xFF1E88E5),
    COSPLAY(64, "Cosplay", "Cosplay", 0xFF8E24AA),
    ASIAN_PORN(128, "Asian Porn", "亚洲", 0xFFD81B60),
    NON_H(256, "Non-H", "全年龄", 0xFF00ACC1),
    WESTERN(512, "Western", "欧美", 0xFF7CB342),
    PRIVATE(1024, "Private", "私有", 0xFF546E7A);

    companion object {
        fun fromLabel(raw: String): EhCategory {
            val normalized = raw.trim().lowercase()
            return entries.firstOrNull {
                it.label.lowercase() == normalized || it.name.lowercase().replace("_", " ") == normalized
            } ?: MISC
        }

        /** E-Hentai `f_cats` is an exclusion bitmask (1023 hides everything; 0 shows all). */
        fun exclusionMask(included: Set<EhCategory>): Int {
            if (included.isEmpty()) return 0
            var mask = 0
            for (cat in entries) {
                if (cat == PRIVATE) continue
                if (cat !in included) mask = mask or cat.bit
            }
            return mask
        }
    }
}

data class EhAuthCookie(
    val memberId: String = "",
    val passHash: String = "",
    val igneous: String = "",
    val sk: String = "",
    val uconfig: String = "",
) {
    val isLoggedIn: Boolean
        get() = memberId.isNotBlank() &&
            memberId != "0" &&
            !memberId.equals("deleted", ignoreCase = true) &&
            passHash.isNotBlank() &&
            !passHash.equals("deleted", ignoreCase = true)

    val hasExAccess: Boolean
        get() = isLoggedIn &&
            igneous.isNotBlank() &&
            !igneous.equals("mystery", ignoreCase = true) &&
            !igneous.equals("expired", ignoreCase = true) &&
            !igneous.equals("deleted", ignoreCase = true)

    fun toCookieHeader(): String = buildList {
        if (memberId.isNotBlank()) add("ipb_member_id=$memberId")
        if (passHash.isNotBlank()) add("ipb_pass_hash=$passHash")
        if (igneous.isNotBlank()) add("igneous=$igneous")
        if (sk.isNotBlank()) add("sk=$sk")
        if (uconfig.isNotBlank()) add("uconfig=$uconfig")
        add("nw=1")
    }.joinToString("; ")

    companion object {
        fun parse(raw: String): EhAuthCookie {
            val map = mutableMapOf<String, String>()
            raw.split(';', '\n', '\r').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    val k = part.substring(0, idx).trim()
                    val v = sanitizeCookieValue(part.substring(idx + 1))
                    if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
                }
            }
            return EhAuthCookie(
                memberId = map["ipb_member_id"].orEmpty(),
                passHash = map["ipb_pass_hash"].orEmpty(),
                igneous = map["igneous"].orEmpty(),
                sk = map["sk"].orEmpty(),
                uconfig = map["uconfig"].orEmpty(),
            )
        }

        /** Keeps only printable ASCII 0x21..0x7E excluding ';' so OkHttp Cookie.Builder never throws IAE. */
        fun sanitizeCookieValue(raw: String): String =
            raw.trim().filter { ch -> ch.code in 0x21..0x7E && ch != ';' }
    }
}

enum class EhRoutingMode(val displayName: String, val description: String) {
    DIRECT_DOH(
        "增强直连 (DoH + 路由表)",
        "控制面与图片均走内置 DoH 与自定义 Hosts 直连，不依赖外部代理",
    ),
    SPLIT_CONTROL_PROXY_HATH_DIRECT(
        "智能分流 (主站代理 + H@H 直连)",
        "仅主站 HTML/API 走代理，大流量 H@H 图片直连并配合 Body-Stall 自动 nl 换线",
    ),
    FULL_PROXY(
        "全局代理",
        "控制面与 H@H 图片全部通过指定 HTTP/SOCKS5 或系统代理访问",
    ),
}

enum class EhProxyType {
    SYSTEM,
    HTTP,
    SOCKS5,
}

data class EhProxyConfig(
    val type: EhProxyType = EhProxyType.SYSTEM,
    val host: String = "127.0.0.1",
    val port: Int = 7890,
) {
    fun toJavaProxy(): Proxy? = when (type) {
        EhProxyType.SYSTEM -> null
        EhProxyType.HTTP -> if (host.isNotBlank() && port in 1..65535) {
            Proxy(Proxy.Type.HTTP, java.net.InetSocketAddress.createUnresolved(host.trim(), port))
        } else null
        EhProxyType.SOCKS5 -> if (host.isNotBlank() && port in 1..65535) {
            Proxy(Proxy.Type.SOCKS, java.net.InetSocketAddress.createUnresolved(host.trim(), port))
        } else null
    }
}

data class EhNetworkConfig(
    val site: EhSite = EhSite.E_HENTAI,
    val routingMode: EhRoutingMode = EhRoutingMode.DIRECT_DOH,
    val proxy: EhProxyConfig = EhProxyConfig(),
    val useBuiltinHosts: Boolean = true,
    val sniBypassEnabled: Boolean = true,
    val dohEnabled: Boolean = true,
    val dohServerId: String = "alidns",
    val customDohUrl: String = "",
    val preferIpv6: Boolean = false,
    /** Optional host -> list of IPv4/IPv6 strings for direct-IP routing / user hosts table. */
    val customHostIps: Map<String, List<String>> = emptyMap(),
    /** Optional reverse-proxy / mock base URL override (e.g. http://127.0.0.1:8080 for testing). */
    val baseUrlOverride: String? = null,
    val controlConnectTimeoutSec: Long = 6L,
    val controlReadTimeoutSec: Long = 10L,
    val hathConnectTimeoutSec: Long = 3L,
    val hathReadTimeoutSec: Long = 10L,
    val hathCallTimeoutSec: Long = 45L,
)

data class SpriteRegion(
    val sheetUrl: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

data class GalleryTag(
    val namespace: String,
    val name: String,
) {
    val raw: String get() = if (namespace.isBlank()) name else "$namespace:$name"
}

data class GallerySummary(
    val gid: Long,
    val token: String,
    val title: String,
    val titleJpn: String = "",
    val category: EhCategory = EhCategory.MISC,
    val coverUrl: String = "",
    val uploader: String = "",
    val posted: String = "",
    val rating: Float = 0f,
    val pages: Int = 0,
    val language: String = "",
    val tags: List<GalleryTag> = emptyList(),
    val favoriteSlot: Int? = null,
)

data class GalleryListPage(
    val items: List<GallerySummary>,
    val nextCursor: String? = null,
    val prevCursor: String? = null,
    val totalHint: String = "",
    val resolvedLookupUrl: String? = null,
)

data class PageTokenEntry(
    val pageIndex: Int, // 1-based page number
    val ptoken: String,
    val previewUrl: String = "",
    val sprite: SpriteRegion? = null,
)

data class GalleryComment(
    val id: Long,
    val author: String,
    val posted: String,
    val score: Int = 0,
    val isUploader: Boolean = false,
    val contentText: String,
    val canVote: Boolean = false,
    val myVote: Int = 0, // -1, 0, +1
)

data class GalleryVersionLink(
    val gid: Long,
    val token: String,
    val title: String,
    val posted: String = "",
    val isParent: Boolean = false,
)

data class GalleryTorrent(
    val name: String,
    val size: String,
    val seeds: Int,
    val peers: Int,
    val downloads: Int,
    val posted: String,
    val uploader: String,
    val downloadUrl: String,
    val hash: String = "",
) {
    val magnetUri: String
        get() = if (hash.isNotBlank()) "magnet:?xt=urn:btih:$hash" else downloadUrl
}

data class FavoriteFolder(
    val slot: Int, // 0..9
    val name: String,
    val count: Int = 0,
    val colorHex: Long = DEFAULT_COLORS.getOrElse(slot) { 0xFF8E8E98 },
) {
    companion object {
        val DEFAULT_COLORS = listOf(
            0xFF9E9E9E, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
            0xFF7CB342, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA, 0xFFD81B60,
        )
    }
}

enum class FavoritesSortOrder(val inlineSet: String, val label: String) {
    BY_FAVORITED("fs_f", "按收藏时间"),
    BY_PUBLISHED("fs_p", "按发布时间"),
}

data class FavoritesPage(
    val folders: List<FavoriteFolder>,
    val items: List<GallerySummary>,
    val nextCursor: String? = null,
    val prevCursor: String? = null,
)

data class GalleryDetail(
    val gid: Long,
    val token: String,
    val title: String,
    val titleJpn: String = "",
    val category: EhCategory = EhCategory.MISC,
    val coverUrl: String = "",
    val uploader: String = "",
    val posted: String = "",
    val language: String = "",
    val fileSize: String = "",
    val pages: Int = 0,
    val rating: Float = 0f,
    val ratingCount: Int = 0,
    val favoriteCount: Int = 0,
    val tagsByNamespace: Map<String, List<String>> = emptyMap(),
    val previewPageCount: Int = 1,
    val previewsPerPage: Int = 20,
    val currentPreviewPage: Int = 0, // 0-based
    val pageTokens: List<PageTokenEntry> = emptyList(),
    val apiKey: String = "",
    val apiUid: Long = 0L,
    val favoriteSlot: Int? = null,
    val favoriteName: String = "",
    val parentLink: GalleryVersionLink? = null,
    val newerVersions: List<GalleryVersionLink> = emptyList(),
    val torrentCount: Int = 0,
    val comments: List<GalleryComment> = emptyList(),
)

data class ResolvedPageSource(
    val gid: Long,
    val pageIndex: Int, // 1-based
    val ptoken: String,
    val imageUrl: String,
    val reloadNl: String? = null,
    val originUrl: String? = null,
    val showkey: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val resolvedViaShowpageApi: Boolean = false,
    /** Neighboring page ptokens extracted for free from HTML/showpage navigation links. */
    val nextPagePtoken: Pair<Int, String>? = null,
    val prevPagePtoken: Pair<Int, String>? = null,
)

data class ImageLimits(
    val current: Int,
    val maximum: Int,
    val resetCost: Int = 0,
) {
    val remaining: Int get() = (maximum - current).coerceAtLeast(0)
    val usageRatio: Float get() = if (maximum <= 0) 0f else (current.toFloat() / maximum).coerceIn(0f, 1f)
    val isLowQuota: Boolean get() = maximum > 0 && remaining <= (maximum * 0.15f).toInt().coerceAtLeast(50)
}

enum class ToplistPeriod(val tlCode: Int, val label: String) {
    YESTERDAY(15, "昨日"),
    PAST_MONTH(13, "近一月"),
    PAST_YEAR(12, "近一年"),
    ALL_TIME(11, "总榜"),
}

enum class SearchTab(val path: String, val label: String) {
    POPULAR("popular", "热门"),
    FRONT("", "最新"),
    TOPLIST("toplist.php", "排行"),
    WATCHED("watched", "关注"),
}

data class SearchQuery(
    val tab: SearchTab = SearchTab.POPULAR,
    val toplistPeriod: ToplistPeriod = ToplistPeriod.YESTERDAY,
    val toplistPage: Int = 0,
    val keyword: String = "",
    val includedCategories: Set<EhCategory> = emptySet(),
    val minRating: Int = 0, // 0 or 2..5
    val minPages: Int = 0,
    val maxPages: Int = 0,
    val showExpunged: Boolean = false,
    val excludedTags: List<String> = emptyList(),
    val nextCursor: String? = null,
    /** E-Hentai native date/relative jump (`1d`, `3d`, `1w`, `2w`, `1m`, `6m`, `1y`, or `YYYY-MM-DD`). */
    val jump: String? = null,
    /** E-Hentai native range percentage jump (`0..100`). */
    val range: Int? = null,
)

data class HathNodeStats(
    val nodeKey: String, // host:port
    val successCount: Int,
    val failureCount: Int,
    val stallCount: Int,
    val ewmaTtfbMs: Double,
    val ewmaBytesPerSec: Double,
    val cooledDownUntilMs: Long,
) {
    fun isCooledDown(nowMs: Long): Boolean = cooledDownUntilMs > nowMs
}

data class ControlPlaneProbeResult(
    val site: EhSite,
    val reachable: Boolean,
    val latencyMs: Long,
    val httpCode: Int?,
    val sadPanda: Boolean = false,
    val ipBanned: Boolean = false,
    val galleryCountParsed: Int = 0,
    val error: String = "",
)

/** Official E-Hentai non-gallery community leaderboards on `toplist.php`. */
enum class CommunityToplistCategory(val label: String, val headerKeyword: String) {
    UPLOADER("上传", "Uploader"),
    TAGGING("标签", "Tagging"),
    HATH("H@H", "Hentai@Home"),
    EHTRACKER("追踪", "EHTracker"),
    CLEANUP("整理", "Cleanup"),
    RATING("审核", "Rating"),
}

data class CommunityToplistEntry(
    val rank: Int,
    val name: String,
    val detail: String = "",
    val uploaderQuery: String? = null,
)

data class CommunityToplistOverview(
    val boards: Map<CommunityToplistCategory, Map<ToplistPeriod, List<CommunityToplistEntry>>> = emptyMap(),
) {
    fun entriesFor(category: CommunityToplistCategory, period: ToplistPeriod): List<CommunityToplistEntry> =
        boards[category]?.get(period).orEmpty()
}

/** Official E-Hentai `mytags` cloud subscription / hide rule. */
data class EhMyTagEntry(
    val tagId: Long,
    val tagName: String, // e.g. "parody:goddess of victory nikke"
    val watched: Boolean = false,
    val hidden: Boolean = false,
    val weight: Int = 10,
)

data class EhMyTagsPage(
    val apiUid: Long = 0L,
    val apiKey: String = "",
    val tags: List<EhMyTagEntry> = emptyList(),
)
