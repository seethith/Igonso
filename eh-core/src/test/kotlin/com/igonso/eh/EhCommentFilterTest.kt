package com.igonso.eh

import com.igonso.eh.model.GalleryComment
import com.igonso.eh.tags.EhCommentFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EhCommentFilterTest {

    @Test
    fun filtersSpamAndPreservesUploaderNotes() {
        val uploader = GalleryComment(
            id = 0L,
            author = "UploaderX",
            posted = "2026-12-27",
            contentText = "VIP 高清自扫版本，请勿转载",
            score = 0,
            isUploader = true,
        )
        val spam = GalleryComment(
            id = 1L,
            author = "Bot123",
            posted = "2026-12-27",
            contentText = "加群看更多 vip 资源",
            score = -5,
            isUploader = false,
        )
        val authorMatchOnly = GalleryComment(
            id = 2L,
            author = "VIP_Reader",
            posted = "2026-12-27",
            contentText = "画风太棒了，感谢汉化！",
            score = 12,
            isUploader = false,
        )

        val keywords = EhCommentFilter.DEFAULT_KEYWORDS
        assertFalse(EhCommentFilter.shouldHide(uploader, keywords))
        assertTrue(EhCommentFilter.shouldHide(spam, keywords))
        assertFalse(EhCommentFilter.shouldHide(authorMatchOnly, keywords))

        val visible = EhCommentFilter.filterComments(listOf(uploader, spam, authorMatchOnly), keywords)
        assertEquals(listOf(uploader.id, authorMatchOnly.id), visible.map { it.id })
    }

    @Test
    fun normalizesKeywordsCaseInsensitively() {
        val normalized = EhCommentFilter.normalizeKeywords(listOf("  VIP ", "vip", "", "  剧透  ", "剧透"))
        assertEquals(listOf("VIP", "剧透"), normalized)
    }
}
