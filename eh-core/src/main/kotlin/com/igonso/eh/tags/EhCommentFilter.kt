package com.igonso.eh.tags

import com.igonso.eh.model.GalleryComment

/**
 * Hitonsee-inspired local comment keyword filter:
 * Hides spam/ad/toxic comments by case-insensitive substring matching on comment body only
 * (never filters uploader pinned notes or matches author usernames).
 */
object EhCommentFilter {
    val DEFAULT_KEYWORDS: List<String> = listOf(
        "扣群",
        "加群",
        "VIP",
        "可约",
        "一对一",
        "死妈",
        "司马",
        "他妈的",
    )

    fun normalizeKeywords(raw: List<String>): List<String> =
        raw.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    fun shouldHide(comment: GalleryComment, keywords: List<String>): Boolean {
        if (comment.isUploader || keywords.isEmpty()) return false
        val body = comment.contentText
        if (body.isBlank()) return false
        return keywords.any { kw -> kw.isNotBlank() && body.contains(kw, ignoreCase = true) }
    }

    fun filterComments(comments: List<GalleryComment>, keywords: List<String>): List<GalleryComment> {
        if (keywords.isEmpty()) return comments
        return comments.filterNot { shouldHide(it, keywords) }
    }
}
