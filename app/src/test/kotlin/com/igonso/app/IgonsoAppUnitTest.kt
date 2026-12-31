package com.igonso.app

import com.igonso.app.data.CustomHostsParser
import com.igonso.app.data.IgonsoDownloadManager
import com.igonso.app.ui.screens.buildDoublePageSpreads
import com.igonso.app.ui.theme.IgonsoPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IgonsoAppUnitTest {

    @Test
    fun customHostsParserHandlesHostFirstIpFirstCommentsWildcardsAndRejectsInvalidTokens() {
        val raw = """
            # ExHentai direct IP routes
            exhentai.org 178.175.128.252 178.175.129.252
            104.20.135.21 *.ehgt.org e-hentai.org
            2606:4700:4700::1111 cloudflare-dns.com
            https://example.com 1.2.3.4
            example.com:8080 1.2.3.4
            invalid-line-only-one-token
        """.trimIndent()

        val parsed = CustomHostsParser.parse(raw)
        assertEquals(listOf("178.175.128.252", "178.175.129.252"), parsed["exhentai.org"])
        assertEquals(listOf("104.20.135.21"), parsed["*.ehgt.org"])
        assertEquals(listOf("104.20.135.21"), parsed["e-hentai.org"])
        assertEquals(listOf("2606:4700:4700::1111"), parsed["cloudflare-dns.com"])
        assertFalse("URLs must never be parsed as hosts or IPv6", parsed.containsKey("https://example.com"))
        assertFalse("host:port must never be parsed as IPv6", parsed.containsKey("example.com:8080"))

        val formatted = CustomHostsParser.format(parsed)
        assertEquals(parsed, CustomHostsParser.parse(formatted))
    }

    @Test
    fun customHostsParserRejectsMalformedIpv6WildcardsAndDeduplicatesIps() {
        val raw = """
            exhentai.org 178.175.128.252 178.175.128.252 178.175.129.252
            bad1.org :::: 1:2:3:4:5:6:7:8:9 2001::1::2
            *. 1.2.3.4
            a*b.com 1.2.3.4
            1.2.3.4 5.6.7.8
            valid6.org 2001:db8::1 ::1
        """.trimIndent()

        val parsed = CustomHostsParser.parse(raw)
        assertEquals(listOf("178.175.128.252", "178.175.129.252"), parsed["exhentai.org"])
        assertEquals(listOf("2001:db8::1", "::1"), parsed["valid6.org"])
        assertFalse("Malformed IPv6 tokens must be rejected", parsed.containsKey("bad1.org"))
        assertFalse("Bare wildcard must be rejected", parsed.containsKey("*."))
        assertFalse("Mid-host wildcard must be rejected", parsed.containsKey("a*b.com"))
        assertFalse("IP literal must not be accepted as a hostname", parsed.containsKey("1.2.3.4"))
    }

    @Test
    fun doublePageSpreadsHonorCoverOffsetAndIsolateWideIllustrations() {
        assertEquals(
            listOf(listOf(1), listOf(2, 3), listOf(4, 5)),
            buildDoublePageSpreads(totalPages = 5, coverOffset = true),
        )
        assertEquals(
            listOf(listOf(1, 2), listOf(3, 4), listOf(5)),
            buildDoublePageSpreads(totalPages = 5, coverOffset = false),
        )
        // Page 3 is a wide 2-page spread -> page 2 solo, page 3 solo, then [4, 5] paired cleanly!
        assertEquals(
            listOf(listOf(1), listOf(2), listOf(3), listOf(4, 5)),
            buildDoublePageSpreads(totalPages = 5, coverOffset = true, widePages = setOf(3)),
        )
    }

    @Test
    fun cbzImportNaturalSortAndArchiveImageFilterWorkCorrectly() {
        val rawNames = listOf("ch1/page10.jpg", "ch1/page2.jpg", "ch1/page1.jpg", "ch1/page100.jpg", "ch1/page20.jpg")
        val sorted = rawNames.sortedWith(IgonsoDownloadManager::compareNaturalNames)
        assertEquals(
            listOf("ch1/page1.jpg", "ch1/page2.jpg", "ch1/page10.jpg", "ch1/page20.jpg", "ch1/page100.jpg"),
            sorted,
        )
        assertTrue(IgonsoDownloadManager.isSupportedArchiveImageName("0001.webp"))
        assertTrue(IgonsoDownloadManager.isSupportedArchiveImageName("folder/0002.AVIF"))
        assertFalse(IgonsoDownloadManager.isSupportedArchiveImageName("__MACOSX/._0001.jpg"))
        assertFalse(IgonsoDownloadManager.isSupportedArchiveImageName(".DS_Store"))
        assertFalse(IgonsoDownloadManager.isSupportedArchiveImageName("ComicInfo.xml"))
    }

    @Test
    fun paletteLookupFallsBackToLinear() {
        assertEquals(IgonsoPalette.DRACULA, IgonsoPalette.fromId("dracula"))
        assertEquals(IgonsoPalette.LINEAR, IgonsoPalette.fromId("unknown"))
    }

    @Test
    fun ehCoreRemainsPureJvmWithoutAndroidImports() {
        val coreSrc = File("../eh-core/src/main/kotlin")
        if (!coreSrc.exists()) return
        val violations = coreSrc.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { idx, line ->
                    if (line.trimStart().startsWith("import android.") || line.trimStart().startsWith("import androidx.")) {
                        "${file.name}:${idx + 1}: $line"
                    } else null
                }.asSequence()
            }
            .toList()
        assertTrue("eh-core must stay pure JVM, found: $violations", violations.isEmpty())
    }

    @Test
    fun similarGalleryQueryExtractsCoreTitleSafelyWithoutRegexCrash() {
        val d = com.igonso.eh.model.GalleryDetail(
            gid = 1001L,
            token = "abcdef1234",
            title = "(C105) [Circle Name (Artist)] Cool Manga Title {Uncensored} [Chinese] 【汉化】",
            tagsByNamespace = mapOf("artist" to listOf("artist name")),
        )
        assertEquals("Cool Manga Title", com.igonso.app.ui.screens.buildSimilarGalleryQuery(d))

        val onlyBrackets = com.igonso.eh.model.GalleryDetail(
            gid = 1002L,
            token = "abcdef1234",
            title = "[Tag Only] (Event)",
            tagsByNamespace = mapOf("artist" to listOf("some artist")),
        )
        assertEquals("artist:\"some artist$\"", com.igonso.app.ui.screens.buildSimilarGalleryQuery(onlyBrackets))
    }

    @Test
    fun searchQueryTokenParserPreservesQuotedMultiWordTagsAndRemovesCleanly() {
        val raw = """parody:"goddess of victory nikke$" -other:"ai generated$" language:chinese$ solo"""
        val tokens = com.igonso.app.ui.screens.parseSearchQueryTokens(raw)
        assertEquals(
            listOf(
                """parody:"goddess of victory nikke$"""",
                """-other:"ai generated$"""",
                "language:chinese$",
                "solo",
            ),
            tokens,
        )
        assertEquals(
            """parody:"goddess of victory nikke$" language:chinese$ solo""",
            com.igonso.app.ui.screens.removeSearchQueryToken(raw, 1),
        )
    }

    @Test
    fun adaptiveGridColumnsHonorFixedValuesAndScaleWithScreenWidth() {
        assertEquals(2, com.igonso.app.ui.components.resolveGalleryGridColumns(0, 390))
        assertEquals(3, com.igonso.app.ui.components.resolveGalleryGridColumns(0, 560))
        assertEquals(5, com.igonso.app.ui.components.resolveGalleryGridColumns(0, 840))
        assertEquals(1, com.igonso.app.ui.components.resolveGalleryGridColumns(1, 390))
        assertEquals(4, com.igonso.app.ui.components.resolveGalleryGridColumns(4, 390))

        assertEquals(4, com.igonso.app.ui.components.resolvePreviewGridColumns(0, 390))
        assertEquals(6, com.igonso.app.ui.components.resolvePreviewGridColumns(0, 620))
        assertEquals(2, com.igonso.app.ui.components.resolvePreviewGridColumns(2, 390))
    }

    @Test
    fun splitSinglePageSlicesOrderWideSpreadsByReadingDirection() {
        val rtl = com.igonso.app.ui.screens.reader.buildSplitSinglePageSlices(
            totalPages = 3,
            widePages = setOf(2),
            isRtl = true,
        )
        assertEquals(
            listOf(
                1 to com.igonso.app.ui.screens.reader.PageHalfSlice.FULL,
                2 to com.igonso.app.ui.screens.reader.PageHalfSlice.RIGHT,
                2 to com.igonso.app.ui.screens.reader.PageHalfSlice.LEFT,
                3 to com.igonso.app.ui.screens.reader.PageHalfSlice.FULL,
            ),
            rtl,
        )
        val ltr = com.igonso.app.ui.screens.reader.buildSplitSinglePageSlices(
            totalPages = 2,
            widePages = setOf(1),
            isRtl = false,
        )
        assertEquals(
            listOf(
                1 to com.igonso.app.ui.screens.reader.PageHalfSlice.LEFT,
                1 to com.igonso.app.ui.screens.reader.PageHalfSlice.RIGHT,
                2 to com.igonso.app.ui.screens.reader.PageHalfSlice.FULL,
            ),
            ltr,
        )
    }

    @Test
    fun webDavSyncTwoWayMergePreservesNewestProgressAndUnionsBookmarks() {
        val local = com.igonso.app.data.WebDavSyncSnapshot(
            updatedAtMs = 1000L,
            readProgress = mapOf(
                10L to com.igonso.app.data.store.GalleryReadProgressDto(lastPage = 12, totalPages = 40, updatedAtMs = 900L),
                20L to com.igonso.app.data.store.GalleryReadProgressDto(lastPage = 5, totalPages = 30, updatedAtMs = 500L),
            ),
            quickSearchBookmarks = listOf(
                com.igonso.app.data.store.QuickSearchBookmarkDto(id = "bm1", name = "Local1", keyword = "a", createdAtMs = 100L),
            ),
            blockedTags = listOf("male:yaoi$"),
        )
        val remote = com.igonso.app.data.WebDavSyncSnapshot(
            updatedAtMs = 1200L,
            readProgress = mapOf(
                10L to com.igonso.app.data.store.GalleryReadProgressDto(lastPage = 8, totalPages = 40, updatedAtMs = 700L),
                20L to com.igonso.app.data.store.GalleryReadProgressDto(lastPage = 22, totalPages = 30, updatedAtMs = 1100L),
                30L to com.igonso.app.data.store.GalleryReadProgressDto(lastPage = 3, totalPages = 20, updatedAtMs = 800L),
            ),
            quickSearchBookmarks = listOf(
                com.igonso.app.data.store.QuickSearchBookmarkDto(id = "bm2", name = "Remote2", keyword = "b", createdAtMs = 200L),
            ),
            blockedTags = listOf("other:\"ai generated$\""),
        )
        val merged = com.igonso.app.data.mergeWebDavSyncSnapshots(local, remote)
        assertEquals(12, merged.readProgress[10L]?.lastPage)
        assertEquals(22, merged.readProgress[20L]?.lastPage)
        assertEquals(3, merged.readProgress[30L]?.lastPage)
        assertEquals(listOf("bm1", "bm2"), merged.quickSearchBookmarks.map { it.id })
        assertEquals(setOf("male:yaoi$", "other:\"ai generated$\""), merged.blockedTags.toSet())
    }

    @Test
    fun hitonseeFastScrollMathComputesSmoothContinuousFractionAndSubRowOffset() {
        val fracMid = com.igonso.app.ui.components.computeGridScrollFraction(
            firstVisibleItemIndex = 12,
            firstVisibleItemScrollOffset = 150,
            rowStridePx = 300,
            viewportHeightPx = 900, // 3 rows visible
            totalContentCount = 30, // 10 rows with 3 cols -> maxScrollRows = 7
            headerOffset = 0,
            columns = 3,
        )
        // row 4 + 0.5 subRow = 4.5 / 7.0
        assertEquals(4.5f / 7f, fracMid, 0.001f)

        val (targetIdx, subPx) = com.igonso.app.ui.components.computeDragScrollTarget(
            fraction = 4.5f / 7f,
            rowStridePx = 300,
            viewportHeightPx = 900,
            totalContentCount = 30,
            headerOffset = 0,
            columns = 3,
        )
        assertEquals(12, targetIdx)
        assertEquals(150, subPx)
    }

    @Test
    fun galleryLanguageBadgeResolvesFromFieldTagsAndTitleFallback() {
        val zh = com.igonso.eh.model.GallerySummary(gid = 1L, token = "a", title = "Sample", language = "chinese")
        assertEquals("中" to true, com.igonso.app.ui.components.resolveGalleryLanguageBadge(zh, compact = false))
        assertEquals("中" to true, com.igonso.app.ui.components.resolveGalleryLanguageBadge(zh, compact = true))

        val fromTag = com.igonso.eh.model.GallerySummary(
            gid = 2L,
            token = "b",
            title = "Sample",
            tags = listOf(
                com.igonso.eh.model.GalleryTag("language", "translated"),
                com.igonso.eh.model.GalleryTag("language", "english"),
            ),
        )
        assertEquals("英" to false, com.igonso.app.ui.components.resolveGalleryLanguageBadge(fromTag, compact = false))
        assertEquals("英" to false, com.igonso.app.ui.components.resolveGalleryLanguageBadge(fromTag, compact = true))

        val fromTitle = com.igonso.eh.model.GallerySummary(
            gid = 3L,
            token = "c",
            title = "[Artist] Sample Title [中国翻訳]",
        )
        assertEquals("中" to true, com.igonso.app.ui.components.resolveGalleryLanguageBadge(fromTitle, compact = false))
    }
}
