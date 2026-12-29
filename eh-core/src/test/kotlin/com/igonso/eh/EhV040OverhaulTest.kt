package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.HathNodeHealthRegistry
import com.igonso.eh.pipeline.EhInFlightRegistry
import com.igonso.eh.pipeline.EhRequestPriority
import com.igonso.eh.protocol.EhHtmlParser
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhSadPandaException
import com.igonso.eh.protocol.EhUrlBuilder
import com.igonso.eh.tags.EhTagTranslator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class EhV040OverhaulTest {

    @Test
    fun exclusionTokensNeverProduceBrokenNestedQuotes() {
        val builder = EhUrlBuilder { EhNetworkConfig(site = EhSite.E_HENTAI) }
        val url = builder.listUrl(
            SearchQuery(
                tab = SearchTab.FRONT,
                keyword = "language:chinese$",
                excludedTags = listOf(
                    "other:\"ai generated$\"",
                    "-female:\"big breasts$\"",
                    "male:yaoi$",
                    "full color",
                ),
            )
        )
        val decoded = url.toHttpUrl().queryParameter("f_search").orEmpty()
        assertTrue("Expected -other:\"ai generated$\" in: $decoded", decoded.contains("-other:\"ai generated$\""))
        assertTrue("Expected -female:\"big breasts$\" in: $decoded", decoded.contains("-female:\"big breasts$\""))
        assertTrue("Expected -male:yaoi$ in: $decoded", decoded.contains("-male:yaoi$"))
        assertTrue("Expected -\"full color\" in: $decoded", decoded.contains("-\"full color\""))
        assertFalse("Must never contain broken nested quotes: $decoded", decoded.contains("-\"other:"))
    }

    @Test
    fun cookieJarIsolatesCdnAndScopesIgneousToExHentai() {
        val jar = EhCookieJar(
            initialCookie = EhAuthCookie(
                memberId = "12345",
                passHash = "deadbeef",
                igneous = "ig_secret",
            )
        )

        // Never leak auth cookies to ehgt.org CDN!
        val cdnCookies = jar.loadForRequest("https://ehgt.org/t/01/02/cover.jpg".toHttpUrl())
        assertTrue("Auth cookies must never leak to ehgt.org CDN", cdnCookies.isEmpty())

        // E-Hentai receives memberId & passHash, but NOT igneous!
        val ehCookies = jar.loadForRequest("https://e-hentai.org/".toHttpUrl()).associate { it.name to it.value }
        assertEquals("12345", ehCookies["ipb_member_id"])
        assertEquals("deadbeef", ehCookies["ipb_pass_hash"])
        assertFalse("igneous must not be sent to e-hentai.org", ehCookies.containsKey("igneous"))

        // ExHentai receives memberId, passHash, AND igneous!
        val exCookies = jar.loadForRequest("https://exhentai.org/".toHttpUrl()).associate { it.name to it.value }
        assertEquals("ig_secret", exCookies["igneous"])

        // Clearing cookie via "deleted" removes auth properly
        jar.saveFromResponse(
            "https://exhentai.org/".toHttpUrl(),
            listOf(
                Cookie.Builder().name("igneous").value("deleted").domain("exhentai.org").build(),
            ),
        )
        assertFalse(jar.authCookie.hasExAccess)
    }

    @Test
    fun htmlParserPreservesCommentLineBreaksAndCommaFormattedImageLimits() {
        val html = """
            <html><body>
              <h1 id="gn">Break Test</h1>
              <div id="gdd"><table>
                <tr><td class="gdt1">Favorited:</td><td class="gdt2">Once</td></tr>
                <tr><td class="gdt1">Length:</td><td class="gdt2">10 pages</td></tr>
              </table></div>
              <div id="cdiv">
                <div class="c1">
                  <div class="c3">Posted on 28 December 2026, 10:00 by <a href="#">UserX</a></div>
                  <div class="c4"><a id="comment_vote_up_777" style="color:blue" onclick="vote_comment(777, 1)">Vote+</a></div>
                  <div class="c5">Score <span id="comment_score_777">+5</span></div>
                  <div class="c6" id="comment_777">Line one<br>Line two<br><img src="https://example.com/a.png"/></div>
                </div>
              </div>
            </body></html>
        """.trimIndent()
        val detail = EhHtmlParser.parseGalleryDetail(html, 999L, "tok999", 0)
        assertEquals(1, detail.favoriteCount)
        assertEquals(1, detail.comments.size)
        val c = detail.comments.first()
        assertTrue("Expected newline from <br>: ${c.contentText}", c.contentText.contains("Line one\nLine two"))
        assertTrue("Expected [图片] placeholder for <img>: ${c.contentText}", c.contentText.contains("[图片]"))
        assertEquals(1, c.myVote)

        val limitsHtml = """
            <p>You are currently at <strong>1,234</strong> towards a limit of <strong>5,000</strong>.</p>
            <p>Reset Cost: <strong>2,500</strong> GP</p>
        """.trimIndent()
        val limits = EhHtmlParser.parseImageLimits(limitsHtml)
        assertNotNull(limits)
        assertEquals(1234, limits!!.current)
        assertEquals(5000, limits.maximum)
        assertEquals(2500, limits.resetCost)

        // Blank E-Hentai page throws generic EhException (NOT ExHentai Sad Panda!)
        val ehBlankErr = assertThrows(com.igonso.eh.protocol.EhException::class.java) {
            EhHtmlParser.checkBlockingErrors("", "text/html", isExHentai = false)
        }
        assertFalse("Blank E-Hentai must NOT throw Sad Panda", ehBlankErr is EhSadPandaException)
        assertThrows(EhSadPandaException::class.java) {
            EhHtmlParser.checkBlockingErrors("", "text/html", isExHentai = true)
        }
    }

    @Test
    fun tagTranslatorRanksExactMatchAndStripsLeadingNegation() {
        val translator = EhTagTranslator()
        val results = translator.suggest("-chinese", limit = 8)
        assertTrue("Should find chinese tag even with leading '-'", results.any { it.rawName == "chinese" })
        assertEquals("chinese", results.first().rawName)
    }

    @Test
    fun authCookieRejectsZeroOrDeletedCredentials() {
        assertFalse(EhAuthCookie(memberId = "0", passHash = "abc").isLoggedIn)
        assertFalse(EhAuthCookie(memberId = "deleted", passHash = "abc").isLoggedIn)
        assertFalse(EhAuthCookie(memberId = "123", passHash = "deleted").isLoggedIn)
        assertTrue(EhAuthCookie(memberId = "123", passHash = "abc").isLoggedIn)
        assertFalse(EhAuthCookie(memberId = "123", passHash = "abc", igneous = "mystery").hasExAccess)
        assertFalse(EhAuthCookie(memberId = "123", passHash = "abc", igneous = "expired").hasExAccess)
    }

    @Test
    fun cookieSanitizationRejectsNonAsciiAndControlChars() {
        val parsed = EhAuthCookie.parse("ipb_member_id=12345\r\n; ipb_pass_hash=abc\u4e2d\u6587def; igneous=deadbeef")
        assertEquals("12345", parsed.memberId)
        assertEquals("abcdef", parsed.passHash)
        assertEquals("deadbeef", parsed.igneous)
    }

    @Test
    fun htmlParserDoesNotFalsePositiveBanPhraseInsideNormalGalleryComments() {
        val filler = "a".repeat(17_000)
        val normalGalleryHtml = """
            <html><body>
              <div id="gdt">$filler</div>
              <div id="cdiv">User comment: Careful, I heard "Your IP address has been temporarily banned" happens if you spam!</div>
            </body></html>
        """.trimIndent()
        // Should NOT throw on a valid full gallery page merely mentioning the phrase in a comment
        EhHtmlParser.checkBlockingErrors(normalGalleryHtml, "text/html", isExHentai = false)

        // Short real ban page MUST still throw EhIpBannedException
        val realBanHtml = "Your IP address has been temporarily banned for excessive pageloads."
        assertThrows(EhIpBannedException::class.java) {
            EhHtmlParser.checkBlockingErrors(realBanHtml, "text/html", isExHentai = false)
        }
    }

    @Test
    fun inFlightRegistryAtomicallyDeduplicatesAndPromotesPrefetch() = runBlocking {
        val registry = EhInFlightRegistry<String, String>(scope = this)
        val launches = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()

        val bg = async {
            registry.request("g1:p1", EhRequestPriority.PREFETCH) {
                launches.incrementAndGet()
                gate.await()
                "page-ok"
            }
        }
        delay(25)
        val fg = async {
            registry.request("g1:p1", EhRequestPriority.VISIBLE) {
                launches.incrementAndGet()
                "should-not-run-twice"
            }
        }
        delay(25)
        // Cancelling prefetch keys MUST NOT cancel a task that was promoted to VISIBLE!
        registry.cancelPrefetchMatching { true }
        gate.complete(Unit)

        assertEquals("page-ok", fg.await())
        assertEquals("page-ok", bg.await())
        assertEquals(1, launches.get())
    }

    @Test
    fun hathHealthRegistryIgnoresMalformedJsonWithoutThrowing() {
        val registry = HathNodeHealthRegistry()
        registry.importPersistentJson("not-json-at-all")
        registry.importPersistentJson("[1,2,3]")
        registry.importPersistentJson("{\"clusters\":\"bad\",\"clientIds\":123}")
        assertEquals(0, registry.activeCooledClientIdsCount())
    }
}
