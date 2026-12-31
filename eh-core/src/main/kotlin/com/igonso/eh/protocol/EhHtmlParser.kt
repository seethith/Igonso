package com.igonso.eh.protocol

import com.igonso.eh.model.CommunityToplistCategory
import com.igonso.eh.model.CommunityToplistEntry
import com.igonso.eh.model.CommunityToplistOverview
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.FavoritesPage
import com.igonso.eh.model.GalleryComment
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GalleryListPage
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag
import com.igonso.eh.model.GalleryTorrent
import com.igonso.eh.model.GalleryVersionLink
import com.igonso.eh.model.ImageLimits
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.ResolvedPageSource
import com.igonso.eh.model.SpriteRegion
import com.igonso.eh.model.ToplistPeriod
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * High-resilience Jsoup parser for E-Hentai / ExHentai HTML pages & showpage fragments.
 * Handles Extended (`dm_e`), Compact (`dm_l`), Thumbnail (`dm_t`), normal sprite thumbnails,
 * large thumbnails, modern `next=` cursor pagination, `showkey` extraction, `nl` reload tokens,
 * and `home.php` image limits.
 */
object EhHtmlParser {

    private val GALLERY_HREF_REGEX = Regex("""/g/(\d+)/([0-9a-fA-F]+)/?""")
    private val SINGLE_PAGE_HREF_REGEX = Regex("""/s/([0-9a-fA-F]+)/(\d+)-(\d+)""")
    private val NEXT_CURSOR_REGEX = Regex("""[?&]next=([0-9-]+)""")
    private val PREV_CURSOR_REGEX = Regex("""[?&]prev=([0-9-]+)""")
    private val RATING_BG_REGEX = Regex("""background-position:\s*(-?\d+)px\s+(-?\d+)px""")
    private val PAGES_COUNT_REGEX = Regex("""(\d+)\s+pages""", RegexOption.IGNORE_CASE)
    private val SHOWKEY_REGEX = Regex("""var\s+showkey\s*=\s*["']([^"']+)["']""")
    private val APIKEY_REGEX = Regex("""var\s+apikey\s*=\s*["']([^"']+)["']""")
    private val APIUID_REGEX = Regex("""var\s+apiuid\s*=\s*(\d+)""")
    private val NL_REGEX = Regex("""nl\(['"]([^'"]+)['"]\)""")
    private val TORRENT_COUNT_REGEX = Regex("""Torrent Download\s*\(\s*(\d+)\s*\)""", RegexOption.IGNORE_CASE)
    private val COMMENT_ID_REGEX = Regex("""comment_(\d+)""")
    private val TORRENT_HASH_REGEX = Regex("""/([0-9a-fA-F]{40})\.torrent""")
    private val LOAD_IMAGE_REGEX = Regex("""load_image\(\s*(\d+)\s*,\s*['"]([0-9a-fA-F]+)['"]\s*\)""")
    private val SPRITE_WIDTH_REGEX = Regex("""(?:^|[;\s])width:\s*(\d+)px""", RegexOption.IGNORE_CASE)
    private val SPRITE_HEIGHT_REGEX = Regex("""(?:^|[;\s])height:\s*(\d+)px""", RegexOption.IGNORE_CASE)
    private val SPRITE_BG_REGEX = Regex(
        """background(?:-image)?:\s*[^;]*url\((['"]?)([^)'"]+)\1\)\s*(-?\d+)(?:px)?\s*(-?\d+)(?:px)?""",
        RegexOption.IGNORE_CASE,
    )
    private val FAV_BORDER_COLORS = mapOf(
        "#000" to 0, "#000000" to 0, "rgb(0,0,0)" to 0,
        "#f00" to 1, "#ff0000" to 1, "rgb(255,0,0)" to 1,
        "#fa0" to 2, "#ffaa00" to 2, "rgb(255,170,0)" to 2,
        "#dd0" to 3, "#dddd00" to 3, "rgb(221,221,0)" to 3,
        "#080" to 4, "#008800" to 4, "rgb(0,136,0)" to 4,
        "#9f4" to 5, "#99ff44" to 5, "rgb(153,255,68)" to 5,
        "#4bf" to 6, "#44bbff" to 6, "rgb(68,187,255)" to 6,
        "#00f" to 7, "#0000ff" to 7, "rgb(0,0,255)" to 7,
        "#508" to 8, "#550088" to 8, "rgb(85,0,136)" to 8,
        "#e8e" to 9, "#ee88ee" to 9, "rgb(238,136,238)" to 9,
    )
    private val COMMENT_BREAK_SENTINEL = "\uE000IGONSO_BR\uE000"
    private val IMG_DIM_REGEX = Regex("""(\d+)\s*x\s*(\d+)""")
    private val IMAGE_LIMITS_REGEX = Regex(
        """You are currently at\s*<strong>([\d,]+)</strong>\s*towards a limit of\s*<strong>([\d,]+)</strong>""",
        RegexOption.IGNORE_CASE,
    )
    private val RESET_COST_REGEX = Regex(
        """Reset Cost:\s*<strong>([\d,]+)</strong>""",
        RegexOption.IGNORE_CASE,
    )
    private val GALLERY_PREVIEW_TOTAL_REGEX = Regex("""Showing\s+\d+\s*-\s*\d+\s+of\s+([\d,]+)\s+images""", RegexOption.IGNORE_CASE)

    fun checkBlockingErrors(html: String, contentType: String?, isExHentai: Boolean = false) {
        if (contentType != null && contentType.startsWith("image/", ignoreCase = true)) {
            throw EhSadPandaException()
        }
        if (html.isBlank()) {
            if (isExHentai) throw EhSadPandaException()
            throw EhException("服务器返回空页面，请检查网络连接或重试")
        }
        // Avoid false-positives when normal gallery comments/titles mention ban/limit phrases!
        val looksLikeNormalPage = html.length >= 16_384 &&
            (html.contains("id=\"gn\"") || html.contains("class=\"itg") || html.contains("id=\"img\"") || html.contains("id=\"gdt\""))
        if (!looksLikeNormalPage) {
            if (html.contains("Your IP address has been temporarily banned", ignoreCase = true)) {
                throw EhIpBannedException(html.trim().take(240))
            }
            if (html.contains("You are opening pages too fast", ignoreCase = true)) {
                throw EhRateLimitException()
            }
            if (html.contains("You have exceeded your image viewing limits", ignoreCase = true)) {
                throw EhQuotaExceededException()
            }
            if (html.contains("Gallery not available", ignoreCase = true) ||
                html.contains("This gallery has been removed or is unavailable", ignoreCase = true)
            ) {
                throw EhException("该画廊已被移除或当前不可访问")
            }
            if (html.contains("This page requires you to log on", ignoreCase = true)) {
                throw EhException("该页面需要登录 E-Hentai 账号后才能访问")
            }
        }
    }

