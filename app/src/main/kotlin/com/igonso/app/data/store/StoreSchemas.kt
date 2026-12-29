package com.igonso.app.data.store

import com.igonso.app.data.PageBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag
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
