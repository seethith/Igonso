package com.igonso.app.data.store

import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GalleryComment
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag
import com.igonso.eh.model.GalleryVersionLink
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.SpriteRegion
import kotlinx.serialization.Serializable

@Serializable
data class StoreEnvelope<T>(
    val schemaVersion: Int = 1,
    val updatedAtMs: Long = 0L,
    val data: T,
)

@Serializable
data class ReadHistoryEntryDto(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val categoryName: String = EhCategory.MISC.name,
    val pages: Int = 0,
    val rating: Float = 0f,
    val language: String = "",
    val lastPage: Int = 1,
    val updatedAtMs: Long = 0L,
) {
    fun toDomain(): ReadHistoryEntry? {
        if (gid <= 0L || token.isBlank()) return null
        return ReadHistoryEntry(
            gid = gid,
            token = token,
            title = title.ifBlank { "#$gid" },
            coverUrl = coverUrl,
            categoryName = categoryName.takeIf { runCatching { EhCategory.valueOf(it) }.isSuccess }
                ?: EhCategory.MISC.name,
            pages = pages.coerceAtLeast(0),
            rating = if (rating.isFinite()) rating.coerceIn(0f, 5f) else 0f,
            language = language,
            lastPage = lastPage.coerceAtLeast(1),
            updatedAtMs = updatedAtMs,
        )
    }

    companion object {
        fun fromDomain(entry: ReadHistoryEntry): ReadHistoryEntryDto = ReadHistoryEntryDto(
            gid = entry.gid,
            token = entry.token,
            title = entry.title,
            coverUrl = entry.coverUrl,
            categoryName = entry.categoryName,
            pages = entry.pages,
            rating = entry.rating,
            language = entry.language,
            lastPage = entry.lastPage,
            updatedAtMs = entry.updatedAtMs,
        )
    }
}

@Serializable
data class GalleryReadProgressDto(
    val lastPage: Int = 1,
    val totalPages: Int = 0,
    val updatedAtMs: Long = 0L,
)

@Serializable
data class GalleryReaderModeDto(
    val modeName: String = "WEBTOON",
    val updatedAtMs: Long = 0L,
)

@Serializable
data class PageBookmarkDto(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val pageIndex: Int = 1,
    val totalPages: Int = 1,
    val note: String = "",
    val createdAtMs: Long = 0L,
) {
    fun toDomain(): PageBookmark? {
        if (gid <= 0L || token.isBlank() || pageIndex <= 0) return null
        return PageBookmark(
            gid = gid,
            token = token,
            title = title.ifBlank { "#$gid" },
            coverUrl = coverUrl,
            pageIndex = pageIndex,
            totalPages = totalPages.coerceAtLeast(pageIndex),
            note = note.take(120),
            createdAtMs = createdAtMs,
        )
    }

    companion object {
        fun fromDomain(bm: PageBookmark): PageBookmarkDto = PageBookmarkDto(
            gid = bm.gid,
            token = bm.token,
            title = bm.title,
            coverUrl = bm.coverUrl,
            pageIndex = bm.pageIndex,
            totalPages = bm.totalPages,
            note = bm.note,
            createdAtMs = bm.createdAtMs,
        )
    }
}