    fun parseGalleryList(html: String): GalleryListPage {
        val doc = Jsoup.parse(html)
        val items = mutableListOf<GallerySummary>()
        val seenGids = HashSet<Long>()

        // Extended / Compact table rows (table.itg tr) OR Thumbnail grid (div.gl1t)
        val candidates = doc.select("table.itg > tbody > tr, table.itg > tr, div.itg > div.gl1t")
        for (el in candidates) {
            val galleryLink: Element = el.selectFirst("a[href*=/g/]") ?: continue
            val href = galleryLink.attr("href")
            val match = GALLERY_HREF_REGEX.find(href) ?: continue
            val gid = match.groupValues[1].toLongOrNull() ?: continue
            if (!seenGids.add(gid)) continue
            val token = match.groupValues[2]

            val title = el.selectFirst(".glink")?.text()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: galleryLink.text().trim()
            if (title.isBlank()) continue

            val categoryText = el.selectFirst(".cn, .cs")?.text().orEmpty()
            val category = EhCategory.fromLabel(categoryText)

            val imgEl: Element? = el.selectFirst(".glthumb img, .gl1e img, .gl3t img, img")
            val coverUrl = imgEl?.let { img ->
                img.attr("data-src").takeIf { it.isNotBlank() } ?: img.attr("src")
            }.orEmpty()

            val uploader = el.selectFirst(".gl4c a, .gl3e a[href*=/uploader/], a[href*=/uploader/]")
                ?.text()?.trim().orEmpty()

            val postedEl = el.selectFirst("div[id^=posted_]")
            val posted = postedEl?.text()?.trim().orEmpty()
            val favoriteSlot = parseListFavoriteSlot(el, postedEl)

            val rating = parseRatingFromElement(el.selectFirst(".ir"))

            val pagesText = el.select(".gl4c div, .gl3e div, .gl5t div").map { it.text() }
                .firstOrNull { PAGES_COUNT_REGEX.containsMatchIn(it) }.orEmpty()
            val pages = PAGES_COUNT_REGEX.find(pagesText)?.groupValues?.get(1)?.toIntOrNull() ?: 0

            val tags = el.select(".gt, .gtl, .gtw").mapNotNull { tagEl ->
                val raw = tagEl.attr("title").ifBlank { tagEl.text() }.trim()
                parseTagString(raw)
            }
            val language = tags.firstOrNull {
                it.namespace == "language" &&
                    !it.name.equals("translated", ignoreCase = true) &&
                    !it.name.equals("rewrite", ignoreCase = true)
            }?.name.orEmpty()

            items += GallerySummary(
                gid = gid,
                token = token,
                title = title,
                category = category,
                coverUrl = coverUrl,
                uploader = uploader,
                posted = posted,
                rating = rating,
                pages = pages,
                language = language,
                tags = tags,
                favoriteSlot = favoriteSlot,
            )
        }

        val nextHref = doc.selectFirst("#unext[href], a#dnext[href]")?.attr("href").orEmpty()
        val prevHref = doc.selectFirst("#uprev[href], a#dprev[href]")?.attr("href").orEmpty()
        val nextCursor = NEXT_CURSOR_REGEX.find(nextHref)?.groupValues?.get(1)
        val prevCursor = PREV_CURSOR_REGEX.find(prevHref)?.groupValues?.get(1)
        val totalHint = doc.selectFirst(".searchtext p")?.text()?.trim().orEmpty()

        return GalleryListPage(
            items = items,
            nextCursor = nextCursor,
            prevCursor = prevCursor,
            totalHint = totalHint,
        )
    }

    /** Parses `favorites.php` including the user's 10 custom folders (`div.fp`) and gallery list. */
    fun parseFavoritesPage(html: String): FavoritesPage {
        val doc = Jsoup.parse(html)
        val folders = mutableListOf<FavoriteFolder>()
        val fpElements = doc.select("div.fp")
        var fallbackIdx = 0
        for (fp in fpElements) {
            if (fp.hasClass("fps") && fp.selectFirst("div.i") == null) continue
            val divs = fp.select("> div")
            if (divs.size >= 3) {
                val onclick = fp.attr("onclick")
                val parsedSlot = Regex("""favcat=(\d+)""").find(onclick)?.groupValues?.get(1)?.toIntOrNull()
                val slot = (parsedSlot ?: fallbackIdx).coerceIn(0, 9)
                val count = divs[0].text().trim().replace(",", "").toIntOrNull() ?: 0
                val name = divs[2].text().trim().ifBlank { "Favorites ${slot + 1}" }
                folders += FavoriteFolder(
                    slot = slot,
                    name = name,
                    count = count,
                    colorHex = FavoriteFolder.DEFAULT_COLORS.getOrElse(slot) { 0xFF8E8E98 },
                )
                fallbackIdx++
            }
        }
        val listPage = parseGalleryList(html)
        return FavoritesPage(
            folders = folders.ifEmpty {
                (0..9).map { FavoriteFolder(it, "Favorites $it", 0) }
            },
            items = listPage.items,
            nextCursor = listPage.nextCursor,
            prevCursor = listPage.prevCursor,
        )
    }

