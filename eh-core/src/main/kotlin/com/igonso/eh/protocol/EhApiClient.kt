package com.igonso.eh.protocol

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.igonso.eh.model.ControlPlaneProbeResult
import com.igonso.eh.model.EhAccountImageConfig
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.FavoritesPage
import com.igonso.eh.model.FavoritesSortOrder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GalleryListPage
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag
import com.igonso.eh.model.GalleryTorrent
import com.igonso.eh.model.ImageLimits
import com.igonso.eh.model.ResolvedPageSource
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.network.EhMultiIpRacer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Hybrid E-Hentai / ExHentai protocol client operating over Channel A (Control Plane):
 * - Deterministic list/detail HTML scraping
 * - Official `api.php` `gdata` batch metadata fetch (up to 25 galleries per call)
 * - Ultra-fast `showkey` + `api.php` `showpage` JSON page resolver (90% smaller than full HTML)
 *   with transparent HTML bootstrap & automatic expiry refresh
 * - `home.php` live Image Limits reader
 */
data class EhLoginResult(
    val success: Boolean,
    val cookie: EhAuthCookie,
    val needsWebVerification: Boolean = false,
    val message: String,
)

class EhApiClient(
    val transport: EhDualChannelTransport,
    val urlBuilder: EhUrlBuilder = EhUrlBuilder { transport.config },
    private val gson: Gson = Gson(),
) {
    private data class CachedDetail(val detail: GalleryDetail, val cachedAtMs: Long)

    private val showkeyCache = ConcurrentHashMap<Long, String>()
    private val showkeyBootstrapLocks = Array(32) { Mutex() }
    private val gdataRateLimitMutex = Mutex()
    private val lastGDataCallMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val detailCache = ConcurrentHashMap<String, CachedDetail>()
    val multiIpRacer = EhMultiIpRacer(transport)

    private fun bootstrapLockFor(gid: Long): Mutex =
        showkeyBootstrapLocks[(gid.hashCode() and 0x7fffffff) % showkeyBootstrapLocks.size]

    private fun isExSite(): Boolean = transport.config.site == EhSite.EX_HENTAI

    fun cachedShowkey(gid: Long): String? = showkeyCache[gid]

    fun invalidateShowkey(gid: Long) {
        showkeyCache.remove(gid)
    }

    fun invalidateGalleryDetailCache(gid: Long) {
        detailCache.keys.removeIf { it.contains("|$gid|") }
    }

    fun clearShowkeyCache() {
        showkeyCache.clear()
        detailCache.clear()
    }

    suspend fun fetchGalleryList(query: SearchQuery): GalleryListPage = withContext(Dispatchers.IO) {
        val url = urlBuilder.listUrl(query)
        val (body, contentType) = multiIpRacer.fetchControlHtmlRaced(url)
        EhHtmlParser.checkBlockingErrors(body, contentType, isExHentai = isExSite())
        EhHtmlParser.parseGalleryList(body)
    }

    /** Fetches all 6 official non-gallery community leaderboards from `toplist.php` in 1 request. */
    suspend fun fetchCommunityToplists(): com.igonso.eh.model.CommunityToplistOverview = withContext(Dispatchers.IO) {
        val url = urlBuilder.toplistOverviewUrl()
        val (body, contentType) = multiIpRacer.fetchControlHtmlRaced(url)
        EhHtmlParser.checkBlockingErrors(body, contentType, isExHentai = false)
        EhHtmlParser.parseCommunityToplists(body)
    }

    /** Fetches a specific non-gallery community leaderboard page directly (`toplist.php?tl=XX`). */
    suspend fun fetchCommunityToplistBoard(
        category: com.igonso.eh.model.CommunityToplistCategory,
        period: com.igonso.eh.model.ToplistPeriod,
    ): List<com.igonso.eh.model.CommunityToplistEntry> = withContext(Dispatchers.IO) {
        val tl = EhHtmlParser.communityTlCode(category, period)
        val url = "${urlBuilder.toplistOverviewUrl()}?tl=$tl"
        val (body, contentType) = multiIpRacer.fetchControlHtmlRaced(url)
        EhHtmlParser.checkBlockingErrors(body, contentType, isExHentai = false)
        EhHtmlParser.parseSingleCommunityToplist(body, category)
    }

    suspend fun fetchFavorites(favcat: Int? = null, nextCursor: String? = null): GalleryListPage =
        withContext(Dispatchers.IO) {
            val url = urlBuilder.favoritesUrl(favcat, "", nextCursor)
            val (body, contentType) = multiIpRacer.fetchControlHtmlRaced(url)
            EhHtmlParser.checkBlockingErrors(body, contentType, isExHentai = isExSite())
            EhHtmlParser.parseGalleryList(body)
        }

    /** Fetches cloud favorites including all 10 custom folder names/counts (`favorites.php`). */
    suspend fun fetchFavoritesPage(
        favcat: Int? = null,
        keyword: String = "",
        nextCursor: String? = null,
        sortOrder: FavoritesSortOrder? = null,
    ): FavoritesPage = withContext(Dispatchers.IO) {
        val url = urlBuilder.favoritesUrl(favcat, keyword, nextCursor, sortOrder)
        val (body, contentType) = multiIpRacer.fetchControlHtmlRaced(url)
        EhHtmlParser.checkBlockingErrors(body, contentType, isExHentai = isExSite())
        EhHtmlParser.parseFavoritesPage(body)
    }

    /** Fetches current favorite slot and note for a gallery from `gallerypopups.php?act=addfav`. */
    suspend fun fetchFavoriteNote(gid: Long, token: String): Pair<Int?, String> = withContext(Dispatchers.IO) {
        val (html, ct) = executeGet(urlBuilder.favoritePopupUrl(gid, token))
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        EhHtmlParser.parseFavoriteNoteAndSlot(html)
    }

    /** Adds, moves, or removes (`favcat == null`) a gallery in the user's cloud favorites with optional note. */
    suspend fun updateFavorite(
        gid: Long,
        token: String,
        favcat: Int?,
        note: String = "",
    ): Unit = withContext(Dispatchers.IO) {
        val url = urlBuilder.favoritePopupUrl(gid, token)
        val form = FormBody.Builder()
            .add("favcat", favcat?.coerceIn(0, 9)?.toString() ?: "favdel")
            .add("favnote", note.take(200))
            .add("apply", if (favcat == null) "Apply Changes" else "Add to Favorites")
            .add("update", "1")
            .build()
        val req = Request.Builder()
            .url(url)
            .post(form)
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", url)
            .build()
        val (body, ct) = awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string() to resp.header("Content-Type")
        }
        EhHtmlParser.checkBlockingErrors(body, ct, isExHentai = isExSite())
        if (body.contains("ipb_login_form", ignoreCase = true) ||
            body.contains("This page requires you to log on", ignoreCase = true)
        ) {
            throw EhException("登录态已失效，请重新登录后再操作云端收藏")
        }
        invalidateGalleryDetailCache(gid)
    }

    /** Batch-moves (`targetFavcat in 0..9`) or batch-deletes (`targetFavcat == null`) cloud favorites in one request. */
    suspend fun batchUpdateFavorites(
        gids: List<Long>,
        targetFavcat: Int?,
    ): Unit = withContext(Dispatchers.IO) {
        val uniqueGids = gids.filter { it > 0L }.distinct()
        if (uniqueGids.isEmpty()) return@withContext
        val url = urlBuilder.favoritesUrl()
        val formBuilder = FormBody.Builder()
            .add("ddact", targetFavcat?.coerceIn(0, 9)?.let { "fav$it" } ?: "delete")
            .add("apply", "Apply")
        uniqueGids.forEach { gid ->
            formBuilder.add("modifygids[]", gid.toString())
        }
        val req = Request.Builder()
            .url(url)
            .post(formBuilder.build())
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", url)
            .build()
        val (body, ct) = awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string() to resp.header("Content-Type")
        }
        EhHtmlParser.checkBlockingErrors(body, ct, isExHentai = isExSite())
        if (body.contains("ipb_login_form", ignoreCase = true) ||
            body.contains("This page requires you to log on", ignoreCase = true)
        ) {
            throw EhException("登录态已失效，请重新登录后再操作云端收藏")
        }
        uniqueGids.forEach(::invalidateGalleryDetailCache)
    }

    /** Fetches official E-Hentai `mytags` cloud watched/hidden tags page. */
    suspend fun fetchMyTags(): com.igonso.eh.model.EhMyTagsPage = withContext(Dispatchers.IO) {
        val (html, ct) = executeGet(urlBuilder.myTagsUrl())
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        if (html.contains("ipb_login_form", ignoreCase = true) ||
            html.contains("This page requires you to log on", ignoreCase = true)
        ) {
            throw EhException("请先登录 E-Hentai 账号后再管理云端关注标签")
        }
        EhHtmlParser.parseMyTagsPage(html)
    }

    /** Adds a tag to E-Hentai `mytags` (watched and/or hidden) and returns the refreshed page. */
    suspend fun addMyTag(
        rawTag: String,
        watched: Boolean,
        hidden: Boolean,
        weight: Int = 10,
    ): com.igonso.eh.model.EhMyTagsPage = withContext(Dispatchers.IO) {
        val normalized = rawTag.trim().removePrefix("-").replace("\"", "").removeSuffix("$").trim()
        if (normalized.isBlank()) throw EhException("标签名不能为空")
        val url = urlBuilder.myTagsUrl()
        val formBuilder = FormBody.Builder()
            .add("usertag_action", "add")
            .add("tagname_new", normalized)
            .add("tagcolor_new", "")
            .add("tagweight_new", weight.coerceIn(-99, 99).toString())
        if (watched) formBuilder.add("tagwatch_new", "on")
        if (hidden) formBuilder.add("taghide_new", "on")
        val req = Request.Builder()
            .url(url)
            .post(formBuilder.build())
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", url)
            .build()
        val (body, ct) = awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string() to resp.header("Content-Type")
        }
        EhHtmlParser.checkBlockingErrors(body, ct, isExHentai = isExSite())
        if (body.contains("ipb_login_form", ignoreCase = true)) {
            throw EhException("登录态已失效，请重新登录")
        }
        EhHtmlParser.parseMyTagsPage(body)
    }

    /** Updates an existing `mytags` entry via official `api.php` `setusertag`. */
    suspend fun updateMyTag(
        apiUid: Long,
        apiKey: String,
        tagId: Long,
        watched: Boolean,
        hidden: Boolean,
        weight: Int = 10,
    ): Unit = withContext(Dispatchers.IO) {
        if (apiUid <= 0L || apiKey.isBlank() || tagId <= 0L) {
            throw EhException("缺少 MyTags 接口鉴权参数，请刷新重试")
        }
        val payload = JsonObject().apply {
            addProperty("method", "setusertag")
            addProperty("apiuid", apiUid)
            addProperty("apikey", apiKey)
            addProperty("tagid", tagId)
            addProperty("tagwatch", if (watched) 1 else 0)
            addProperty("taghide", if (hidden) 1 else 0)
            addProperty("tagcolor", "")
            addProperty("tagweight", weight.coerceIn(-99, 99))
        }
        val (raw, ct) = executePostJson(urlBuilder.apiUrl(), payload.toString())
        val json = parseApiJsonObject(raw, ct, "更新云端标签")
        val err = json.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        if (err.isNotBlank()) throw EhException("更新标签失败：$err")
    }

    /** Deletes one or more `mytags` entries by tagId and returns the refreshed page. */
    suspend fun deleteMyTags(tagIds: List<Long>): com.igonso.eh.model.EhMyTagsPage = withContext(Dispatchers.IO) {
        val ids = tagIds.filter { it > 0L }.distinct()
        if (ids.isEmpty()) return@withContext fetchMyTags()
        val url = urlBuilder.myTagsUrl()
        val formBuilder = FormBody.Builder()
            .add("usertag_action", "mass")
            .add("usertag_target", "0")
        ids.forEach { id -> formBuilder.add("modify_usertags[]", id.toString()) }
        val req = Request.Builder()
            .url(url)
            .post(formBuilder.build())
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", url)
            .build()
        val (body, ct) = awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string() to resp.header("Content-Type")
        }
        EhHtmlParser.checkBlockingErrors(body, ct, isExHentai = isExSite())
        EhHtmlParser.parseMyTagsPage(body)
    }

    /** Rates a gallery (0.5 .. 5.0 stars in 0.5 increments) via official `api.php` `rategallery`. */
    suspend fun rateGallery(
        gid: Long,
        token: String,
        apiUid: Long,
        apiKey: String,
        stars: Float,
    ): Pair<Float, Int> = withContext(Dispatchers.IO) {
        if (apiUid <= 0L || apiKey.isBlank()) throw EhException("请先登录账号后再评分")
        val ratingInt = (stars * 2f).toInt().coerceIn(1, 10)
        val payload = JsonObject().apply {
            addProperty("method", "rategallery")
            addProperty("apiuid", apiUid)
            addProperty("apikey", apiKey)
            addProperty("gid", gid)
            addProperty("token", token)
            addProperty("rating", ratingInt)
        }
        val (raw, ct) = executePostJson(urlBuilder.apiUrl(), payload.toString())
        val json = parseApiJsonObject(raw, ct, "评分")
        val apiErr = json.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        if (apiErr.isNotBlank()) throw EhException("评分失败：$apiErr")
        val avg = json.get("rating_avg")?.takeIf { !it.isJsonNull }?.asFloat ?: stars
        val cnt = json.get("rating_cnt")?.takeIf { !it.isJsonNull }?.asInt ?: 0
        invalidateGalleryDetailCache(gid)
        avg to cnt
    }

    /** Posts a new gallery comment and returns the refreshed [GalleryDetail] with updated comments. */
    suspend fun postComment(gid: Long, token: String, commentText: String): GalleryDetail =
        withContext(Dispatchers.IO) {
            val text = commentText.trim()
            if (text.length < 10) throw EhException("E 站要求评论内容不少于 10 个字符")
            val url = urlBuilder.galleryDetailUrl(gid, token, 0)
            val form = FormBody.Builder()
                .add("commenttext_new", text)
                .build()
            val req = Request.Builder()
                .url(url)
                .post(form)
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .header("Referer", url)
                .build()
            val (html, ct) = awaitCall(transport.controlClient.newCall(req)).use { resp ->
                if (!resp.isSuccessful) throw EhHttpException(resp.code)
                resp.body.string() to resp.header("Content-Type")
            }
            EhHtmlParser.checkBlockingErrors(html, ct ?: "text/html", isExHentai = isExSite())
            if (html.contains("ipb_login_form", ignoreCase = true) ||
                html.contains("This page requires you to log on", ignoreCase = true)
            ) {
                throw EhException("登录态已失效，请重新登录后再发表评论")
            }
            val errNotice = Jsoup.parse(html).selectFirst("#cdiv p.br")?.text()?.trim().orEmpty()
            if (errNotice.isNotBlank()) throw EhException("E 站拒绝评论：$errNotice")
            val parsed = EhHtmlParser.parseGalleryDetail(html, gid, token, 0)
            invalidateGalleryDetailCache(gid)
            parsed
        }

    /** Votes +1 or -1 on a gallery comment via official `api.php` `vote_comment`. Returns `(score, myVote)`. */
    suspend fun voteComment(
        gid: Long,
        token: String,
        apiUid: Long,
        apiKey: String,
        commentId: Long,
        vote: Int,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (apiUid <= 0L || apiKey.isBlank()) throw EhException("请先登录后再给评论投票")
        val payload = JsonObject().apply {
            addProperty("method", "vote_comment")
            addProperty("apiuid", apiUid)
            addProperty("apikey", apiKey)
            addProperty("gid", gid)
            addProperty("token", token)
            addProperty("comment_id", commentId)
            addProperty("comment_vote", if (vote >= 0) 1 else -1)
        }
        val (raw, ct) = executePostJson(urlBuilder.apiUrl(), payload.toString())
        val json = parseApiJsonObject(raw, ct, "投票")
        val apiErr = json.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        if (apiErr.isNotBlank()) throw EhException("投票失败：$apiErr")
        val score = json.get("comment_score")?.takeIf { !it.isJsonNull }?.asInt ?: 0
        val myVote = json.get("comment_vote")?.takeIf { !it.isJsonNull }?.asInt ?: 0
        score to myVote
    }

    /** Fetches official `.torrent` files attached to a gallery (`gallerytorrents.php`). */
    suspend fun fetchGalleryTorrents(gid: Long, token: String): List<GalleryTorrent> =
        withContext(Dispatchers.IO) {
            val (html, ct) = executeGet(urlBuilder.torrentsUrl(gid, token))
            EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
            EhHtmlParser.parseGalleryTorrents(html)
        }

    /**
     * Official E-Hentai / ExHentai Reverse Image Search (`upld.{e-hentai,exhentai}.org/image_lookup.php`).
     * Two-stage resilient pipeline:
     * 1. Upload image with generous timeout & `followRedirects = false` to capture the `302 Location` (`?f_shash=...`)
     *    or detect immediate plain-text server rejections (e.g. invalid format / rate limit).
     * 2. Fetch the redirected `?f_shash=...` result list through [multiIpRacer] for fast multi-IP racing
     *    and return [GalleryListPage.resolvedLookupUrl] so callers can paginate (`loadMore`).
     */
    suspend fun searchByImage(
        imageBytes: ByteArray,
        fileName: String = "lookup.jpg",
        useSimilarity: Boolean = true,
        coversOnly: Boolean = false,
        showExpunged: Boolean = false,
    ): GalleryListPage = withContext(Dispatchers.IO) {
        if (imageBytes.isEmpty()) throw EhException("图片内容为空")
        val mime = when {
            fileName.endsWith(".png", ignoreCase = true) -> "image/png"
            fileName.endsWith(".webp", ignoreCase = true) -> "image/webp"
            fileName.endsWith(".gif", ignoreCase = true) -> "image/gif"
            else -> "image/jpeg"
        }.toMediaType()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("sfile", fileName, imageBytes.toRequestBody(mime))
            .addFormDataPart("f_sfile", "File Search")
            .apply {
                if (useSimilarity) addFormDataPart("fs_similar", "on")
                if (coversOnly) addFormDataPart("fs_covers", "on")
                if (showExpunged) addFormDataPart("fs_exp", "on")
            }
            .build()
        val req = Request.Builder()
            .url(urlBuilder.imageLookupUrl())
            .post(multipart)
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", "${urlBuilder.baseUrl()}/")
            .build()
        val uploadClient = transport.controlClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .writeTimeout(35, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()

        var redirectUrl: String? = null
        var inlineBody: String? = null
        var inlineCt: String? = null

        awaitCall(uploadClient.newCall(req)).use { resp ->
            if (resp.isRedirect) {
                val rawLoc = resp.header("Location")?.trim().orEmpty()
                val resolved = req.url.resolve(rawLoc)
                    ?: throw EhException("以图搜本跳转地址无效，请重试")
                val shashParam = resolved.queryParameter("f_shash")
                if (shashParam != null && shashParam.isBlank()) {
                    throw EhException("服务器未能识别该图片格式，请换一张清晰的 JPG / PNG 完整原图重试")
                }
                redirectUrl = resolved.toString()
            } else if (!resp.isSuccessful) {
                throw EhHttpException(resp.code)
            } else {
                inlineBody = resp.body.string()
                inlineCt = resp.header("Content-Type")
            }
        }

        val targetResultUrl = redirectUrl
        if (targetResultUrl != null) {
            val (html, ct) = multiIpRacer.fetchControlHtmlRaced(targetResultUrl)
            EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
            return@withContext EhHtmlParser.parseGalleryList(html).copy(resolvedLookupUrl = targetResultUrl)
        }

        val body = inlineBody.orEmpty()
        EhHtmlParser.checkBlockingErrors(body, inlineCt, isExHentai = isExSite())
        val parsed = EhHtmlParser.parseGalleryList(body)
        if (parsed.items.isEmpty() && !looksLikeGalleryListHtml(body)) {
            val plainMessage = Jsoup.parse(body).text().trim().take(180)
            if (plainMessage.isNotBlank() &&
                !plainMessage.contains("No unfiltered results", ignoreCase = true) &&
                !plainMessage.contains("No hits found", ignoreCase = true)
            ) {
                throw EhException("以图搜本失败：$plainMessage")
            }
        }
        parsed
    }

    /** Fetches subsequent pagination pages (`?next=...`) of a resolved image-lookup result URL. */
    suspend fun fetchGalleryListByUrl(
        baseUrl: String,
        nextCursor: String? = null,
    ): GalleryListPage = withContext(Dispatchers.IO) {
        val parsedBase = baseUrl.toHttpUrlOrNull() ?: throw EhException("无效的列表地址")
        val targetUrl = if (!nextCursor.isNullOrBlank()) {
            parsedBase.newBuilder()
                .removeAllQueryParameters("prev")
                .setQueryParameter("next", nextCursor)
                .build()
                .toString()
        } else {
            baseUrl
        }
        val (html, ct) = multiIpRacer.fetchControlHtmlRaced(targetUrl)
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        EhHtmlParser.parseGalleryList(html).copy(resolvedLookupUrl = baseUrl)
    }

    private fun looksLikeGalleryListHtml(html: String): Boolean =
        html.contains("class=\"itg", ignoreCase = true) ||
            html.contains("id=\"searchbox\"", ignoreCase = true) ||
            html.contains("No unfiltered results", ignoreCase = true) ||
            html.contains("No hits found", ignoreCase = true)

    suspend fun fetchGalleryDetail(
        gid: Long,
        token: String,
        previewPage: Int = 0,
        forceRefresh: Boolean = false,
    ): GalleryDetail = withContext(Dispatchers.IO) {
        val cacheKey = "${transport.config.site.name}|$gid|$previewPage"
        if (!forceRefresh) {
            detailCache[cacheKey]?.let { hit ->
                if (System.currentTimeMillis() - hit.cachedAtMs <= DETAIL_CACHE_TTL_MS) {
                    return@withContext hit.detail
                }
                detailCache.remove(cacheKey, hit)
            }
        }
        val url = urlBuilder.galleryDetailUrl(gid, token, previewPage)
        val (body, contentType) = multiIpRacer.fetchControlHtmlRaced(url)
        EhHtmlParser.checkBlockingErrors(body, contentType, isExHentai = isExSite())
        val parsed = EhHtmlParser.parseGalleryDetail(body, gid, token, previewPage)
        if (detailCache.size > 64) {
            val oldest = detailCache.entries.minByOrNull { it.value.cachedAtMs }?.key
            if (oldest != null) detailCache.remove(oldest)
        }
        detailCache[cacheKey] = CachedDetail(parsed, System.currentTimeMillis())
        parsed
    }

    /**
     * Resolves a single page's H@H image URL and `nl` reload parameter.
     * Fast path: when `nl` is null and `showkey` is cached for `gid`, calls the lightweight
     * `api.php` `showpage` JSON endpoint.
     * Bootstrap / fallback / `nl` path: fetches `s/{ptoken}/{gid}-{page}` HTML (which also caches
     * a fresh `showkey` for all subsequent pages in the same gallery).
     */
    suspend fun resolvePageSource(
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        nlChain: List<String> = emptyList(),
    ): ResolvedPageSource = withContext(Dispatchers.IO) {
        val exSite = isExSite()
        if (nlChain.isEmpty()) {
            var attemptedShowpageKey: String? = null
            // Fast path: showkey already cached -> go straight to lightweight api.php `showpage` JSON
            showkeyCache[gid]?.takeIf { it.isNotBlank() }?.let { cachedKey ->
                attemptedShowpageKey = cachedKey
                try {
                    return@withContext callShowpageApi(gid, ptoken, pageIndex, cachedKey)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: EhShowkeyExpiredException) {
                    showkeyCache.remove(gid, cachedKey)
                } catch (ban: EhIpBannedException) {
                    throw ban
                } catch (quota: EhQuotaExceededException) {
                    throw quota
                } catch (rate: EhRateLimitException) {
                    throw rate
                } catch (panda: EhSadPandaException) {
                    throw panda
                } catch (_: Exception) {
                    // Do NOT retry showpage a 2nd time with the exact same key; fall through to 1 HTML fetch.
                }
            }

            // Single-flight showkey bootstrap per gallery: only run if showkey is missing/expired.
            if (showkeyCache[gid].isNullOrBlank()) {
                val lock = bootstrapLockFor(gid)
                val bootstrapped = lock.withLock {
                    val nowCached = showkeyCache[gid]
                    if (!nowCached.isNullOrBlank()) {
                        null // Another coroutine just populated showkey! Release lock & use showpage JSON!
                    } else {
                        val htmlUrl = urlBuilder.singlePageUrl(gid, ptoken, pageIndex, emptyList())
                        val (html, ct) = multiIpRacer.fetchControlHtmlRaced(htmlUrl)
                        val resolved = EhHtmlParser.parseSinglePageHtml(
                            html = html,
                            gid = gid,
                            ptoken = ptoken,
                            pageIndex = pageIndex,
                            contentType = ct,
                            isExHentai = exSite,
                        )
                        resolved.showkey?.takeIf { it.isNotBlank() }?.let { showkeyCache[gid] = it }
                        resolved
                    }
                }
                if (bootstrapped != null) return@withContext bootstrapped

                // Now showkey is newly populated by the single-flight winner -> call lightweight showpage JSON once!
                showkeyCache[gid]?.takeIf { it.isNotBlank() && it != attemptedShowpageKey }?.let { freshKey ->
                    try {
                        return@withContext callShowpageApi(gid, ptoken, pageIndex, freshKey)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (ban: EhIpBannedException) {
                        throw ban
                    } catch (quota: EhQuotaExceededException) {
                        throw quota
                    } catch (rate: EhRateLimitException) {
                        throw rate
                    } catch (panda: EhSadPandaException) {
                        throw panda
                    } catch (_: Exception) {
                        // Fall back to direct HTML fetch
                    }
                }
            }
        }

        val htmlUrl = urlBuilder.singlePageUrl(gid, ptoken, pageIndex, nlChain)
        val (html, ct) = multiIpRacer.fetchControlHtmlRaced(htmlUrl)
        val resolved = EhHtmlParser.parseSinglePageHtml(
            html = html,
            gid = gid,
            ptoken = ptoken,
            pageIndex = pageIndex,
            contentType = ct,
            isExHentai = exSite,
        )
        resolved.showkey?.takeIf { it.isNotBlank() }?.let { showkeyCache[gid] = it }
        resolved
    }

    private suspend fun callShowpageApi(
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        showkey: String,
    ): ResolvedPageSource {
        val payload = JsonObject().apply {
            addProperty("method", "showpage")
            addProperty("gid", gid)
            addProperty("page", pageIndex)
            addProperty("imgkey", ptoken)
            addProperty("showkey", showkey)
        }
        val (bodyText, ct) = executePostJson(urlBuilder.apiUrl(), payload.toString())
        val json = parseApiJsonObject(bodyText, ct, "showpage")
        val error = json.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        if (error.isNotBlank()) {
            if (error.contains("banned", ignoreCase = true)) {
                throw EhIpBannedException(error)
            }
            if (error.contains("too fast", ignoreCase = true) || error.contains("rate", ignoreCase = true)) {
                throw EhRateLimitException()
            }
            if (error.contains("showkey", ignoreCase = true) || error.contains("key", ignoreCase = true)) {
                throw EhShowkeyExpiredException(error)
            }
            throw EhException("showpage API 错误: $error")
        }
        val i3 = json.get("i3")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val i6 = json.get("i6")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val width = json.get("x")?.takeIf { !it.isJsonNull }?.asString?.toIntOrNull() ?: 0
        val height = json.get("y")?.takeIf { !it.isJsonNull }?.asString?.toIntOrNull() ?: 0
        return EhHtmlParser.parseShowpageFragments(
            i3Html = i3,
            i6Html = i6,
            width = width,
            height = height,
            gid = gid,
            ptoken = ptoken,
            pageIndex = pageIndex,
            showkey = showkey,
        )
    }

    /** Resolves gallery `token` from a single-page `/s/{ptoken}/{gid}-{page}` deep link via official `gtoken` API. */
    suspend fun fetchGalleryToken(gid: Long, ptoken: String, pageIndex: Int): String =
        withContext(Dispatchers.IO) {
            val pagelist = JsonArray().apply {
                add(JsonArray().apply {
                    add(gid)
                    add(ptoken)
                    add(pageIndex.coerceAtLeast(1))
                })
            }
            val payload = JsonObject().apply {
                addProperty("method", "gtoken")
                add("pagelist", pagelist)
            }
            val (raw, ct) = executePostJson(urlBuilder.apiUrl(), payload.toString())
            val root = parseApiJsonObject(raw, ct, "gtoken")
            val list = root.get("tokenlist")?.takeIf { it.isJsonArray }?.asJsonArray
                ?: throw EhException("未能解析单页所属画廊 Token")
            val first = list.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?: throw EhException("单页链接对应的画廊不存在")
            val err = first.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            if (err.isNotBlank()) throw EhException("单页链接解析失败：$err")
            first.get("token")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
                ?: throw EhException("单页链接未返回有效画廊 Token")
        }

    /** Batch-fetches authoritative metadata for up to 25 galleries via official `gdata` JSON API. */
    suspend fun fetchGDataBatch(entries: List<Pair<Long, String>>): List<GallerySummary> =
        withContext(Dispatchers.IO) {
            if (entries.isEmpty()) return@withContext emptyList()
            val results = mutableListOf<GallerySummary>()
            val apiUrl = urlBuilder.apiUrl()
            val isLocalMock = apiUrl.contains("127.0.0.1") || apiUrl.contains("localhost")
            val chunks = entries.chunked(25)
            chunks.forEach { chunk ->
                val (raw, ct) = gdataRateLimitMutex.withLock {
                    if (!isLocalMock) {
                        val elapsed = System.currentTimeMillis() - lastGDataCallMs.get()
                        val waitMs = GDATA_MIN_INTERVAL_MS - elapsed
                        if (waitMs > 0L) delay(waitMs)
                    }
                    val gidlist = JsonArray()
                    chunk.forEach { (gid, token) ->
                        gidlist.add(JsonArray().apply {
                            add(gid)
                            add(token)
                        })
                    }
                    val payload = JsonObject().apply {
                        addProperty("method", "gdata")
                        add("gidlist", gidlist)
                        addProperty("namespace", 1)
                    }
                    val resp = executePostJson(apiUrl, payload.toString())
                    lastGDataCallMs.set(System.currentTimeMillis())
                    resp
                }
                val root = parseApiJsonObject(raw, ct, "gdata")
                val apiError = root.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                if (apiError.isNotBlank()) {
                    if (apiError.contains("banned", ignoreCase = true)) throw EhIpBannedException(apiError)
                    if (apiError.contains("too fast", ignoreCase = true)) throw EhRateLimitException()
                    throw EhException("gdata API 错误: $apiError")
                }
                val gmetadata = root.get("gmetadata")?.takeIf { it.isJsonArray }?.asJsonArray ?: return@forEach
                for (el in gmetadata) {
                    if (!el.isJsonObject) continue
                    val obj = el.asJsonObject
                    if (obj.has("error") && !obj.get("error").isJsonNull) continue
                    val gid = obj.get("gid")?.takeIf { !it.isJsonNull }?.asLong ?: continue
                    val token = obj.get("token")?.takeIf { !it.isJsonNull }?.asString ?: continue
                    val tags = obj.get("tags")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { t ->
                        if (t.isJsonNull) return@mapNotNull null
                        val str = t.asString
                        val colon = str.indexOf(':')
                        if (colon > 0) GalleryTag(str.substring(0, colon), str.substring(colon + 1))
                        else GalleryTag("", str)
                    }.orEmpty()
                    results += GallerySummary(
                        gid = gid,
                        token = token,
                        title = org.jsoup.parser.Parser.unescapeEntities(
                            obj.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                            false,
                        ),
                        titleJpn = org.jsoup.parser.Parser.unescapeEntities(
                            obj.get("title_jpn")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                            false,
                        ),
                        category = EhCategory.fromLabel(
                            obj.get("category")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                        ),
                        coverUrl = obj.get("thumb")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                        uploader = org.jsoup.parser.Parser.unescapeEntities(
                            obj.get("uploader")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                            false,
                        ),
                        posted = obj.get("posted")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                        rating = obj.get("rating")?.takeIf { !it.isJsonNull }?.asString?.toFloatOrNull() ?: 0f,
                        pages = obj.get("filecount")?.takeIf { !it.isJsonNull }?.asString?.toIntOrNull() ?: 0,
                        language = tags.firstOrNull { it.namespace == "language" && it.name != "translated" }?.name.orEmpty(),
                        tags = tags,
                    )
                }
            }
            results
        }

    suspend fun fetchImageLimits(): ImageLimits? = withContext(Dispatchers.IO) {
        val (html, contentType) = executeGet(urlBuilder.homeUrl())
        EhHtmlParser.checkBlockingErrors(html, contentType, isExHentai = isExSite())
        EhHtmlParser.parseImageLimits(html)
    }

    /**
     * Direct proxy-free login via official E-Hentai Forums endpoint over SNI-less Channel A.
     * - Automatically captures `ipb_member_id` & `ipb_pass_hash` into `EhCookieJar`.
     * - If E-Hentai requests a CAPTCHA / anti-bot challenge, NEVER bypasses it — reports cleanly
     *   so the user can use Cookie login or complete verification visibly in WebView.
     * - After successful login, probes `exhentai.org` once to auto-capture `igneous` if unlocked.
     */
    suspend fun loginWithCredentials(
        username: String,
        password: String,
    ): EhLoginResult = withContext(Dispatchers.IO) {
        val user = username.trim()
        if (user.isBlank() || password.isBlank()) {
            return@withContext EhLoginResult(false, transport.cookieJar.authCookie, false, "请输入用户名和密码")
        }
        val prevCookie = transport.cookieJar.authCookie
        try {
            transport.cookieJar.clearAuth()
            val formBody = FormBody.Builder()
                .add("referer", "https://forums.e-hentai.org/index.php?")
                .add("b", "d")
                .add("bt", "1-1")
                .add("UserName", user)
                .add("PassWord", password)
                .add("CookieDate", "1")
                .add("Privacy", "1")
                .build()
            val req = Request.Builder()
                .url("https://forums.e-hentai.org/index.php?act=Login&CODE=01")
                .post(formBody)
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .header("Referer", "https://forums.e-hentai.org/index.php?act=Login&CODE=00")
                .header("Origin", "https://forums.e-hentai.org")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()
            val html = awaitCall(transport.controlClient.newCall(req)).use { resp ->
                resp.body.string()
            }
            val captured = transport.cookieJar.authCookie
            val loggedOk = captured.memberId.isNotBlank() &&
                captured.memberId != "0" &&
                captured.passHash.isNotBlank()
            if (loggedOk) {
                // Touch e-hentai.org & exhentai.org once to establish session & auto-capture igneous if eligible
                val enriched = probeExHentaiAccess()
                clearShowkeyCache()
                val msg = if (enriched.hasExAccess) {
                    "登录成功！已获取表站 + 里站 (ExHentai) 权限，并自动启用官方源站兜底"
                } else {
                    "表站登录成功 (ID: ${enriched.memberId})！已自动启用官方源站直出兜底"
                }
                return@withContext EhLoginResult(true, enriched, false, msg)
            }

            // Login did not issue valid auth cookies -> restore previous cookie & inspect reason cleanly
            transport.cookieJar.updateAuthCookie(prevCookie)
            val lower = html.lowercase()
            val hasCaptcha = lower.contains("captcha") ||
                lower.contains("turnstile") ||
                lower.contains("cf-challenge") ||
                lower.contains("verify you are human")
            if (hasCaptcha) {
                return@withContext EhLoginResult(
                    success = false,
                    cookie = prevCookie,
                    needsWebVerification = true,
                    message = "E 站触发人机/图形验证，请切换到「Cookie 登录」或「官方网页登录」手动完成验证",
                )
            }
            val errorText = runCatching {
                val doc = Jsoup.parse(html)
                doc.selectFirst(".postcolor, .errorwrap p, .borderwrap .row1")?.text()?.trim()
            }.getOrNull().orEmpty()
            EhLoginResult(
                success = false,
                cookie = prevCookie,
                needsWebVerification = false,
                message = errorText.ifBlank { "登录未成功：请检查账号密码，或改用「Cookie 登录」/「官方网页登录」" },
            )
        } catch (ce: CancellationException) {
            transport.cookieJar.updateAuthCookie(prevCookie)
            throw ce
        } catch (e: Exception) {
            transport.cookieJar.updateAuthCookie(prevCookie)
            EhLoginResult(
                success = false,
                cookie = prevCookie,
                needsWebVerification = false,
                message = "登录请求失败：${e.message ?: e::class.java.simpleName}",
            )
        }
    }

    /**
     * Probes `e-hentai.org` and `exhentai.org` via SNI-less Channel A so accounts with ExHentai
     * privileges automatically receive/refresh their `igneous` cookie and detect expired Sad Panda sessions!
     */
    suspend fun probeExHentaiAccess(): EhAuthCookie = withContext(Dispatchers.IO) {
        val current = transport.cookieJar.authCookie
        if (!current.isLoggedIn) return@withContext current
        runCatching {
            val reqEh = Request.Builder()
                .url("https://e-hentai.org/")
                .get()
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .build()
            awaitCall(transport.controlClient.newCall(reqEh)).close()
        }
        val initialIgneous = current.igneous
        // Tri-state: 1 = OK, 0 = Sad Panda / explicit rejection, -1 = transient network error (never wipe valid igneous!)
        suspend fun probeExOnce(): Int {
            return try {
                val reqEx = Request.Builder()
                    .url("https://exhentai.org/")
                    .get()
                    .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                    .build()
                awaitCall(transport.controlClient.newCall(reqEx)).use { resp ->
                    if (resp.code == 429 || resp.code >= 500) return@use -1
                    val ct = resp.header("Content-Type").orEmpty()
                    if (ct.startsWith("image/", ignoreCase = true)) return@use 0
                    val body = resp.body.string()
                    if (body.contains("You are opening pages too fast", ignoreCase = true)) return@use -1
                    val looksLikeRealExPage = resp.isSuccessful &&
                        !body.contains("Sad Panda", ignoreCase = true) &&
                        !body.contains("ipb_login_form", ignoreCase = true) &&
                        (body.contains("id=\"nb\"") || body.contains("class=\"itg") || body.contains("favorites.php"))
                    if (looksLikeRealExPage) 1 else 0
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                -1
            }
        }

        val exStatus = probeExOnce()
        var updated = transport.cookieJar.authCookie
        // Use initialIgneous (not updated.igneous), because EhCookieJar may have just stripped `igneous=mystery`!
        if (exStatus == 0 && (initialIgneous.isNotBlank() || updated.igneous.isNotBlank())) {
            val staleIgneous = updated.igneous.ifBlank { initialIgneous }
            transport.cookieJar.updateAuthCookie(updated.copy(igneous = ""))
            val retriedStatus = probeExOnce()
            updated = transport.cookieJar.authCookie
            if (retriedStatus == -1 && updated.igneous.isBlank()) {
                updated = updated.copy(igneous = staleIgneous)
                transport.cookieJar.updateAuthCookie(updated)
            } else if (retriedStatus == 0 && updated.igneous.isNotBlank()) {
                updated = updated.copy(igneous = "")
                transport.cookieJar.updateAuthCookie(updated)
            }
        }
        if (updated.igneous.equals("mystery", ignoreCase = true) ||
            updated.igneous.equals("expired", ignoreCase = true)
        ) {
            val cleaned = updated.copy(igneous = "")
            transport.cookieJar.updateAuthCookie(cleaned)
            return@withContext cleaned
        }
        updated
    }

    /** Verifies on E-Hentai `home.php` whether the current cookies actually represent a valid logged-in session. */
    suspend fun verifyLoggedInSession(): Pair<Boolean, ImageLimits?> = withContext(Dispatchers.IO) {
        if (!transport.cookieJar.authCookie.isLoggedIn) return@withContext (false to null)
        val (html, ct) = executeGet(urlBuilder.homeUrl())
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        val isLoginForm = html.contains("ipb_login_form", ignoreCase = true) ||
            html.contains("This page requires you to log on", ignoreCase = true)
        if (isLoginForm) return@withContext (false to null)
        val limits = EhHtmlParser.parseImageLimits(html)
        val valid = limits != null || html.contains("Image Limits", ignoreCase = true) || html.contains("Overview", ignoreCase = true)
        valid to limits
    }

    suspend fun probeControlPlane(targetSite: EhSite = transport.config.site): ControlPlaneProbeResult =
        withContext(Dispatchers.IO) {
            val started = System.nanoTime()
            var httpCode: Int? = null
            try {
                val base = transport.config.baseUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
                    ?: targetSite.baseUrl
                val probeUrl = "$base/?inline_set=dm_e"
                val req = Request.Builder()
                    .url(probeUrl)
                    .get()
                    .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .build()
                awaitCall(transport.controlClient.newCall(req)).use { resp ->
                    httpCode = resp.code
                    val ct = resp.header("Content-Type")
                    val body = resp.body.string()
                    val elapsedMs = (System.nanoTime() - started) / 1_000_000L
                    if (!resp.isSuccessful) {
                        return@withContext ControlPlaneProbeResult(
                            site = targetSite,
                            reachable = false,
                            latencyMs = elapsedMs,
                            httpCode = httpCode,
                            error = "HTTP ${resp.code}",
                        )
                    }
                    EhHtmlParser.checkBlockingErrors(body, ct, isExHentai = targetSite == EhSite.EX_HENTAI)
                    val parsed = EhHtmlParser.parseGalleryList(body)
                    ControlPlaneProbeResult(
                        site = targetSite,
                        reachable = true,
                        latencyMs = elapsedMs,
                        httpCode = httpCode,
                        galleryCountParsed = parsed.items.size,
                    )
                }
            } catch (sad: EhSadPandaException) {
                ControlPlaneProbeResult(
                    site = targetSite,
                    reachable = false,
                    latencyMs = (System.nanoTime() - started) / 1_000_000L,
                    httpCode = httpCode,
                    sadPanda = true,
                    error = sad.message.orEmpty(),
                )
            } catch (ban: EhIpBannedException) {
                ControlPlaneProbeResult(
                    site = targetSite,
                    reachable = false,
                    latencyMs = (System.nanoTime() - started) / 1_000_000L,
                    httpCode = httpCode,
                    ipBanned = true,
                    error = ban.message.orEmpty(),
                )
            } catch (err: Throwable) {
                ControlPlaneProbeResult(
                    site = targetSite,
                    reachable = false,
                    latencyMs = (System.nanoTime() - started) / 1_000_000L,
                    httpCode = httpCode,
                    error = err.message ?: err::class.java.simpleName,
                )
            }
        }

    /**
     * Downloads a cover or sprite sheet image:
     * - `ehgt.org` covers use 3-IP sharding + 550ms cross-IP hedged racing (zero Image Limits cost).
     * - Official 3-part `*.hath.network` sprite CDNs (e.g. `zurswtyclg.hath.network` in NL) are
     *   NEVER blacklisted and receive a generous 12s timeout + clean single retry!
     * - 4-part volunteer H@H thumbnail hosts still check `hathHealth` for fast failover.
     */
    suspend fun fetchCoverBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val host = url.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        if (EhBuiltinHosts.isOfficialSpriteHathCdn(host)) {
            val bytes = multiIpRacer.fetchOfficialSpriteHathRaced(url, referer = urlBuilder.baseUrl() + "/")
            if (bytes.size <= 64) throw EhException("雪碧图响应为空 (${bytes.size}B)")
            return@withContext bytes
        }
        if (EhBuiltinHosts.isHathHost(host)) {
            if (transport.hathHealth.isCooledDown(url)) {
                throw EhException("雪碧图命中已拉黑 H@H 集群，触发快速换源 ($host)")
            }
            val spriteClient = transport.hathClient.newBuilder()
                .connectTimeout(2_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
                .callTimeout(6_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .header("Accept", "image/webp,image/*,*/*;q=0.8")
                .header("Referer", urlBuilder.baseUrl() + "/")
                .build()
            return@withContext try {
                awaitCall(spriteClient.newCall(req)).use { resp ->
                    if (!resp.isSuccessful) throw EhHttpException(resp.code)
                    resp.body.bytes()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                transport.hathHealth.recordFailure(url)
                throw e
            }
        }
        multiIpRacer.fetchEhgtCoverRaced(url, referer = urlBuilder.baseUrl() + "/")
    }

    /**
     * Streams original full-resolution fallback image directly to [destFile] over Channel A
     * (zero 30MB JVM ByteArray heap spike). Inspects `text/html` rejections & 509 redirects so
     * 0-GP accounts cleanly detect `EhOriginGpRequiredException` and cancellations abort sockets immediately.
     */
    suspend fun fetchOriginImageToFile(
        originUrl: String,
        referer: String,
        destFile: File,
    ): Long = withContext(Dispatchers.IO) {
        val originClient = transport.controlClient.newBuilder()
            .connectTimeout(8_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(20_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
            .callTimeout(35_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val req = Request.Builder()
            .url(originUrl)
            .get()
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Accept", "image/webp,image/*,*/*;q=0.8")
            .header("Referer", referer)
            .build()
        val call = originClient.newCall(req)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            awaitCall(call).use { resp ->
                if (resp.code == 509) throw EhQuotaExceededException()
                val finalPath = resp.request.url.encodedPath.lowercase()
                if (finalPath.endsWith("/509.gif") || finalPath.endsWith("/509s.gif")) {
                    throw EhQuotaExceededException()
                }
                if (!resp.isSuccessful) throw EhHttpException(resp.code)
                val ct = resp.header("Content-Type").orEmpty()
                if (ct.isNotBlank() && !ct.startsWith("image/", ignoreCase = true) && !ct.contains("octet-stream", ignoreCase = true)) {
                    val snippet = runCatching { resp.body.string().take(2048) }.getOrDefault("")
                    EhHtmlParser.checkBlockingErrors(snippet, ct, isExHentai = isExSite())
                    val plain = runCatching { Jsoup.parse(snippet).text().trim() }.getOrDefault(snippet).take(160)
                    val lower = plain.lowercase()
                    if (lower.contains("gp") || lower.contains("peak hours") || lower.contains("original files") || lower.contains("hath perk")) {
                        throw EhOriginGpRequiredException("高峰期/旧本原图需要 GP，免费账号已自动熔断原图兜底")
                    }
                    throw EhException(if (plain.isNotBlank()) "源站原图拒绝：$plain" else "源站原图返回非图片 ($ct)")
                }
                val expectedLen = resp.body.contentLength()
                if (expectedLen > MAX_ORIGIN_IMAGE_BYTES) {
                    throw EhException("源站原图过大 (${expectedLen / (1024 * 1024)}MB > 50MB)")
                }
                var total = 0L
                val buf = ByteArray(16 * 1024)
                val headSniff = ByteArray(64)
                var headLen = 0
                FileOutputStream(destFile).use { out ->
                    resp.body.byteStream().use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n == 0) continue
                            if (headLen < headSniff.size) {
                                val copy = minOf(n, headSniff.size - headLen)
                                System.arraycopy(buf, 0, headSniff, headLen, copy)
                                headLen += copy
                            }
                            total += n
                            if (total > MAX_ORIGIN_IMAGE_BYTES) {
                                throw EhException("源站原图超过 50MB 安全上限")
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (total <= 64L) {
                    destFile.delete()
                    throw EhException("源站原图为空")
                }
                if (expectedLen > 0L && total < expectedLen) {
                    destFile.delete()
                    throw IOException("源站原图下载不完整 ($total/$expectedLen B)")
                }
                val headStr = String(headSniff, 0, headLen, Charsets.ISO_8859_1).trimStart().lowercase()
                if (headStr.startsWith("<!doctype") || headStr.startsWith("<html") || headStr.startsWith("<?xml")) {
                    destFile.delete()
                    throw EhException("源站原图返回网页而非图片")
                }
                total
            }
        } catch (t: Throwable) {
            destFile.delete()
            throw t
        } finally {
            cancelHandle?.dispose()
        }
    }

    /** Backwards-compatible helper backed by streaming file download. */
    suspend fun fetchOriginImageBytes(originUrl: String, referer: String): ByteArray = withContext(Dispatchers.IO) {
        val tmp = File.createTempFile("eh_origin_", ".tmp")
        try {
            fetchOriginImageToFile(originUrl, referer, tmp)
            tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }

    private data class ParsedUconfigHath(
        val policy: EhHathPolicy,
        val fieldName: String,
        val valueByPolicy: Map<EhHathPolicy, String>,
        val settingsForm: org.jsoup.nodes.Element,
    )

    private data class ParsedUconfigResample(
        val size: EhImageResampleSize,
        val fieldName: String,
        val valueBySize: Map<EhImageResampleSize, String>,
        val settingsForm: org.jsoup.nodes.Element,
    )

    /** Reads both official H@H delivery policy and Image Resample Size (`xr`) in a single `uconfig.php` GET. */
    suspend fun fetchAccountImageConfig(): EhAccountImageConfig = withContext(Dispatchers.IO) {
        if (!transport.cookieJar.authCookie.isLoggedIn) {
            throw EhException("请先登录 E-Hentai 账号后再读取官方图片策略")
        }
        val (html, ct) = executeGet(urlBuilder.uconfigUrl())
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        val hath = parseUconfigHathPolicy(html).policy
        val resample = runCatching { parseUconfigResampleSize(html).size }.getOrDefault(EhImageResampleSize.AUTO)
        EhAccountImageConfig(hathPolicy = hath, resampleSize = resample)
    }

    /**
     * Reads the logged-in user's official E-Hentai H@H delivery policy from `uconfig.php`
     * (Image Load Settings -> Load Images Through The H@H Network).
     */
    suspend fun fetchAccountHathPolicy(): EhHathPolicy = fetchAccountImageConfig().hathPolicy

    /**
     * Updates the logged-in user's official E-Hentai Image Size (`xr`) resampling setting via `uconfig.php`,
     * faithfully preserving every other form field and persisting `Set-Cookie: uconfig`.
     */
    suspend fun updateAccountResampleSize(size: EhImageResampleSize): EhImageResampleSize = withContext(Dispatchers.IO) {
        if (!transport.cookieJar.authCookie.isLoggedIn) {
            throw EhException("请先登录 E-Hentai 账号后再修改官方重采样分辨率")
        }
        val uconfigUrl = urlBuilder.uconfigUrl()
        val (html, ct) = executeGet(uconfigUrl)
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        val parsed = parseUconfigResampleSize(html)
        val targetValue = parsed.valueBySize[size]
            ?: throw EhException("E 站当前设置页未提供「${size.displayName}」选项 (field=${parsed.fieldName})")
        val responseHtml = submitUconfigRadioChange(
            uconfigUrl = uconfigUrl,
            form = parsed.settingsForm,
            fieldName = parsed.fieldName,
            targetValue = targetValue,
        )
        clearShowkeyCache()
        val verified = runCatching { parseUconfigResampleSize(responseHtml).size }
            .getOrElse {
                val (freshHtml, freshCt) = executeGet(uconfigUrl)
                EhHtmlParser.checkBlockingErrors(freshHtml, freshCt, isExHentai = isExSite())
                parseUconfigResampleSize(freshHtml).size
            }
        if (verified != size) {
            throw EhException("提交后 E 站仍返回「${verified.displayName}」(field=${parsed.fieldName}, sent=$targetValue)")
        }
        verified
    }

    /**
     * Atomically updates both H@H policy (`uh`) and Image Resample Size (`xr`) in a single
     * `uconfig.php` GET + POST round-trip (halving control-plane requests!).
     */
    suspend fun updateAccountHathAndResampleSize(
        policy: EhHathPolicy,
        size: EhImageResampleSize,
    ): EhAccountImageConfig = withContext(Dispatchers.IO) {
        if (!transport.cookieJar.authCookie.isLoggedIn) {
            throw EhException("请先登录 E-Hentai 账号后再修改官方画质与 H@H 策略")
        }
        val uconfigUrl = urlBuilder.uconfigUrl()
        val (html, ct) = executeGet(uconfigUrl)
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        val parsedHath = parseUconfigHathPolicy(html)
        val parsedSize = parseUconfigResampleSize(html)
        val hathVal = parsedHath.valueByPolicy[policy]
            ?: throw EhException("E 站当前设置页未提供「${policy.displayName}」选项")
        val sizeVal = parsedSize.valueBySize[size]
            ?: throw EhException("E 站当前设置页未提供「${size.displayName}」选项")
        val responseHtml = submitUconfigRadioChanges(
            uconfigUrl = uconfigUrl,
            form = parsedHath.settingsForm,
            overrides = mapOf(
                parsedHath.fieldName to hathVal,
                parsedSize.fieldName to sizeVal,
            ),
        )
        clearShowkeyCache()
        val verifiedHath = runCatching { parseUconfigHathPolicy(responseHtml).policy }.getOrDefault(policy)
        val verifiedSize = runCatching { parseUconfigResampleSize(responseHtml).size }.getOrDefault(size)
        EhAccountImageConfig(hathPolicy = verifiedHath, resampleSize = verifiedSize)
    }

    private suspend fun submitUconfigRadioChange(
        uconfigUrl: String,
        form: org.jsoup.nodes.Element,
        fieldName: String,
        targetValue: String,
    ): String = submitUconfigRadioChanges(uconfigUrl, form, mapOf(fieldName to targetValue))

    private suspend fun submitUconfigRadioChanges(
        uconfigUrl: String,
        form: org.jsoup.nodes.Element,
        overrides: Map<String, String>,
    ): String {
        val formBuilder = FormBody.Builder()
        val writtenTargets = HashSet<String>()
        for (input in form.select("input")) {
            if (input.hasAttr("disabled")) continue
            val name = input.attr("name").trim()
            if (name.isBlank()) continue
            val type = input.attr("type").lowercase()
            when (type) {
                "radio" -> {
                    val overrideVal = overrides[name]
                    if (overrideVal != null) {
                        if (writtenTargets.add(name)) {
                            formBuilder.add(name, overrideVal)
                        }
                    } else if (input.hasAttr("checked")) {
                        formBuilder.add(name, input.attr("value"))
                    }
                }
                "checkbox" -> {
                    if (input.hasAttr("checked")) {
                        formBuilder.add(name, input.attr("value").ifBlank { "on" })
                    }
                }
                "submit", "button", "reset", "file", "image" -> Unit
                else -> formBuilder.add(name, input.attr("value"))
            }
        }
        for (select in form.select("select")) {
            if (select.hasAttr("disabled")) continue
            val name = select.attr("name").trim()
            if (name.isBlank()) continue
            val selected = select.selectFirst("option[selected]") ?: select.selectFirst("option")
            if (selected != null) {
                formBuilder.add(name, selected.attr("value"))
            }
        }
        for (textarea in form.select("textarea")) {
            if (textarea.hasAttr("disabled")) continue
            val name = textarea.attr("name").trim()
            if (name.isBlank()) continue
            formBuilder.add(name, textarea.text())
        }
        for ((name, value) in overrides) {
            if (name !in writtenTargets) {
                formBuilder.add(name, value)
            }
        }
        val submitBtn = form.selectFirst("input[type=submit][name=apply], input[type=submit][value~=^(?i)apply], input[type=submit][name]")
        val submitName = submitBtn?.attr("name")?.trim().orEmpty().ifBlank { "apply" }
        val submitVal = submitBtn?.attr("value")?.trim().orEmpty().ifBlank { "Apply" }
        formBuilder.add(submitName, submitVal)

        val actionAttr = form.attr("action").trim()
        val postUrl = when {
            actionAttr.startsWith("http://") || actionAttr.startsWith("https://") -> actionAttr
            actionAttr.startsWith("/") -> "${urlBuilder.baseUrl()}$actionAttr"
            actionAttr.isNotBlank() -> "${urlBuilder.baseUrl()}/$actionAttr"
            else -> uconfigUrl
        }

        val req = Request.Builder()
            .url(postUrl)
            .post(formBuilder.build())
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", uconfigUrl)
            .build()
        return awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string()
        }
    }

    private fun parseUconfigResampleSize(html: String): ParsedUconfigResample {
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("form[name=ipb_login_form], input[name=UserName]") != null) {
            throw EhException("登录态已失效，E 站跳转到了登录页，请先重新登录账号")
        }

        fun labelForRadio(radio: org.jsoup.nodes.Element): String {
            val id = radio.attr("id").trim()
            val byFor: String? = if (id.isNotBlank()) {
                doc.select("label[for]").firstOrNull { it.attr("for") == id }?.text()
            } else null
            val byParentLabel: String? = radio.parents().firstOrNull { it.tagName().equals("label", true) }?.text()
            val nextEl: org.jsoup.nodes.Element? = radio.nextElementSibling()
            val byNextSibling: String? = nextEl?.takeIf { it.tagName() == "label" || it.tagName() == "span" }?.text()
            return (byFor ?: byParentLabel ?: byNextSibling ?: radio.parent()?.text()).orEmpty().trim().lowercase()
        }

        val groups = LinkedHashMap<String, MutableList<org.jsoup.nodes.Element>>()
        for (radio in doc.select("input[type=radio][name]")) {
            val name = radio.attr("name").trim()
            if (name.isNotBlank()) {
                groups.computeIfAbsent(name) { mutableListOf() }.add(radio)
            }
        }

        val matchedEntry = groups.entries.firstOrNull { (name, _) -> name.equals("xr", ignoreCase = true) }
            ?: groups.entries.firstOrNull { (_, list) ->
                val combined = list.joinToString(" | ") { labelForRadio(it) }
                combined.contains("1280") && combined.contains("780")
            }
            ?: throw EhException("未在 uconfig.php 中找到 Image Size 重采样设置项")

        val (fieldName, radios) = matchedEntry
        val form: org.jsoup.nodes.Element = radios.first().parents().firstOrNull { it.tagName().equals("form", true) }
            ?: doc.selectFirst("form#uconfig, form[action*=uconfig], form")
            ?: throw EhException("未能定位 uconfig.php 设置表单")

        val valueBySize = LinkedHashMap<EhImageResampleSize, String>()
        var checkedSize: EhImageResampleSize? = null
        for (radio in radios) {
            val value = radio.attr("value").trim()
            val labelText = labelForRadio(radio)
            val mapped = when {
                value.equals("a", ignoreCase = true) || labelText.contains("auto") -> EhImageResampleSize.AUTO
                value == "780" || labelText.contains("780") -> EhImageResampleSize.PX_780
                value == "980" || labelText.contains("980") -> EhImageResampleSize.PX_980
                value == "1280" || labelText.contains("1280") -> EhImageResampleSize.PX_1280
                value == "1600" || labelText.contains("1600") -> EhImageResampleSize.PX_1600
                value == "2400" || labelText.contains("2400") -> EhImageResampleSize.PX_2400
                else -> null
            } ?: continue
            valueBySize[mapped] = value
            if (radio.hasAttr("checked")) checkedSize = mapped
        }
        return ParsedUconfigResample(
            size = checkedSize ?: EhImageResampleSize.AUTO,
            fieldName = fieldName,
            valueBySize = valueBySize,
            settingsForm = form,
        )
    }

    /**
     * Updates the logged-in user's official E-Hentai H@H delivery policy via `uconfig.php`:
     * - Dynamically discovers the exact H@H radio group `name` & option `value`s by label text
     *   (works regardless of whether E-Hentai names the input `uh`, `lh`, or `load_through_hath`).
     * - Walks up from that radio group to its enclosing `<form>` so it NEVER submits the top
     *   Profile Selector form by mistake!
     * - Faithfully preserves every other account setting in the form and persists `Set-Cookie: uconfig`.
     */
    suspend fun updateAccountHathPolicy(policy: EhHathPolicy): EhHathPolicy = withContext(Dispatchers.IO) {
        if (!transport.cookieJar.authCookie.isLoggedIn) {
            throw EhException("请先登录 E-Hentai 账号后再切换官方 H@H 策略")
        }
        val uconfigUrl = urlBuilder.uconfigUrl()
        val (html, ct) = executeGet(uconfigUrl)
        EhHtmlParser.checkBlockingErrors(html, ct, isExHentai = isExSite())
        val parsed = parseUconfigHathPolicy(html)
        val form = parsed.settingsForm
        val fieldName = parsed.fieldName
        val targetValue = parsed.valueByPolicy[policy]
            ?: throw EhException("E 站当前设置页未提供「${policy.displayName}」选项 (field=$fieldName, options=${parsed.valueByPolicy})")

        val formBuilder = FormBody.Builder()
        var wroteTargetRadio = false
        for (input in form.select("input")) {
            if (input.hasAttr("disabled")) continue
            val name = input.attr("name").trim()
            if (name.isBlank()) continue
            val type = input.attr("type").lowercase()
            when (type) {
                "radio" -> {
                    if (name == fieldName) {
                        if (!wroteTargetRadio) {
                            formBuilder.add(fieldName, targetValue)
                            wroteTargetRadio = true
                        }
                    } else if (input.hasAttr("checked")) {
                        formBuilder.add(name, input.attr("value"))
                    }
                }
                "checkbox" -> {
                    if (input.hasAttr("checked")) {
                        formBuilder.add(name, input.attr("value").ifBlank { "on" })
                    }
                }
                "submit", "button", "reset", "file", "image" -> Unit
                else -> formBuilder.add(name, input.attr("value"))
            }
        }
        for (select in form.select("select")) {
            if (select.hasAttr("disabled")) continue
            val name = select.attr("name").trim()
            if (name.isBlank()) continue
            val selected = select.selectFirst("option[selected]") ?: select.selectFirst("option")
            if (selected != null) {
                formBuilder.add(name, selected.attr("value"))
            }
        }
        for (textarea in form.select("textarea")) {
            if (textarea.hasAttr("disabled")) continue
            val name = textarea.attr("name").trim()
            if (name.isBlank()) continue
            formBuilder.add(name, textarea.text())
        }
        if (!wroteTargetRadio) {
            formBuilder.add(fieldName, targetValue)
        }
        // Discover actual submit button name/value from the settings form (usually `apply=Apply`)
        val submitBtn = form.selectFirst("input[type=submit][name=apply], input[type=submit][value~=^(?i)apply], input[type=submit][name]")
        val submitName = submitBtn?.attr("name")?.trim().orEmpty().ifBlank { "apply" }
        val submitVal = submitBtn?.attr("value")?.trim().orEmpty().ifBlank { "Apply" }
        formBuilder.add(submitName, submitVal)

        val actionAttr = form.attr("action").trim()
        val postUrl = when {
            actionAttr.startsWith("http://") || actionAttr.startsWith("https://") -> actionAttr
            actionAttr.startsWith("/") -> "${urlBuilder.baseUrl()}$actionAttr"
            actionAttr.isNotBlank() -> "${urlBuilder.baseUrl()}/$actionAttr"
            else -> uconfigUrl
        }

        val req = Request.Builder()
            .url(postUrl)
            .post(formBuilder.build())
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Referer", uconfigUrl)
            .build()
        val responseHtml = awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string()
        }
        clearShowkeyCache()
        val verified = runCatching { parseUconfigHathPolicy(responseHtml).policy }
            .getOrElse {
                val (freshHtml, freshCt) = executeGet(uconfigUrl)
                EhHtmlParser.checkBlockingErrors(freshHtml, freshCt, isExHentai = isExSite())
                parseUconfigHathPolicy(freshHtml).policy
            }
        if (verified != policy) {
            throw EhException("提交后 E 站仍返回「${verified.displayName}」(field=$fieldName, sent=$targetValue)，请检查账号权限或稍后重试")
        }
        verified
    }

    private fun parseUconfigHathPolicy(html: String): ParsedUconfigHath {
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("form[name=ipb_login_form], input[name=UserName]") != null) {
            throw EhException("登录态已失效，E 站跳转到了登录页，请先重新登录账号")
        }

        fun labelForRadio(radio: org.jsoup.nodes.Element): String {
            val id = radio.attr("id").trim()
            val byFor: String? = if (id.isNotBlank()) {
                doc.select("label[for]").firstOrNull { it.attr("for") == id }?.text()
            } else null
            val byParentLabel: String? = radio.parents().firstOrNull { it.tagName().equals("label", true) }?.text()
            val nextEl: org.jsoup.nodes.Element? = radio.nextElementSibling()
            val byNextSibling: String? = nextEl?.takeIf { it.tagName() == "label" || it.tagName() == "span" }?.text()
            return (byFor ?: byParentLabel ?: byNextSibling ?: radio.parent()?.text()).orEmpty().trim().lowercase()
        }

        // Group all radio inputs on uconfig.php by their form field `name`
        val groups = LinkedHashMap<String, MutableList<org.jsoup.nodes.Element>>()
        for (radio in doc.select("input[type=radio][name]")) {
            val name = radio.attr("name").trim()
            if (name.isNotBlank()) {
                groups.computeIfAbsent(name) { mutableListOf() }.add(radio)
            }
        }

        // Primary match: find the exact radio group whose option labels contain "default port" or "any client"
        var matchedEntry = groups.entries.firstOrNull { (_, list) ->
            val combined = list.joinToString(" | ") { labelForRadio(it) }
            combined.contains("default port") || (combined.contains("any client") && list.size >= 2)
        }
        // Fallback match by known field names (`uh`, `lh`, `load_through_hath`)
        if (matchedEntry == null) {
            matchedEntry = groups.entries.firstOrNull { (name, _) ->
                name.equals("uh", ignoreCase = true) ||
                    name.equals("lh", ignoreCase = true) ||
                    name.equals("load_through_hath", ignoreCase = true)
            }
        }
        if (matchedEntry == null || matchedEntry.value.isEmpty()) {
            throw EhException("未在 uconfig.php 中找到 H@H 网络设置项（可能登录态无效或页面结构变更）")
        }

        val (fieldName, radios) = matchedEntry
        val form: org.jsoup.nodes.Element = radios.first().parents().firstOrNull { it.tagName().equals("form", true) }
            ?: doc.selectFirst("form#uconfig, form[action*=uconfig], form")
            ?: throw EhException("未能定位 uconfig.php 设置表单")

        val valueByPolicy = LinkedHashMap<EhHathPolicy, String>()
        var checkedPolicy: EhHathPolicy? = null
        for ((idx, radio) in radios.withIndex()) {
            val value = radio.attr("value").trim()
            val labelText = labelForRadio(radio)
            val mapped = when {
                labelText.contains("default port") -> EhHathPolicy.DEFAULT_PORT_ONLY
                labelText.contains("any client") -> EhHathPolicy.ANY_CLIENT
                labelText.contains("modern browser") ||
                    labelText.startsWith("no") ||
                    labelText.contains("disable") ||
                    labelText.contains("do not") -> EhHathPolicy.DISABLED
                value == "1" || value.equals("p", ignoreCase = true) -> EhHathPolicy.DEFAULT_PORT_ONLY
                value == "2" || value.equals("n", ignoreCase = true) -> EhHathPolicy.DISABLED
                value == "0" || value.equals("y", ignoreCase = true) -> EhHathPolicy.ANY_CLIENT
                idx == 1 -> EhHathPolicy.DEFAULT_PORT_ONLY
                idx >= 2 -> EhHathPolicy.DISABLED
                else -> EhHathPolicy.ANY_CLIENT
            }
            valueByPolicy[mapped] = value
            if (radio.hasAttr("checked")) {
                checkedPolicy = mapped
            }
        }
        return ParsedUconfigHath(
            policy = checkedPolicy ?: EhHathPolicy.ANY_CLIENT,
            fieldName = fieldName,
            valueByPolicy = valueByPolicy,
            settingsForm = form,
        )
    }

    private suspend fun executeGet(url: String): Pair<String, String?> {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .build()
        awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            return resp.body.string() to resp.header("Content-Type")
        }
    }

    private suspend fun executePostJson(url: String, jsonBody: String): Pair<String, String?> {
        val req = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
            .header("Accept", "application/json")
            .build()
        awaitCall(transport.controlClient.newCall(req)).use { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            return resp.body.string() to resp.header("Content-Type")
        }
    }

    private fun parseApiJsonObject(raw: String, contentType: String?, actionName: String): JsonObject {
        val trimmed = raw.trimStart()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            EhHtmlParser.checkBlockingErrors(raw, contentType, isExHentai = isExSite())
            throw EhException("${actionName}接口返回非 JSON 响应：${trimmed.take(120)}")
        }
        return try {
            gson.fromJson(trimmed, JsonObject::class.java)
                ?: throw EhException("${actionName}响应为空")
        } catch (e: EhException) {
            throw e
        } catch (e: Exception) {
            EhHtmlParser.checkBlockingErrors(raw, contentType, isExHentai = isExSite())
            throw EhException("${actionName} JSON 解析失败：${e.message}", e)
        }
    }

    private suspend fun awaitCall(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response) { _, _, _ ->
                        runCatching { response.close() }
                    }
                } else {
                    response.close()
                }
            }
        })
    }

    private companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DETAIL_CACHE_TTL_MS = 3L * 60L * 1_000L
        private const val MAX_ORIGIN_IMAGE_BYTES = 50L * 1024L * 1024L
        private const val GDATA_MIN_INTERVAL_MS = 4_000L
    }
}