@Serializable
data class QuickSearchBookmarkDto(
    val id: String = "",
    val name: String = "",
    val tabName: String = "FRONT",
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
    val createdAtMs: Long = 0L,
) {
    fun toDomain(): QuickSearchBookmark? {
        if (id.isBlank() || name.isBlank()) return null
        return QuickSearchBookmark(
            id = id,
            name = name.take(64),
            tabName = tabName,
            toplistPeriodName = toplistPeriodName,
            keyword = keyword,
            categoryNames = categoryNames.filter { runCatching { EhCategory.valueOf(it) }.isSuccess }.distinct(),
            minRating = minRating.coerceIn(0, 5),
            minPages = minPages.coerceAtLeast(0),
            maxPages = maxPages.coerceAtLeast(0),
            showExpunged = showExpunged,
            onlyChinese = onlyChinese,
            hideAi = hideAi,
            nextCursor = nextCursor?.takeIf { it.isNotBlank() },
            jump = jump?.takeIf { it.isNotBlank() },
            range = range?.takeIf { it in 0..100 },
            createdAtMs = createdAtMs,
        )
    }

    companion object {
        fun fromDomain(bm: QuickSearchBookmark): QuickSearchBookmarkDto = QuickSearchBookmarkDto(
            id = bm.id,
            name = bm.name,
            tabName = bm.tabName,
            toplistPeriodName = bm.toplistPeriodName,
            keyword = bm.keyword,
            categoryNames = bm.categoryNames,
            minRating = bm.minRating,
            minPages = bm.minPages,
            maxPages = bm.maxPages,
            showExpunged = bm.showExpunged,
            onlyChinese = bm.onlyChinese,
            hideAi = bm.hideAi,
            nextCursor = bm.nextCursor,
            jump = bm.jump,
            range = bm.range,
            createdAtMs = bm.createdAtMs,
        )
    }
}

@Serializable
data class AuthCookiePayloadDto(
    val memberId: String = "",
    val passHash: String = "",
    val igneous: String = "",
    val sk: String = "",
    val uconfig: String = "",
) {
    fun toDomain(): EhAuthCookie = EhAuthCookie(
        memberId = memberId,
        passHash = passHash,
        igneous = igneous,
        sk = sk,
        uconfig = uconfig,
    )

    companion object {
        fun fromDomain(cookie: EhAuthCookie): AuthCookiePayloadDto = AuthCookiePayloadDto(
            memberId = cookie.memberId,
            passHash = cookie.passHash,
            igneous = cookie.igneous,
            sk = cookie.sk,
            uconfig = cookie.uconfig,
        )
    }
}

@Serializable
data class EncryptedBlobDto(
    val v: Int = 1,
    val alg: String = "AES/GCM/NoPadding",
    val iv: String = "",
    val ct: String = "",
)

@Serializable
data class GalleryTagDto(
    val namespace: String = "",
    val name: String = "",
)

@Serializable
data class GallerySummaryDto(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val titleJpn: String = "",
    val categoryName: String = EhCategory.MISC.name,
    val coverUrl: String = "",
    val uploader: String = "",
    val posted: String = "",
    val rating: Float = 0f,
    val pages: Int = 0,
    val language: String = "",
    val tags: List<GalleryTagDto> = emptyList(),
    val favoriteSlot: Int? = null,
) {
    fun toDomain(): GallerySummary? {
        if (gid <= 0L || token.isBlank()) return null
        return GallerySummary(
            gid = gid,
            token = token,
            title = title,
            titleJpn = titleJpn,
            category = runCatching { EhCategory.valueOf(categoryName) }.getOrDefault(EhCategory.MISC),
            coverUrl = coverUrl,
            uploader = uploader,
            posted = posted,
            rating = if (rating.isFinite()) rating else 0f,
            pages = pages.coerceAtLeast(0),
            language = language,
            tags = tags.map { GalleryTag(it.namespace, it.name) },
            favoriteSlot = favoriteSlot,
        )
    }

    companion object {
        fun fromDomain(item: GallerySummary): GallerySummaryDto = GallerySummaryDto(
            gid = item.gid,
            token = item.token,
            title = item.title,
            titleJpn = item.titleJpn,
            categoryName = item.category.name,
            coverUrl = item.coverUrl,
            uploader = item.uploader,
            posted = item.posted,
            rating = item.rating,
            pages = item.pages,
            language = item.language,
            tags = item.tags.map { GalleryTagDto(it.namespace, it.name) },
            favoriteSlot = item.favoriteSlot,
        )
    }
}

@Serializable
data class BrowseSnapshotDto(
    val siteName: String = "",
    val tabName: String = "",
    val savedAtMs: Long = 0L,
    val items: List<GallerySummaryDto> = emptyList(),
)