    fun parseGalleryTorrents(html: String): List<GalleryTorrent> {
        val doc = Jsoup.parse(html)
        val result = mutableListOf<GalleryTorrent>()
        for (table in doc.select("table")) {
            val link: Element = table.selectFirst("a[href*=.torrent]") ?: continue
            val name = link.text().trim()
            val href = link.attr("href").trim()
            val text = table.text()
            val posted = Regex("""Posted:\s*([\d-]+\s+[\d:]+)""").find(text)?.groupValues?.get(1).orEmpty()
            val size = Regex("""Size:\s*([\d.]+\s*[KMGTP]?i?B)""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1).orEmpty()
            val seeds = Regex("""Seeds:\s*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val peers = Regex("""Peers:\s*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val downloads = Regex("""Downloads:\s*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val uploaderCell = table.select("td").firstOrNull { it.text().contains("Uploader:", ignoreCase = true) }?.text()
            val uploader = uploaderCell
                ?.substringAfter("Uploader:", "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: Regex("""Uploader:\s*(.+?)(?=\s+(?:Posted|Size|Seeds|Peers|Downloads|File|Expunged):|$)""")
                    .find(text)?.groupValues?.get(1)?.trim().orEmpty()
            val hash = TORRENT_HASH_REGEX.find(href)?.groupValues?.get(1).orEmpty()
            result += GalleryTorrent(
                name = name.ifBlank { "torrent" },
                size = size,
                seeds = seeds,
                peers = peers,
                downloads = downloads,
                posted = posted,
                uploader = uploader,
                downloadUrl = href,
                hash = hash,
            )
        }
        return result
    }

    fun parseFavoriteNoteAndSlot(html: String): Pair<Int?, String> {
        val doc = Jsoup.parse(html)
        val checkedSlot = doc.selectFirst("input[name=favcat][checked]")?.attr("value")?.toIntOrNull()
        val note = doc.selectFirst("textarea[name=favnote]")?.text()?.trim().orEmpty()
        return checkedSlot to note
    }

    fun parseGalleryDetail(
        html: String,
        gid: Long,
        token: String,
        currentPreviewPage: Int = 0,
    ): GalleryDetail {
        val doc = Jsoup.parse(html)
        val title = doc.selectFirst("#gn")?.text()?.trim().orEmpty()
        val titleJpn = doc.selectFirst("#gj")?.text()?.trim().orEmpty()
        val category = EhCategory.fromLabel(doc.selectFirst("#gdc .cs, #gdc")?.text().orEmpty())

        val coverStyle = doc.selectFirst("#gd1 div")?.attr("style").orEmpty()
        val coverUrl = Regex("""url\((['"]?)([^)'"]+)\1\)""").find(coverStyle)?.groupValues?.get(2)
            ?: doc.selectFirst("#gd1 img")?.attr("src").orEmpty()

        val uploader = doc.selectFirst("#gdn a")?.text()?.trim().orEmpty()

        var posted = ""
        var language = ""
        var fileSize = ""
        var pages = 0
        var favoriteCount = 0
        var parentLink: GalleryVersionLink? = null
        for (row in doc.select("#gdd tr")) {
            val k = row.selectFirst(".gdt1")?.text()?.trim()?.lowercase().orEmpty()
            val vEl: Element? = row.selectFirst(".gdt2")
            val v = vEl?.text()?.trim().orEmpty()
            when {
                k.startsWith("posted") -> posted = v
                k.startsWith("parent") -> {
                    val href = vEl?.selectFirst("a[href*=/g/]")?.attr("href").orEmpty()
                    GALLERY_HREF_REGEX.find(href)?.let { m ->
                        val pGid = m.groupValues[1].toLongOrNull()
                        if (pGid != null) {
                            parentLink = GalleryVersionLink(
                                gid = pGid,
                                token = m.groupValues[2],
                                title = "父画廊 #$pGid",
                                isParent = true,
                            )
                        }
                    }
                }
                k.startsWith("language") -> language = v.split(Regex("[\\s\\u00A0]+")).firstOrNull().orEmpty().trim()
                k.startsWith("file size") -> fileSize = v
                k.startsWith("length") -> pages = PAGES_COUNT_REGEX.find(v)?.groupValues?.get(1)?.toIntOrNull() ?: pages
                k.startsWith("favorited") -> favoriteCount = when {
                    v.equals("Once", ignoreCase = true) -> 1
                    else -> Regex("""([\d,]+)""").find(v)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0
                }
            }
        }

        val newerVersions = doc.select("#gnd a[href*=/g/]").mapNotNull { a ->
            val m = GALLERY_HREF_REGEX.find(a.attr("href")) ?: return@mapNotNull null
            val vGid = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            GalleryVersionLink(
                gid = vGid,
                token = m.groupValues[2],
                title = a.text().trim().ifBlank { "新版 #$vGid" },
                isParent = false,
            )
        }

        val apiKey = APIKEY_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        val apiUid = APIUID_REGEX.find(html)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val torrentCount = TORRENT_COUNT_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0

        // Current favorite state from #fav + #favoritelink
        val favLinkText = doc.selectFirst("#favoritelink")?.text()?.trim().orEmpty()
        val favIconStyle = doc.selectFirst("#fav .i")?.attr("style").orEmpty()
        val favoriteSlot: Int? = if (favIconStyle.isNotBlank() && favLinkText.isNotBlank() && !favLinkText.equals("Add to Favorites", ignoreCase = true)) {
            // background-position: 0px -(2 + slot*19)px
            val yPos = Regex("""background-position:\s*0(?:px)?\s*-(\d+)px""").find(favIconStyle)?.groupValues?.get(1)?.toIntOrNull()
            if (yPos != null) ((yPos - 2) / 19).coerceIn(0, 9) else 0
        } else null
        val favoriteName = if (favoriteSlot != null) favLinkText else ""

        // Parse gallery comments (#cdiv .c1) preserving <br> line breaks, links, images & existing vote highlight
        val comments = mutableListOf<GalleryComment>()
        for (c1 in doc.select("#cdiv .c1")) {
            val c6: Element = c1.selectFirst(".c6") ?: continue
            val cid = COMMENT_ID_REGEX.find(c6.attr("id"))?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val header = c1.selectFirst(".c3")?.text()?.trim().orEmpty()
            val author = c1.selectFirst(".c3 a")?.text()?.trim()
                ?: header.substringAfter("by ", "").trim().ifBlank { "匿名" }
            val postedTime = header.substringAfter("Posted on ", "").substringBefore(" by").trim()
            val isUploader = c1.selectFirst(".c4")?.text()?.contains("Uploader Comment", ignoreCase = true) == true
            val scoreText = c1.selectFirst(".c5 span")?.text()?.trim().orEmpty()
            val score = scoreText.replace("+", "").toIntOrNull() ?: 0
            val canVote = !isUploader && cid > 0L && c1.selectFirst(".c4 a[onclick*=vote_comment]") != null
            val upVoted = cid > 0L && c1.selectFirst("#comment_vote_up_$cid[style*=color]") != null
            val downVoted = cid > 0L && c1.selectFirst("#comment_vote_down_$cid[style*=color]") != null
            val myVote = when {
                upVoted -> 1
                downVoted -> -1
                else -> 0
            }
            val contentText = extractCommentTextPreservingBreaks(c6)
            if (contentText.isNotBlank()) {
                comments += GalleryComment(
                    id = cid,
                    author = author,
                    posted = postedTime,
                    score = score,
                    isUploader = isUploader,
                    contentText = contentText,
                    canVote = canVote,
                    myVote = myVote,
                )
            }
        }

        val rating = Regex("""([\d.]+)""").find(doc.selectFirst("#rating_label")?.text().orEmpty())
            ?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val ratingCount = doc.selectFirst("#rating_count")?.text()?.trim()?.toIntOrNull() ?: 0

        val tagsByNamespace = linkedMapOf<String, MutableList<String>>()
        for (tr in doc.select("#taglist tr")) {
            val ns = tr.selectFirst("td.tc")?.text()?.trim()?.removeSuffix(":").orEmpty()
            val names = tr.select("div.gt a, div.gtl a, div.gtw a").map { it.text().trim() }.filter { it.isNotEmpty() }
            if (names.isNotEmpty()) {
                tagsByNamespace.getOrPut(ns) { mutableListOf() }.addAll(names)
            }
        }

        // Parse preview page tokens + sprite/large thumbnail coordinates
        val pageTokens = mutableListOf<PageTokenEntry>()
        val gdtRoot: Element? = doc.selectFirst("#gdt")
        if (gdtRoot != null) {
            for (link in gdtRoot.select("a[href*=/s/]")) {
                val match = SINGLE_PAGE_HREF_REGEX.find(link.attr("href")) ?: continue
                val ptoken = match.groupValues[1]
                val pageIdx = match.groupValues[3].toIntOrNull() ?: continue

                // Modern E-Hentai wraps sprite style on the inner div or on the <a> child
                val spriteContainer: Element? = link.selectFirst("div[style*=background]") ?: link.parent()
                val style = spriteContainer?.attr("style").orEmpty()
                val sprite = parseSpriteRegion(style)
                val previewUrl = sprite?.sheetUrl
                    ?: link.selectFirst("img")?.attr("src").orEmpty()

                pageTokens += PageTokenEntry(
                    pageIndex = pageIdx,
                    ptoken = ptoken,
                    previewUrl = previewUrl,
                    sprite = sprite,
                )
            }
        }

        if (pages == 0) {
            val totalFromShowing = GALLERY_PREVIEW_TOTAL_REGEX.find(html)
                ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            pages = totalFromShowing ?: pageTokens.maxOfOrNull { it.pageIndex } ?: 0
        }

        // Determine preview page count and accurate previewsPerPage
        val previewPageNumbers = doc.select("table.ptt td a").mapNotNull { it.text().trim().toIntOrNull() }
        val previewPageCount = previewPageNumbers.maxOrNull() ?: 1
        val sortedTokens = pageTokens.distinctBy { it.pageIndex }.sortedBy { it.pageIndex }
        val previewsPerPage = when {
            currentPreviewPage == 0 && sortedTokens.isNotEmpty() && pages > sortedTokens.size -> sortedTokens.size
            sortedTokens.size >= 40 -> 40
            currentPreviewPage == 0 && sortedTokens.isNotEmpty() && previewPageCount > 1 -> sortedTokens.size
            else -> 20
        }

        return GalleryDetail(
            gid = gid,
            token = token,
            title = title,
            titleJpn = titleJpn,
            category = category,
            coverUrl = coverUrl,
            uploader = uploader,
            posted = posted,
            language = language,
            fileSize = fileSize,
            pages = pages,
            rating = rating,
            ratingCount = ratingCount,
            favoriteCount = favoriteCount,
            tagsByNamespace = tagsByNamespace,
            previewPageCount = previewPageCount,
            previewsPerPage = previewsPerPage,
            currentPreviewPage = currentPreviewPage,
            pageTokens = sortedTokens,
            apiKey = apiKey,
            apiUid = apiUid,
            favoriteSlot = favoriteSlot,
            favoriteName = favoriteName,
            parentLink = parentLink,
            newerVersions = newerVersions,
            torrentCount = torrentCount,
            comments = comments,
        )
    }

    fun parseSinglePageHtml(
        html: String,
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        contentType: String? = "text/html",
        isExHentai: Boolean = false,
    ): ResolvedPageSource {
        checkBlockingErrors(html, contentType, isExHentai = isExHentai)
        val doc = Jsoup.parse(html)
        val imgEl: Element? = doc.selectFirst("#img")
        val imgUrl = imgEl?.attr("src")?.trim().orEmpty()
        if (imgUrl.contains("509.gif", ignoreCase = true) || imgUrl.contains("509s.gif", ignoreCase = true)) {
            throw EhQuotaExceededException()
        }
        if (imgUrl.isBlank()) {
            throw EhException("无法从单页 HTML 提取图片地址 (gid=$gid, page=$pageIndex)")
        }
        val nl = doc.selectFirst("#loadfail")?.attr("onclick")?.let { NL_REGEX.find(it)?.groupValues?.get(1) }
            ?: NL_REGEX.find(html)?.groupValues?.get(1)
        // Modern E-Hentai places `fullimg` inside `#i6` (previously `#i7`); match any `a[href*=fullimg]`.
        val originUrl = doc.selectFirst("a[href*=fullimg]")?.attr("href")?.trim()
        val showkey = SHOWKEY_REGEX.find(html)?.groupValues?.get(1)

        val dimText = doc.selectFirst("#i2")?.text().orEmpty()
        val dims = IMG_DIM_REGEX.find(dimText)
        val width = dims?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val height = dims?.groupValues?.get(2)?.toIntOrNull() ?: 0

        // Extract neighboring page ptokens from #next / #prev links so sequential reading never
        // misses a ptoken across preview-page boundaries!
        val nextPtoken = doc.selectFirst("#next[href]")?.attr("href")?.let { href ->
            SINGLE_PAGE_HREF_REGEX.find(href)?.let { m ->
                val p = m.groupValues[3].toIntOrNull()
                if (p != null && p != pageIndex) p to m.groupValues[1] else null
            }
        }
        val prevPtoken = doc.selectFirst("#prev[href]")?.attr("href")?.let { href ->
            SINGLE_PAGE_HREF_REGEX.find(href)?.let { m ->
                val p = m.groupValues[3].toIntOrNull()
                if (p != null && p != pageIndex) p to m.groupValues[1] else null
            }
        }

        return ResolvedPageSource(
            gid = gid,
            pageIndex = pageIndex,
            ptoken = ptoken,
            imageUrl = imgUrl,
            reloadNl = nl,
            originUrl = originUrl,
            showkey = showkey,
            width = width,
            height = height,
            resolvedViaShowpageApi = false,
            nextPagePtoken = nextPtoken,
            prevPagePtoken = prevPtoken,
        )
    }

    /**
     * Parses E-Hentai `api.php` `showpage` JSON payload fragments (`i3`, `i6`, `x`, `y`).
     */
    fun parseShowpageFragments(
        i3Html: String,
        i6Html: String,
        width: Int,
        height: Int,
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        showkey: String,
    ): ResolvedPageSource {
        val i3Doc = Jsoup.parseBodyFragment(i3Html)
        val imgUrl = i3Doc.selectFirst("img#img, img")?.attr("src")?.trim().orEmpty()
        if (imgUrl.isBlank()) {
            throw EhException("showpage 响应缺少图片 URL (gid=$gid, page=$pageIndex)")
        }
        if (imgUrl.contains("509.gif", ignoreCase = true) || imgUrl.contains("509s.gif", ignoreCase = true)) {
            throw EhQuotaExceededException()
        }
        val nl = NL_REGEX.find(i6Html)?.groupValues?.get(1)
        val originUrl = Jsoup.parseBodyFragment(i6Html)
            .selectFirst("a[href*=fullimg]")?.attr("href")?.trim()

        // Extract next & prev page ptokens from showpage `i3` (`load_image(page, 'ptoken')` or `/s/...` href)
        val allLoadImage = LOAD_IMAGE_REGEX.findAll(i3Html).mapNotNull { m ->
            val p = m.groupValues[1].toIntOrNull()
            if (p != null && p != pageIndex) p to m.groupValues[2] else null
        }.toList()
        val allHrefTokens = SINGLE_PAGE_HREF_REGEX.findAll(i3Html).mapNotNull { m ->
            val p = m.groupValues[3].toIntOrNull()
            if (p != null && p != pageIndex) p to m.groupValues[1] else null
        }.toList()
        val combinedNeighbors = (allLoadImage + allHrefTokens).distinctBy { it.first }
        val nextPtoken = combinedNeighbors.firstOrNull { it.first == pageIndex + 1 }
            ?: combinedNeighbors.firstOrNull { it.first > pageIndex }
        val prevPtoken = combinedNeighbors.firstOrNull { it.first == pageIndex - 1 }
            ?: combinedNeighbors.firstOrNull { it.first < pageIndex }

        return ResolvedPageSource(
            gid = gid,
            pageIndex = pageIndex,
            ptoken = ptoken,
            imageUrl = imgUrl,
            reloadNl = nl,
            originUrl = originUrl,
            showkey = showkey,
            width = width,
            height = height,
            resolvedViaShowpageApi = true,
            nextPagePtoken = nextPtoken,
            prevPagePtoken = prevPtoken,
        )
    }

    fun parseImageLimits(html: String): ImageLimits? {
        val match = IMAGE_LIMITS_REGEX.find(html) ?: return null
        val current = match.groupValues[1].replace(",", "").toIntOrNull() ?: return null
        val maximum = match.groupValues[2].replace(",", "").toIntOrNull() ?: return null
        val resetCost = RESET_COST_REGEX.find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0
        return ImageLimits(current = current, maximum = maximum, resetCost = resetCost)
    }

    private fun extractCommentTextPreservingBreaks(c6: Element): String {
        val clone = c6.clone()
        clone.select("br").before(COMMENT_BREAK_SENTINEL)
        clone.select("p").after(COMMENT_BREAK_SENTINEL)
        clone.select("img").forEach { img ->
            val alt = img.attr("alt").trim()
            img.replaceWith(org.jsoup.nodes.TextNode(if (alt.isNotBlank()) "[$alt]" else "[图片]"))
        }
        clone.select("a[href]").forEach { a ->
            val href = a.attr("href").trim()
            val txt = a.text().trim()
            if (href.startsWith("http") && txt.isNotBlank() && !txt.equals(href, ignoreCase = true) && !txt.contains(href)) {
                a.text("$txt ($href)")
            }
        }
        return clone.text()
            .replace(COMMENT_BREAK_SENTINEL, "\n")
            .lines()
            .map { it.trim() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun parseListFavoriteSlot(row: Element, postedEl: Element?): Int? {
        // 1. E-Hentai Extended/Compact/Thumbnail marks favorited items on `div[id^=posted_]` via `border-color`
        val postedStyle = postedEl?.attr("style").orEmpty().lowercase().replace(" ", "")
        if (postedStyle.contains("border-color:")) {
            val color = postedStyle.substringAfter("border-color:").substringBefore(";").trim()
            FAV_BORDER_COLORS[color]?.let { return it }
            if (postedEl?.attr("title").orEmpty().isNotBlank()) return 0
        }
        // 2. Favorite sprite icon (`div.i[style*=background-position]`)
        val favIconStyle = row.selectFirst(".glfav .i, .i[style*=background-position]")?.attr("style").orEmpty()
        if (favIconStyle.isNotBlank()) {
            val yPos = Regex("""background-position:\s*0(?:px)?\s*-(\d+)px""").find(favIconStyle)
                ?.groupValues?.get(1)?.toIntOrNull()
            if (yPos != null) return ((yPos - 2) / 19).coerceIn(0, 9)
        }
        return null
    }

    fun parseSpriteRegion(style: String): SpriteRegion? {
        if (style.isBlank()) return null
        val w = SPRITE_WIDTH_REGEX.find(style)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val h = SPRITE_HEIGHT_REGEX.find(style)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val bg = SPRITE_BG_REGEX.find(style) ?: return null
        val url = bg.groupValues[2].trim()
        val rawX = bg.groupValues[3].toIntOrNull() ?: 0
        val rawY = bg.groupValues[4].toIntOrNull() ?: 0
        if (url.isBlank() || w <= 0 || h <= 0) return null
        return SpriteRegion(
            sheetUrl = url,
            x = kotlin.math.abs(rawX),
            y = kotlin.math.abs(rawY),
            width = w,
            height = h,
        )
    }

    private fun parseRatingFromElement(el: Element?): Float {
        if (el == null) return 0f
        val style = el.attr("style")
        val match = RATING_BG_REGEX.find(style) ?: return 0f
        val x = match.groupValues[1].toIntOrNull() ?: 0
        val y = match.groupValues[2].toIntOrNull() ?: -1
        // E-Hentai star sprite: each full star is 16px shift in X; y=-21 means -0.5 star.
        val base = 5.0f + (x / 16.0f)
        val half = if (y <= -20) -0.5f else 0.0f
        return (base + half).coerceIn(0f, 5f)
    }

    private fun parseTagString(raw: String): GalleryTag? {
        if (raw.isBlank()) return null
        val idx = raw.indexOf(':')
        return if (idx > 0) {
            GalleryTag(raw.substring(0, idx).trim(), raw.substring(idx + 1).trim())
        } else {
            GalleryTag("", raw.trim())
        }
    }

    /**
     * Parses E-Hentai's official `toplist.php` overview page into all 6 non-gallery community
     * leaderboards (Uploader, Tagging, Hentai@Home, EHTracker, Cleanup, Rating & Reviewing)
     * across all 4 official periods (Yesterday, Past Month, Past Year, All-Time).
     *
     * Supports BOTH:
     * 1. Live E-Hentai horizontal 4-column table layout (`<table class="tt">` / `<table>` where columns 0..3
     *    are All-Time / Past Year / Past Month / Yesterday side-by-side)
     * 2. Vertical per-period box layout (`div.tdo` + `div.tde`)
     */
    fun parseCommunityToplists(html: String): CommunityToplistOverview {
        val doc = Jsoup.parse(html)
        val result = linkedMapOf<CommunityToplistCategory, MutableMap<ToplistPeriod, MutableList<CommunityToplistEntry>>>()

        fun addEntry(
            cat: CommunityToplistCategory,
            period: ToplistPeriod,
            rawName: String,
            href: String,
            explicitRank: Int?,
            detail: String,
        ) {
            if (href.contains("toplist.php", ignoreCase = true)) return
            val trimmed = rawName.trim()
            if (trimmed.isBlank() || isExactPeriodHeader(trimmed)) return
            val cleanName = trimmed
                .removePrefix("#")
                .replace(Regex("^\\d+\\.?\\s*"), "")
                .trim()
            if (cleanName.isBlank()) return
            val periodMap = result.getOrPut(cat) { linkedMapOf() }
            val list = periodMap.getOrPut(period) { mutableListOf() }
            if (list.any { it.name.equals(cleanName, ignoreCase = true) }) return
            val rank = explicitRank ?: (list.size + 1)
            val uploaderQuery = if (cat == CommunityToplistCategory.UPLOADER || href.contains("/uploader/", ignoreCase = true)) {
                "uploader:\"$cleanName\""
            } else null
            list += CommunityToplistEntry(
                rank = rank,
                name = cleanName,
                detail = detail,
                uploaderQuery = uploaderQuery,
            )
        }

        fun parseHorizontalMultiColumnTable(cat: CommunityToplistCategory, table: Element): Boolean {
            val rows = table.select("tr")
            if (rows.size < 2) return false
            // Find the header row containing >= 2 period columns (e.g. All-Time / Past Year / Past Month / Yesterday)
            var headerRowIdx = -1
            var colToPeriod = emptyMap<Int, ToplistPeriod>()
            for (rIdx in 0 until minOf(3, rows.size)) {
                val cells = rows[rIdx].children().filter { it.tagName().equals("th", true) || it.tagName().equals("td", true) }
                val mapping = linkedMapOf<Int, ToplistPeriod>()
                cells.forEachIndexed { cIdx, cell ->
                    val tlHref = cell.selectFirst("a[href*=toplist.php?tl=]")?.attr("href").orEmpty()
                    val p = matchToplistPeriod(cell.text()) ?: matchToplistPeriodFromTlParam(tlHref)
                    if (p != null) mapping[cIdx] = p
                }
                if (mapping.size >= 2) {
                    headerRowIdx = rIdx
                    colToPeriod = mapping
                    break
                }
            }
            if (headerRowIdx < 0 || colToPeriod.isEmpty()) return false

            var parsedAny = false
            for (rIdx in (headerRowIdx + 1) until rows.size) {
                val cells = rows[rIdx].children().filter { it.tagName().equals("td", true) }
                for ((cIdx, period) in colToPeriod) {
                    val cell = cells.getOrNull(cIdx) ?: continue
                    val items = cell.select("div.tde, div.tdd, p, li").ifEmpty { listOf(cell) }
                    for (item in items) {
                        val link = item.selectFirst("a")
                        val href = link?.attr("href").orEmpty()
                        val text = link?.text()?.trim()?.takeIf { it.isNotBlank() } ?: item.text().trim()
                        if (text.isBlank()) continue
                        val rankFromText = Regex("^#?(\\d+)\\b").find(item.text().trim())?.groupValues?.get(1)?.toIntOrNull()
                        addEntry(cat, period, text, href, rankFromText, "")
                        parsedAny = true
                    }
                }
            }
            return parsedAny
        }

        fun parseSectionContainer(cat: CommunityToplistCategory, container: Element) {
            // Strategy A: Horizontal 4-column table(s) inside this section (real E-Hentai `toplist.php` layout!)
            var foundInTables = false
            for (table in container.select("table")) {
                if (parseHorizontalMultiColumnTable(cat, table)) {
                    foundInTables = true
                }
            }
            if (foundInTables) return

            // Strategy B: Vertical per-period boxes (`div.tdo` or `table` with 1 period each)
            val boxes = container.select("div.tdo, table")
            for (box in boxes) {
                val headerEl = box.selectFirst("h2, h3, th, a[href*=toplist.php?tl=], div.tdh")
                val period = matchToplistPeriod(headerEl?.text().orEmpty())
                    ?: matchToplistPeriodFromTlParam(headerEl?.attr("href").orEmpty())
                    ?: continue
                val itemEls = box.select("div.tde, tr").ifEmpty { box.select("a") }
                for (el in itemEls) {
                    val link = if (el.tagName().equals("a", true)) el else el.selectFirst("a")
                    val href = link?.attr("href").orEmpty()
                    val rawName = link?.text()?.trim()?.takeIf { it.isNotBlank() }
                        ?: el.select("td").getOrNull(1)?.text()?.trim()?.takeIf { it.isNotBlank() }
                        ?: el.text().trim()
                    val rank = el.selectFirst("td")?.text()?.trim()?.removePrefix("#")?.toIntOrNull()
                        ?: Regex("^#?(\\d+)\\b").find(el.text().trim())?.groupValues?.get(1)?.toIntOrNull()
                    val score = el.select("td").lastOrNull()?.text()?.trim()
                        ?.takeIf { it != rawName && it != "#$rank" && it != "$rank" }
                        .orEmpty()
                    addEntry(cat, period, rawName, href, rank, score)
                }
            }
        }

        // Strategy 1: Grouped sections (`div.dc`)
        for (section in doc.select("div.dc")) {
            val heading = section.selectFirst("h1, h2, h3, div.tdh")?.text().orEmpty()
            val cat = matchCommunityCategory(heading) ?: continue
            parseSectionContainer(cat, section)
        }

        // Strategy 2: Walk ALL heading/label elements (`h1, h2, h3, div, th`) inside `div.ido` / `body`
        if (result.isEmpty()) {
            val root = doc.selectFirst("div.ido") ?: doc.body()
            var currentCat: CommunityToplistCategory? = null
            for (el in root.allElements) {
                if (el == root) continue
                val tag = el.tagName().lowercase()
                if (tag == "h1" || tag == "h2" || tag == "h3" || (tag == "div" && el.ownText().contains("Toplist", ignoreCase = true))) {
                    val text = el.ownText().ifBlank { el.text() }
                    val matched = matchCommunityCategory(text)
                    if (matched != null) {
                        currentCat = matched
                    } else if (text.contains("Gallery", ignoreCase = true)) {
                        currentCat = null
                    }
                } else if (tag == "table" && currentCat != null) {
                    parseHorizontalMultiColumnTable(currentCat, el)
                }
            }
        }

        // Strategy 3: Direct `a[href*="toplist.php?tl="]` anchor discovery (handles ANY wrapper DOM!)
        if (result.isEmpty()) {
            val tlRegex = Regex("toplist\\.php\\?tl=(\\d+)", RegexOption.IGNORE_CASE)
            for (anchor in doc.select("a[href*=toplist.php?tl=]")) {
                val tlCode = tlRegex.find(anchor.attr("href"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
                val (cat, period) = mapTlCodeToCommunity(tlCode) ?: continue
                val parentTable = anchor.parents().firstOrNull { it.tagName().equals("table", true) }
                if (parentTable != null && parseHorizontalMultiColumnTable(cat, parentTable)) continue
                val parentBox = anchor.parent()?.parent() ?: continue
                for (el in parentBox.select("div, tr, p, li, a")) {
                    if (el == anchor) continue
                    val link = if (el.tagName().equals("a", true)) el else el.selectFirst("a")
                    val href = link?.attr("href").orEmpty()
                    val text = link?.text()?.trim()?.takeIf { it.isNotBlank() } ?: el.ownText().trim()
                    if (text.isNotBlank()) addEntry(cat, period, text, href, null, "")
                }
            }
        }

        return CommunityToplistOverview(
            boards = result.mapValues { (_, pMap) -> pMap.mapValues { (_, list) -> list.toList() } }
                .filterValues { it.isNotEmpty() },
        )
    }

    /** Parses a single dedicated `toplist.php?tl=XX` community leaderboard page (top 50-200 ranked users). */
    fun parseSingleCommunityToplist(
        html: String,
        category: CommunityToplistCategory,
    ): List<CommunityToplistEntry> {
        val doc = Jsoup.parse(html)
        val entries = mutableListOf<CommunityToplistEntry>()
        val seen = HashSet<String>()
        val rows = doc.select("table tr")
        for (row in rows) {
            val cells = row.children().filter { it.tagName().equals("td", true) }
            if (cells.isEmpty()) continue
            val link = row.selectFirst("a[href]")
            val href = link?.attr("href").orEmpty()
            if (href.contains("toplist.php", ignoreCase = true)) continue

            // Typical E-Hentai single toplist row: [rank, username (link or text), score/count]
            val firstText = cells.getOrNull(0)?.text()?.trim().orEmpty()
            val parsedRank = firstText.removePrefix("#").removeSuffix(".").toIntOrNull()
            val nameCellText = link?.text()?.trim()?.takeIf { it.isNotBlank() }
                ?: cells.getOrNull(if (parsedRank != null) 1 else 0)?.text()?.trim().orEmpty()
            val cleanName = nameCellText.removePrefix("#").replace(Regex("^\\d+\\.?\\s*"), "").trim()
            if (cleanName.isBlank() || isExactPeriodHeader(cleanName)) continue
            if (cleanName.equals("Rank", true) || cleanName.equals("User", true) || cleanName.equals("Name", true)) continue
            if (!seen.add(cleanName.lowercase())) continue

            val detail = cells.lastOrNull()?.text()?.trim()
                ?.takeIf { it != firstText && it != nameCellText && it != cleanName }
                .orEmpty()
            val uploaderQuery = if (category == CommunityToplistCategory.UPLOADER || href.contains("/uploader/", ignoreCase = true)) {
                "uploader:\"$cleanName\""
            } else null

            entries += CommunityToplistEntry(
                rank = parsedRank ?: (entries.size + 1),
                name = cleanName,
                detail = detail,
                uploaderQuery = uploaderQuery,
            )
        }
        return entries
    }

    fun communityTlCode(category: CommunityToplistCategory, period: ToplistPeriod): Int {
        val prefix = when (category) {
            CommunityToplistCategory.UPLOADER -> 20
            CommunityToplistCategory.TAGGING -> 30
            CommunityToplistCategory.HATH -> 50
            CommunityToplistCategory.EHTRACKER -> 60
            CommunityToplistCategory.CLEANUP -> 70
            CommunityToplistCategory.RATING -> 80
        }
        val suffix = when (period) {
            ToplistPeriod.YESTERDAY -> 5
            ToplistPeriod.PAST_MONTH -> 3
            ToplistPeriod.PAST_YEAR -> 2
            ToplistPeriod.ALL_TIME -> 1
        }
        return prefix + suffix
    }

    private fun matchCommunityCategory(raw: String): CommunityToplistCategory? =
        CommunityToplistCategory.entries.firstOrNull { raw.contains(it.headerKeyword, ignoreCase = true) }

    private fun matchToplistPeriodFromTlParam(href: String): ToplistPeriod? {
        val tl = Regex("tl=(\\d+)").find(href)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return when (tl % 10) {
            5 -> ToplistPeriod.YESTERDAY
            3 -> ToplistPeriod.PAST_MONTH
            2 -> ToplistPeriod.PAST_YEAR
            1 -> ToplistPeriod.ALL_TIME
            else -> null
        }
    }

    private fun mapTlCodeToCommunity(tlCode: Int): Pair<CommunityToplistCategory, ToplistPeriod>? {
        val period = when (tlCode % 10) {
            5 -> ToplistPeriod.YESTERDAY
            3 -> ToplistPeriod.PAST_MONTH
            2 -> ToplistPeriod.PAST_YEAR
            1 -> ToplistPeriod.ALL_TIME
            else -> return null
        }
        val cat = when (tlCode / 10) {
            2 -> CommunityToplistCategory.UPLOADER
            3 -> CommunityToplistCategory.TAGGING
            5 -> CommunityToplistCategory.HATH
            6 -> CommunityToplistCategory.EHTRACKER
            7 -> CommunityToplistCategory.CLEANUP
            8 -> CommunityToplistCategory.RATING
            else -> return null
        }
        return cat to period
    }

    private fun isExactPeriodHeader(raw: String): Boolean {
        val s = raw.trim().lowercase()
        return s == "yesterday" || s == "past month" || s == "past year" ||
            s == "all-time" || s == "all time" ||
            s == "昨日" || s == "昨天" || s == "近一月" || s == "过去一个月" ||
            s == "近一年" || s == "过去一年" || s == "总榜" || s == "所有时间"
    }

    private fun matchToplistPeriod(raw: String): ToplistPeriod? {
        val s = raw.lowercase()
        return when {
            "yesterday" in s || "昨日" in s || "昨天" in s -> ToplistPeriod.YESTERDAY
            "month" in s || "近一月" in s || "一个月" in s -> ToplistPeriod.PAST_MONTH
            "year" in s || "近一年" in s || "一年" in s -> ToplistPeriod.PAST_YEAR
            "all-time" in s || "all time" in s || "总榜" in s || "所有时间" in s -> ToplistPeriod.ALL_TIME
            else -> null
        }
    }

    /** Parses E-Hentai `mytags` HTML page into [com.igonso.eh.model.EhMyTagsPage]. */
    fun parseMyTagsPage(html: String): com.igonso.eh.model.EhMyTagsPage {
        val apiUid = Regex("""var\s+apiuid\s*=\s*(\d+)""").find(html)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val apiKey = Regex("""var\s+apikey\s*=\s*["']([^"']+)["']""").find(html)?.groupValues?.get(1).orEmpty()
        val doc = Jsoup.parse(html)
        val entries = mutableListOf<com.igonso.eh.model.EhMyTagEntry>()
        val seenIds = HashSet<Long>()
        for (row in doc.select("div[id^=usertag_]")) {
            val idStr = row.id().removePrefix("usertag_")
            val tagId = idStr.toLongOrNull() ?: continue
            if (!seenIds.add(tagId)) continue
            val tagEl = row.selectFirst("div.gt, div.gtl, div.gtw, a[title]")
            val rawName = tagEl?.attr("title")?.trim()?.takeIf { it.isNotBlank() }
                ?: tagEl?.text()?.trim().orEmpty()
            if (rawName.isBlank()) continue
            val watchInput = row.selectFirst("#tagwatch_$tagId, input[id=tagwatch_$tagId]")
            val hideInput = row.selectFirst("#taghide_$tagId, input[id=taghide_$tagId]")
            val weightInput = row.selectFirst("#tagweight_$tagId, input[id=tagweight_$tagId]")
            val watched = watchInput?.hasAttr("checked") == true
            val hidden = hideInput?.hasAttr("checked") == true
            val weight = weightInput?.attr("value")?.trim()?.toIntOrNull() ?: 10
            entries += com.igonso.eh.model.EhMyTagEntry(
                tagId = tagId,
                tagName = rawName,
                watched = watched,
                hidden = hidden,
                weight = weight,
            )
        }
        return com.igonso.eh.model.EhMyTagsPage(
            apiUid = apiUid,
            apiKey = apiKey,
            tags = entries,
        )
    }
}
