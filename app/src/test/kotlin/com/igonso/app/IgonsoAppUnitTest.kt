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
}