@Serializable
data class DownloadGalleryTaskDto(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val categoryName: String = EhCategory.MISC.name,
    val rating: Float = 0f,
    val language: String = "",
    val totalPages: Int = 0,
    val downloadedPages: Int = 0,
    val failedPages: Int = 0,
    val statusName: String = DownloadStatus.PAUSED.name,
    val lastError: String = "",
    val updatedAtMs: Long = 0L,
) {
    fun toDomain(): DownloadGalleryTask? {
        if (gid <= 0L) return null
        val safeStatus = runCatching { DownloadStatus.valueOf(statusName) }.getOrDefault(DownloadStatus.PAUSED)
        return DownloadGalleryTask(
            gid = gid,
            token = token,
            title = title.ifBlank { "#$gid" },
            coverUrl = coverUrl,
            categoryName = categoryName.takeIf { runCatching { EhCategory.valueOf(it) }.isSuccess }
                ?: EhCategory.MISC.name,
            rating = if (rating.isFinite()) rating.coerceIn(0f, 5f) else 0f,
            language = language,
            totalPages = totalPages.coerceAtLeast(0),
            downloadedPages = downloadedPages.coerceAtLeast(0),
            failedPages = failedPages.coerceAtLeast(0),
            status = safeStatus,
            lastError = lastError,
            updatedAtMs = updatedAtMs,
        )
    }

    companion object {
        fun fromDomain(task: DownloadGalleryTask): DownloadGalleryTaskDto = DownloadGalleryTaskDto(
            gid = task.gid,
            token = task.token,
            title = task.title,
            coverUrl = task.coverUrl,
            categoryName = task.categoryName,
            rating = task.rating,
            language = task.language,
            totalPages = task.totalPages,
            downloadedPages = task.downloadedPages,
            failedPages = task.failedPages,
            statusName = task.status.name,
            lastError = task.lastError,
            updatedAtMs = task.updatedAtMs,
        )
    }
}

@Serializable
data class SpriteRegionDto(
    val sheetUrl: String = "",
    val x: Int = 0,
    val y: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
) {
    fun toDomain(): SpriteRegion? =
        if (sheetUrl.isBlank() || width <= 0 || height <= 0) null
        else SpriteRegion(sheetUrl = sheetUrl, x = x, y = y, width = width, height = height)

    companion object {
        fun fromDomain(s: SpriteRegion): SpriteRegionDto =
            SpriteRegionDto(s.sheetUrl, s.x, s.y, s.width, s.height)
    }
}

@Serializable
data class PageTokenEntryDto(
    val pageIndex: Int = 1,
    val ptoken: String = "",
    val previewUrl: String = "",
    val sprite: SpriteRegionDto? = null,
) {
    fun toDomain(): PageTokenEntry = PageTokenEntry(
        pageIndex = pageIndex.coerceAtLeast(1),
        ptoken = ptoken,
        previewUrl = previewUrl,
        sprite = sprite?.toDomain(),
    )

    companion object {
        fun fromDomain(e: PageTokenEntry): PageTokenEntryDto = PageTokenEntryDto(
            pageIndex = e.pageIndex,
            ptoken = e.ptoken,
            previewUrl = e.previewUrl,
            sprite = e.sprite?.let(SpriteRegionDto::fromDomain),
        )
    }
}

@Serializable
data class GalleryVersionLinkDto(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val posted: String = "",
    val isParent: Boolean = false,
) {
    fun toDomain(): GalleryVersionLink = GalleryVersionLink(gid, token, title, posted, isParent)

    companion object {
        fun fromDomain(v: GalleryVersionLink): GalleryVersionLinkDto =
            GalleryVersionLinkDto(v.gid, v.token, v.title, v.posted, v.isParent)
    }
}

