package com.igonso.eh

import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag
import com.igonso.eh.tags.EhGalleryFilter
import com.igonso.eh.tags.EhTagTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class EhGalleryFilterTest {

    private fun sampleGallery(
        gid: Long,
        title: String,
        tags: List<GalleryTag>,
        titleJpn: String = "",
    ) = GallerySummary(
        gid = gid,
        token = "abcdef1234",
        title = title,
        titleJpn = titleJpn,
        category = EhCategory.DOUJINSHI,
        coverUrl = "",
        uploader = "tester",
        posted = "2026-01-01",
        rating = 4.5f,
        pages = 40,
        language = tags.firstOrNull { it.namespace == "language" && it.name != "translated" }?.name.orEmpty(),
        tags = tags,
    )

    @Test
    fun quotedMultiWordBlockedTokenFiltersGalleryReliably() {
        // Regression test for Bug 1: `male:"males only$"` previously kept the inner quote `male:"males only`!
        val malesOnlyGallery = sampleGallery(
            gid = 2424563L,
            title = "[PCrow] FORBIDDEN KNOWLEDGE (原神) [中国翻訳]",
            tags = listOf(
                GalleryTag("language", "chinese"),
                GalleryTag("parody", "genshin impact"),
                GalleryTag("male", "males only"),
                GalleryTag("male", "yaoi"),
            ),
        )
        val normalGallery = sampleGallery(
            gid = 2424564L,
            title = "[Artist] Normal Story [中文]",
            tags = listOf(
                GalleryTag("language", "chinese"),
                GalleryTag("female", "sole female"),
                GalleryTag("male", "sole male"),
            ),
        )

        val filtered = EhGalleryFilter.filterGalleries(
            items = listOf(malesOnlyGallery, normalGallery),
            onlyChinese = true,
            hideAi = false,
            blockedTags = listOf("male:\"males only$\""),
        )
        assertEquals(listOf(2424564L), filtered.map { it.gid })
        assertTrue(EhGalleryFilter.isTagBlocked("male", "males only", listOf("male:\"males only$\"")))
        assertTrue(EhGalleryFilter.isTagBlocked("male", "males only", listOf("-male:\"males only$\"")))
        assertTrue(EhGalleryFilter.isTagBlocked("male", "males only", listOf("male:males only")))
        assertFalse(EhGalleryFilter.isTagBlocked("male", "sole male", listOf("male:\"males only$\"")))
    }

    @Test
    fun chineseBlockedTagMatchesBothBuiltinAndGenderSymbolDbTranslations() {
        val translator = EhTagTranslator()
        // Simulate EhTagTranslation DB entry with gender symbol `纯男性♂`
        val dbJson = """
            {
              "data": [
                {
                  "namespace": "male",
                  "data": {
                    "males only": { "name": "纯男性♂", "intro": "仅男性" }
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals(1, translator.loadEhTagDatabaseJson(StringReader(dbJson)))

        val malesOnlyGallery = sampleGallery(
            gid = 100L,
            title = "Some English Title",
            tags = listOf(GalleryTag("male", "males only")),
        )
        val filtered = EhGalleryFilter.filterGalleries(
            items = listOf(malesOnlyGallery),
            onlyChinese = false,
            hideAi = false,
            blockedTags = listOf("纯男性"),
            translator = translator,
        )
        assertTrue(filtered.isEmpty())
        assertEquals("male:\"males only$\"", EhGalleryFilter.canonicalizeForStorage("纯男性", translator))
        assertEquals(
            listOf("male:\"males only$\""),
            EhGalleryFilter.toServerExclusionTokens(listOf("纯男性"), hideAi = false, translator = translator),
        )
        assertEquals(
            listOf("male:males only"),
            EhGalleryFilter.toMyTagNames(listOf("纯男性"), hideAi = false, translator = translator),
        )
        assertEquals(
            "纯男性♂ (male:males only)",
            EhGalleryFilter.formatDisplayLabel("male:\"males only$\"", translator),
        )
    }

    @Test
    fun bareKeywordFiltersTitleWhileNamespacedTagOnlyMatchesExactTag() {
        val g1 = sampleGallery(
            gid = 1L,
            title = "[Studio] Special Anthology Vol.1",
            tags = listOf(GalleryTag("female", "sole female")),
        )
        val g2 = sampleGallery(
            gid = 2L,
            title = "[Studio] Males Only in Title But Not Tagged",
            tags = listOf(GalleryTag("female", "sole female")),
        )

        // Bare keyword matches title
        val filteredBare = EhGalleryFilter.filterGalleries(
            items = listOf(g1, g2),
            onlyChinese = false,
            hideAi = false,
            blockedTags = listOf("anthology"),
        )
        assertEquals(listOf(2L), filteredBare.map { it.gid })

        // Namespaced tag `male:"males only$"` does NOT falsely block by title substring
        val filteredNs = EhGalleryFilter.filterGalleries(
            items = listOf(g1, g2),
            onlyChinese = false,
            hideAi = false,
            blockedTags = listOf("male:\"males only$\""),
        )
        assertEquals(listOf(1L, 2L), filteredNs.map { it.gid })
    }

    @Test
    fun onlyChineseAndHideAiAndServerTokenCapWorkCorrectly() {
        val zhTrans = sampleGallery(
            gid = 10L,
            title = "[Author] Work [中国翻訳]",
            tags = emptyList(),
        )
        val aiGallery = sampleGallery(
            gid = 11L,
            title = "[Author] AI Work [中文]",
            tags = listOf(GalleryTag("language", "chinese"), GalleryTag("other", "ai generated")),
        )
        val jpGallery = sampleGallery(
            gid = 12L,
            title = "[Author] Japanese Raw",
            tags = listOf(GalleryTag("language", "japanese")),
        )
        val filtered = EhGalleryFilter.filterGalleries(
            items = listOf(zhTrans, aiGallery, jpGallery),
            onlyChinese = true,
            hideAi = true,
            blockedTags = emptyList(),
        )
        assertEquals(listOf(10L), filtered.map { it.gid })

        // Server exclusion tokens omit untranslatable non-ASCII and respect maxServerTerms
        val many = (1..12).map { "male:tag$it$" } + listOf("无法翻译的自定义标题词")
        val serverTokens = EhGalleryFilter.toServerExclusionTokens(many, hideAi = true, maxServerTerms = 8)
        assertEquals(8, serverTokens.size)
        assertTrue(serverTokens.first() == "other:\"ai generated$\"")
        assertTrue(serverTokens.none { it.contains("无法翻译") })
    }
}
