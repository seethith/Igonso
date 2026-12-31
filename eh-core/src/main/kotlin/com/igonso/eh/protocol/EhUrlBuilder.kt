package com.igonso.eh.protocol

import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.FavoritesSortOrder
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Deterministic URL builder for E-Hentai / ExHentai (supports reverse-proxy & mock base URLs). */
class EhUrlBuilder(
    private val configProvider: () -> EhNetworkConfig,
) {
    fun baseUrl(): String {
        val cfg = configProvider()
        return cfg.baseUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: cfg.site.baseUrl
    }

    fun listUrl(query: SearchQuery): String {
        if (query.tab == SearchTab.TOPLIST) {
            return toplistUrl(query.toplistPeriod, query.toplistPage)
        }
        val base = baseUrl()
        val path = when (query.tab) {
            SearchTab.FRONT -> ""
            SearchTab.POPULAR -> "popular"
            SearchTab.WATCHED -> "watched"
            SearchTab.TOPLIST -> ""
        }
        val urlBuilder = "$base/$path".toHttpUrl().newBuilder()
        // Lock extended list layout (dm_e) so parsing never breaks when user changes web settings.
        urlBuilder.addQueryParameter("inline_set", "dm_e")
        if (query.tab == SearchTab.POPULAR) {
            return urlBuilder.build().toString()
        }
        val combinedKeyword = buildString {
            val k = query.keyword.trim()
            if (k.isNotEmpty()) append(k)
            query.excludedTags.forEach { raw ->
                val tag = raw.trim()
                if (tag.isNotEmpty()) {
                    val token = formatExclusionToken(tag)
                    if (!k.contains(token, ignoreCase = true)) {
                        if (isNotEmpty()) append(' ')
                        append(token)
                    }
                }
            }
        }
        if (combinedKeyword.isNotBlank()) {
            urlBuilder.addQueryParameter("f_search", combinedKeyword)
        }
        if (query.includedCategories.isNotEmpty()) {
            urlBuilder.addQueryParameter(
                "f_cats",
                EhCategory.exclusionMask(query.includedCategories).toString(),
            )
        }
        if (query.minRating in 2..5) {
            urlBuilder.addQueryParameter("f_sr", "on")
            urlBuilder.addQueryParameter("f_srdd", query.minRating.toString())
        }
        if (query.minPages > 0 || query.maxPages > 0) {
            urlBuilder.addQueryParameter("f_sp", "on")
            if (query.minPages > 0) urlBuilder.addQueryParameter("f_spf", query.minPages.toString())
            if (query.maxPages > 0) urlBuilder.addQueryParameter("f_spt", query.maxPages.toString())
        }
        if (query.showExpunged) {
            urlBuilder.addQueryParameter("f_sh", "on")
        }
        if (!query.nextCursor.isNullOrBlank()) {
            urlBuilder.addQueryParameter("next", query.nextCursor)
        }
        val cleanJump = query.jump?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanJump != null) {
            urlBuilder.addQueryParameter("jump", cleanJump)
        }
        val safeRange = query.range?.takeIf { it in 0..100 }
        if (safeRange != null) {
            urlBuilder.addQueryParameter("range", safeRange.toString())
        }
        return urlBuilder.build().toString()
    }

    /** Official E-Hentai Toplists always reside on e-hentai.org (even in ExHentai mode). */
    fun toplistUrl(period: ToplistPeriod, page: Int = 0): String {
        val cfg = configProvider()
        val hostBase = cfg.baseUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: "https://e-hentai.org"
        val builder = "$hostBase/toplist.php".toHttpUrl().newBuilder()
            .addQueryParameter("tl", period.tlCode.toString())
        if (page > 0) builder.addQueryParameter("p", page.toString())
        return builder.build().toString()
    }

    /** Official E-Hentai Community Toplists overview page (`toplist.php`, all 6 non-gallery boards). */
    fun toplistOverviewUrl(): String {
        val cfg = configProvider()
        val hostBase = cfg.baseUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: "https://e-hentai.org"
        return "$hostBase/toplist.php"
    }

    fun torrentsUrl(gid: Long, token: String): String =
        "${baseUrl()}/gallerytorrents.php".toHttpUrl().newBuilder()
            .addQueryParameter("gid", gid.toString())
            .addQueryParameter("t", token)
            .build().toString()

    fun favoritePopupUrl(gid: Long, token: String): String =
        "${baseUrl()}/gallerypopups.php".toHttpUrl().newBuilder()
            .addQueryParameter("gid", gid.toString())
            .addQueryParameter("t", token)
            .addQueryParameter("act", "addfav")
            .build().toString()

    fun imageLookupUrl(): String {
        val cfg = configProvider()
        val override = cfg.baseUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        if (override != null) return "$override/image_lookup.php"
        return when (cfg.site) {
            com.igonso.eh.model.EhSite.EX_HENTAI -> "https://upld.exhentai.org/image_lookup.php"
            com.igonso.eh.model.EhSite.E_HENTAI -> "https://upld.e-hentai.org/image_lookup.php"
        }
    }

    fun galleryDetailUrl(gid: Long, token: String, previewPage: Int = 0): String {
        val base = baseUrl()
        val builder = "$base/g/$gid/$token/".toHttpUrl().newBuilder()
        if (previewPage > 0) {
            builder.addQueryParameter("p", previewPage.toString())
        }
        // NOTE: Do NOT append `nw=session` here! E-Hentai ignores `p=` pagination and resets to
        // page 0 whenever `nw=session` is in the URL. `EhCookieJar` already sends `Cookie: nw=1`.
        return builder.build().toString()
    }

    fun singlePageUrl(
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        nlChain: List<String> = emptyList(),
    ): String {
        val base = baseUrl()
        val builder = "$base/s/$ptoken/$gid-$pageIndex".toHttpUrl().newBuilder()
        // Append EVERY accumulated `nl` token (matching official E-Hentai `nl()` JS behavior)
        // so E-Hentai excludes ALL previously failed H@H nodes instead of ping-ponging between two dead nodes!
        for (nl in nlChain) {
            if (nl.isNotBlank()) {
                builder.addQueryParameter("nl", nl)
            }
        }
        return builder.build().toString()
    }

    fun apiUrl(): String = "${baseUrl()}/api.php"

    fun homeUrl(): String = "${baseUrl()}/home.php"

    fun uconfigUrl(): String = "${baseUrl()}/uconfig.php"

    fun myTagsUrl(): String = "${baseUrl()}/mytags"

    fun favoritesUrl(
        favcat: Int? = null,
        keyword: String = "",
        nextCursor: String? = null,
        sortOrder: FavoritesSortOrder? = null,
    ): String {
        val builder = "${baseUrl()}/favorites.php".toHttpUrl().newBuilder()
        builder.addQueryParameter("inline_set", sortOrder?.inlineSet ?: "dm_e")
        if (favcat != null && favcat in 0..9) {
            builder.addQueryParameter("favcat", favcat.toString())
        }
        if (keyword.isNotBlank()) {
            builder.addQueryParameter("f_search", keyword.trim())
        }
        if (!nextCursor.isNullOrBlank()) {
            builder.addQueryParameter("next", nextCursor)
        }
        return builder.build().toString()
    }

    /** Formats E-Hentai exclusion tokens safely without producing nested broken quotes (`-"ns:"a b$""`). */
    private fun formatExclusionToken(raw: String): String {
        val tag = raw.trim().removePrefix("-").trim()
        if (tag.isEmpty()) return ""
        if (tag.startsWith("\"") || tag.contains(":\"")) return "-$tag"
        val colonIdx = tag.indexOf(':')
        if (colonIdx > 0 && ' ' in tag) {
            val ns = tag.substring(0, colonIdx).trim()
            val body = tag.substring(colonIdx + 1).trim().trim('"')
            return "-$ns:\"$body\""
        }
        return if (' ' in tag) "-\"$tag\"" else "-$tag"
    }
}