@Serializable
data class GalleryCommentDto(
    val id: Long = 0L,
    val author: String = "",
    val posted: String = "",
    val score: Int = 0,
    val isUploader: Boolean = false,
    val contentText: String = "",
    val canVote: Boolean = false,
    val myVote: Int = 0,
) {
    fun toDomain(): GalleryComment =
        GalleryComment(id, author, posted, score, isUploader, contentText, canVote, myVote)

    companion object {
        fun fromDomain(c: GalleryComment): GalleryCommentDto =
            GalleryCommentDto(c.id, c.author, c.posted, c.score, c.isUploader, c.contentText, c.canVote, c.myVote)
    }
}

@Serializable
data class OfflineGalleryDetailDto(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val titleJpn: String = "",
    val categoryName: String = EhCategory.MISC.name,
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
    val currentPreviewPage: Int = 0,
    val pageTokens: List<PageTokenEntryDto> = emptyList(),
    val apiKey: String = "",
    val apiUid: Long = 0L,
    val favoriteSlot: Int? = null,
    val favoriteName: String = "",
    val parentLink: GalleryVersionLinkDto? = null,
    val newerVersions: List<GalleryVersionLinkDto> = emptyList(),
    val torrentCount: Int = 0,
    val comments: List<GalleryCommentDto> = emptyList(),
) {
    fun toDomain(): GalleryDetail? {
        if (gid <= 0L) return null
        return GalleryDetail(
            gid = gid,
            token = token,
            title = title,
            titleJpn = titleJpn,
            category = runCatching { EhCategory.valueOf(categoryName) }.getOrDefault(EhCategory.MISC),
            coverUrl = coverUrl,
            uploader = uploader,
            posted = posted,
            language = language,
            fileSize = fileSize,
            pages = pages.coerceAtLeast(0),
            rating = if (rating.isFinite()) rating.coerceIn(0f, 5f) else 0f,
            ratingCount = ratingCount.coerceAtLeast(0),
            favoriteCount = favoriteCount.coerceAtLeast(0),
            tagsByNamespace = tagsByNamespace,
            previewPageCount = previewPageCount.coerceAtLeast(1),
            previewsPerPage = previewsPerPage.coerceAtLeast(1),
            currentPreviewPage = currentPreviewPage.coerceAtLeast(0),
            pageTokens = pageTokens.map { it.toDomain() },
            apiKey = apiKey,
            apiUid = apiUid,
            favoriteSlot = favoriteSlot,
            favoriteName = favoriteName,
            parentLink = parentLink?.toDomain(),
            newerVersions = newerVersions.map { it.toDomain() },
            torrentCount = torrentCount.coerceAtLeast(0),
            comments = comments.map { it.toDomain() },
        )
    }

    companion object {
        fun fromDomain(d: GalleryDetail): OfflineGalleryDetailDto = OfflineGalleryDetailDto(
            gid = d.gid,
            token = d.token,
            title = d.title,
            titleJpn = d.titleJpn,
            categoryName = d.category.name,
            coverUrl = d.coverUrl,
            uploader = d.uploader,
            posted = d.posted,
            language = d.language,
            fileSize = d.fileSize,
            pages = d.pages,
            rating = d.rating,
            ratingCount = d.ratingCount,
            favoriteCount = d.favoriteCount,
            tagsByNamespace = d.tagsByNamespace,
            previewPageCount = d.previewPageCount,
            previewsPerPage = d.previewsPerPage,
            currentPreviewPage = d.currentPreviewPage,
            pageTokens = d.pageTokens.map(PageTokenEntryDto::fromDomain),
            apiKey = d.apiKey,
            apiUid = d.apiUid,
            favoriteSlot = d.favoriteSlot,
            favoriteName = d.favoriteName,
            parentLink = d.parentLink?.let(GalleryVersionLinkDto::fromDomain),
            newerVersions = d.newerVersions.map(GalleryVersionLinkDto::fromDomain),
            torrentCount = d.torrentCount,
            comments = d.comments.map(GalleryCommentDto::fromDomain),
        )
    }
}

@Serializable
data class DynamicIpPoolDto(
    val updatedAtMs: Long = 0L,
    val hostIps: Map<String, List<String>> = emptyMap(),
)
