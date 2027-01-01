package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.network.DohNxDomainException
import com.igonso.eh.network.DohPacketParser
import com.igonso.eh.network.DohServer
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDohDns
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import com.igonso.eh.protocol.EhException
import com.igonso.eh.protocol.EhHtmlParser
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhQuotaExceededException
import com.igonso.eh.protocol.EhRateLimitException
import com.igonso.eh.protocol.EhUrlBuilder
import com.igonso.eh.tags.EhTagTranslator
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.StringReader
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class EhV060OverhaulTest {

    @Test
    fun `upld hosts use dedicated direct IP pools and support SNI-less direct TLS`() {
        val ehUpldIps = EhBuiltinHosts.ipsFor("upld.e-hentai.org").orEmpty()
        val exUpldIps = EhBuiltinHosts.ipsFor("upld.exhentai.org").orEmpty()
        assertTrue("upld.e-hentai.org must have dedicated LeaseWeb upload IPs", ehUpldIps.isNotEmpty())
        assertTrue("upld.e-hentai.org must not use Cloudflare frontend IPs", "172.66.140.62" !in ehUpldIps)
        assertTrue("upld.exhentai.org must use ExHentai origin IPs", exUpldIps.isNotEmpty())
        assertTrue(EhBuiltinHosts.supportsSniLessDirect("upld.e-hentai.org"))
        assertTrue(EhBuiltinHosts.supportsSniLessDirect("upld.exhentai.org"))
        assertNotNull(EhBuiltinHosts.ipsFor("e-hentai.org"))
        assertTrue(EhBuiltinHosts.supportsSniLessDirect("exhentai.org"))

        val ehUrl = EhUrlBuilder { EhNetworkConfig(site = EhSite.E_HENTAI) }.imageLookupUrl()
        val exUrl = EhUrlBuilder { EhNetworkConfig(site = EhSite.EX_HENTAI) }.imageLookupUrl()
        assertEquals("https://upld.e-hentai.org/image_lookup.php", ehUrl)
        assertEquals("https://upld.exhentai.org/image_lookup.php", exUrl)
    }

    @Test
    fun `url builder quotes negated multi-word tags and keeps popular clean`() {
        val builder = EhUrlBuilder { EhNetworkConfig(site = EhSite.E_HENTAI) }
        val url = builder.listUrl(
            SearchQuery(
                tab = SearchTab.FRONT,
                keyword = "chinese",
                excludedTags = listOf("-full color", "-female:big breasts", "other:ai generated"),
            )
        )
        assertTrue(url.contains("-\"full%20color\"") || url.contains("-%22full+color%22") || url.contains("-%22full%20color%22"))
        assertTrue(url.contains("-female%3A%22big"))

        val popularUrl = builder.listUrl(
            SearchQuery(tab = SearchTab.POPULAR, keyword = "should_ignore", minRating = 4, nextCursor = "12345")
        )
        assertEquals("https://e-hentai.org/popular?inline_set=dm_e", popularUrl)
    }

    @Test
    fun `doh nxdomain does NOT trip global 5-minute circuit breaker`() {
        val server = MockWebServer()
        // Minimal RFC 1035 NXDOMAIN response (QR=1, rcode=3, QDCOUNT=0, ANCOUNT=0)
        val nxPacket = byteArrayOf(
            0x00, 0x00,
            0x81.toByte(), 0x83.toByte(),
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/dns-message")
                    .body(Buffer().write(nxPacket))
                    .build()
        }
        server.start()
        try {
            val endpoint = server.url("/dns-query").toString()
            val dns = EhDohDns(
                dohEnabledProvider = { true },
                dohServerProvider = { DohServer("mock", "Mock", endpoint) },
                useBuiltinHostsProvider = { false },
                enableFailover = false,
                fallbackSystemDns = okhttp3.Dns { host ->
                    if (host == "localhost" || host == "127.0.0.1") {
                        listOf(InetAddress.getByName("127.0.0.1"))
                    } else {
                        listOf(InetAddress.getByName("1.2.3.4"))
                    }
                },
            )
            repeat(5) { idx ->
                try {
                    dns.lookup("nonexistent-$idx.example.invalid")
                    fail("Expected DohNxDomainException")
                } catch (_: DohNxDomainException) {
                    // Expected
                }
            }
            assertFalse("NXDOMAIN must never trip global DoH circuit breaker", dns.isDohCircuitOpen())
        } finally {
            server.close()
        }
    }

    @Test
    fun `html parser detects 509s gif, rate limit, list favoriteSlot, nbsp language, spaced uploader, literal backslash-n, and out-of-order sprite`() {
        // 1. 509s.gif detection in both single-page HTML & showpage fragment
        val html509s = """<html><body><img id="img" src="https://ehgt.org/g/509s.gif" /></body></html>"""
        try {
            EhHtmlParser.parseSinglePageHtml(html509s, 1L, "abc", 1)
            fail("Expected EhQuotaExceededException for 509s.gif")
        } catch (_: EhQuotaExceededException) {
        }
        try {
            EhHtmlParser.parseShowpageFragments(
                i3Html = """<img id="img" src="https://exhentai.org/img/509s.gif" />""",
                i6Html = "",
                width = 0,
                height = 0,
                gid = 1L,
                ptoken = "abc",
                pageIndex = 1,
                showkey = "sk",
            )
            fail("Expected EhQuotaExceededException for showpage 509s.gif")
        } catch (_: EhQuotaExceededException) {
        }

        // 2. Rate limit dedicated exception
        try {
            EhHtmlParser.checkBlockingErrors("You are opening pages too fast.", "text/html")
            fail("Expected EhRateLimitException")
        } catch (_: EhRateLimitException) {
        }

        // 3. List favoriteSlot parsing
        val listHtml = """
            <table class="itg glte"><tbody><tr>
              <td class="gl1e"><a href="https://e-hentai.org/g/1001/aabbccdd01/"><img src="https://ehgt.org/t/a.jpg"/></a></td>
              <td class="gl2e">
                <div class="gl3e"><div class="cn">Manga</div><div id="posted_1001" style="border-color:#080;background-color:rgba(0,136,0,.1)" title="Favorites 4">2026-01-01 00:00</div><div>24 pages</div></div>
                <div class="gl4e"><div class="glink">Fav Gallery</div></div>
              </td>
            </tr></tbody></table>
        """.trimIndent()
        val parsedList = EhHtmlParser.parseGalleryList(listHtml)
        assertEquals(1, parsedList.items.size)
        assertEquals(4, parsedList.items[0].favoriteSlot)

        // 4. Out-of-order CSS sprite style
        val sprite = EhHtmlParser.parseSpriteRegion(
            "background:transparent url(https://ehgt.org/m/001/sheet.jpg) -200px -300px no-repeat; height:290px; width:200px;"
        )
        assertNotNull(sprite)
        assertEquals(200, sprite!!.width)
        assertEquals(290, sprite.height)
        assertEquals(200, sprite.x)
        assertEquals(300, sprite.y)

        // 5. Pure &nbsp; language + comment literal \n preservation
        val detailHtml = """
            <html><body>
              <h1 id="gn">Title</h1>
              <div id="gdd"><table><tr><td class="gdt1">Language:</td><td class="gdt2">Chinese&nbsp;TR</td></tr></table></div>
              <div id="cdiv"><div class="c1">
                <div class="c3">Posted on 2026-01-01 by <a>Alice</a></div>
                <div class="c6" id="comment_99">Path C:\new\test<br>Line 2</div>
              </div></div>
            </body></html>
        """.trimIndent()
        val detail = EhHtmlParser.parseGalleryDetail(detailHtml, 1001L, "aabbccdd01")
        assertEquals("Chinese", detail.language)
        assertEquals("Path C:\\new\\test\nLine 2", detail.comments.first().contentText)

        // 6. Spaced uploader in torrents
        val torrentHtml = """
            <table><tr>
              <td>Posted: 2026-01-01 12:00</td>
              <td>Size: 120.5 MiB</td>
              <td>Seeds: 5</td>
              <td>Peers: 1</td>
              <td>Downloads: 99</td>
              <td>Uploader: John Doe Smith</td>
              <td><a href="https://ehtracker.org/get/1/0123456789abcdef0123456789abcdef01234567.torrent">Pack.zip</a></td>
            </tr></table>
        """.trimIndent()
        val torrents = EhHtmlParser.parseGalleryTorrents(torrentHtml)
        assertEquals(1, torrents.size)
        assertEquals("John Doe Smith", torrents[0].uploader)
    }

    @Test
    fun `api json endpoints detect ip ban html and handle json nulls safely`() = runTest {
        val server = MockWebServer()
        val calls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val n = calls.incrementAndGet()
                return if (n == 1) {
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/html")
                        .body("Your IP address has been temporarily banned for excessive pageloads.")
                        .build()
                } else {
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "application/json")
                        .body("""{"gmetadata":[{"gid":42,"token":"abcd123456","title":"Safe","title_jpn":null,"category":"Manga","thumb":null,"uploader":null,"posted":null,"rating":null,"filecount":"12","tags":["language:chinese",null]}]}""")
                        .build()
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val transport = EhDualChannelTransport(EhNetworkConfig(baseUrlOverride = baseUrl))
            val client = EhApiClient(transport)
            try {
                client.fetchGDataBatch(listOf(42L to "abcd123456"))
                fail("Expected EhIpBannedException instead of JsonSyntaxException")
            } catch (_: EhIpBannedException) {
            }
            val list = client.fetchGDataBatch(listOf(42L to "abcd123456"))
            assertEquals(1, list.size)
            assertEquals("Safe", list[0].title)
            assertEquals("", list[0].titleJpn)
            assertEquals(12, list[0].pages)
            assertEquals("chinese", list[0].language)
        } finally {
            server.close()
        }
    }

    @Test
    fun `pipeline trips global 509 circuit and supports explicit loadOriginPage`() = runBlocking {
        val server = MockWebServer()
        val fakeImage = ByteArray(1024) { idx -> (idx % 251).toByte() }
        val mode = AtomicInteger(0) // 0 = 509 quota, 1 = origin success
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path.startsWith("/s/") -> {
                        val base = server.url("").toString().trimEnd('/')
                        val imgSrc = if (mode.get() == 0) "$base/509s.gif" else "$base/hath/p1.jpg"
                        val html = """
                            <html><script>var showkey="sk999";</script><body>
                              <img id="img" src="$imgSrc" />
                              <div id="i6"><a href="$base/fullimg/100/1">Download original</a></div>
                            </body></html>
                        """.trimIndent()
                        MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body(html).build()
                    }
                    path.startsWith("/fullimg/") -> {
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "image/jpeg")
                            .body(Buffer().write(fakeImage))
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        val tmpDir = Files.createTempDirectory("igonso_v060_test").toFile()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val cookieJar = EhCookieJar(EhAuthCookie(memberId = "123", passHash = "abc"))
            val transport = EhDualChannelTransport(
                initialConfig = EhNetworkConfig(baseUrlOverride = baseUrl),
                cookieJar = cookieJar,
            )
            val api = EhApiClient(transport)
            val quotaCallbackFired = AtomicBoolean(false)
            val pipeline = EhReaderPipeline(
                apiClient = api,
                cacheDir = tmpDir,
                onQuotaOrBanDetected = { if (it is EhQuotaExceededException) quotaCallbackFired.set(true) },
            )
            pipeline.seedGalleryDetail(
                GalleryDetail(
                    gid = 100L,
                    token = "tok100",
                    title = "Test",
                    pages = 2,
                    pageTokens = listOf(
                        PageTokenEntry(1, "pt1"),
                        PageTokenEntry(2, "pt2"),
                    ),
                )
            )

            // 1. Trigger 509s -> trips circuit breaker & fires callback
            try {
                pipeline.loadVisiblePage(100L, "tok100", 1)
                fail("Expected EhQuotaExceededException")
            } catch (_: EhQuotaExceededException) {
            }
            assertTrue(pipeline.isQuotaCircuitOpen())
            assertTrue(quotaCallbackFired.get())

            // 2. Reset & test explicit manual origin image download
            pipeline.resetQuotaAndBanCircuits()
            mode.set(1)
            val originRes = pipeline.loadOriginPage(100L, "tok100", 1)
            assertEquals("e-hentai-origin-full", originRes.hathNode)
            assertEquals(1024L, originRes.bytes)
            assertTrue(originRes.file.exists())

            // 3. Unauthenticated loadOriginPage fails cleanly
            cookieJar.clearAuth()
            try {
                pipeline.loadOriginPage(100L, "tok100", 1)
                fail("Expected login error")
            } catch (e: EhException) {
                assertTrue(e.message.orEmpty().contains("登录"))
            }
            pipeline.close()
        } finally {
            server.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `tag translator safely handles malformed json entries and ranks suggestions`() {
        val translator = EhTagTranslator()
        val malformed = """
            {
              "data": [
                "not_an_object",
                {"namespace": "female", "data": {
                  "bad_entry": null,
                  "null_name": {"name": null, "intro": "x"},
                  "custom_test_tag": {"name": "测试自定义标签", "intro": "说明"}
                }}
              ]
            }
        """.trimIndent()
        val count = translator.loadEhTagDatabaseJson(StringReader(malformed))
        assertEquals(1, count)
        assertEquals("测试自定义标签", translator.translateTag("female", "custom_test_tag"))
        val suggestions = translator.suggest("测试自定义", limit = 5)
        assertTrue(suggestions.any { it.rawName == "custom_test_tag" })
    }

    @Test
    fun `html parser extracts all non-gallery community toplists across periods`() {
        val sampleHtml = """
            <html><body><div class="ido">
              <div class="dc">
                <h2>Uploader Toplists</h2>
                <div class="tdo">
                  <h3><a href="https://e-hentai.org/toplist.php?tl=25">Yesterday</a></h3>
                  <div class="tde"><a href="https://e-hentai.org/uploader/nasu">nasu</a></div>
                  <div class="tde"><a href="https://e-hentai.org/uploader/Pillpug">Pillpug</a></div>
                </div>
                <div class="tdo">
                  <h3><a href="https://e-hentai.org/toplist.php?tl=23">Past Month</a></h3>
                  <div class="tde"><a href="https://e-hentai.org/uploader/baiheyyds2024">baiheyyds2024</a></div>
                </div>
              </div>
              <div class="dc">
                <h2>Cleanup Toplists</h2>
                <div class="tdo">
                  <h3><a href="https://e-hentai.org/toplist.php?tl=75">Yesterday</a></h3>
                  <div class="tde">sarkur01</div>
                </div>
              </div>
            </div></body></html>
        """.trimIndent()
        val parsed = EhHtmlParser.parseCommunityToplists(sampleHtml)
        val uploadersYesterday = parsed.entriesFor(
            com.igonso.eh.model.CommunityToplistCategory.UPLOADER,
            com.igonso.eh.model.ToplistPeriod.YESTERDAY,
        )
        assertEquals(2, uploadersYesterday.size)
        assertEquals("nasu", uploadersYesterday[0].name)
        assertEquals("uploader:\"nasu\"", uploadersYesterday[0].uploaderQuery)
        assertEquals("Pillpug", uploadersYesterday[1].name)

        val cleanupYesterday = parsed.entriesFor(
            com.igonso.eh.model.CommunityToplistCategory.CLEANUP,
            com.igonso.eh.model.ToplistPeriod.YESTERDAY,
        )
        assertEquals(1, cleanupYesterday.size)
        assertEquals("sarkur01", cleanupYesterday[0].name)

        // Also verify real E-Hentai 4-column horizontal table layout (All-Time | Past Year | Past Month | Yesterday)
        val tableHtml = """
            <html><body><div class="ido">
              <h2>Uploader Toplists</h2>
              <table class="tt">
                <tr>
                  <th><a href="https://e-hentai.org/toplist.php?tl=21">All-Time</a></th>
                  <th><a href="https://e-hentai.org/toplist.php?tl=22">Past Year</a></th>
                  <th><a href="https://e-hentai.org/toplist.php?tl=23">Past Month</a></th>
                  <th><a href="https://e-hentai.org/toplist.php?tl=25">Yesterday</a></th>
                </tr>
                <tr>
                  <td><a href="https://e-hentai.org/uploader/topAll">topAll</a></td>
                  <td><a href="https://e-hentai.org/uploader/topYear">topYear</a></td>
                  <td><a href="https://e-hentai.org/uploader/topMonth">topMonth</a></td>
                  <td><a href="https://e-hentai.org/uploader/topDay">topDay</a></td>
                </tr>
              </table>
            </div></body></html>
        """.trimIndent()
        val parsedTable = EhHtmlParser.parseCommunityToplists(tableHtml)
        assertEquals("topAll", parsedTable.entriesFor(com.igonso.eh.model.CommunityToplistCategory.UPLOADER, com.igonso.eh.model.ToplistPeriod.ALL_TIME).first().name)
        assertEquals("topYear", parsedTable.entriesFor(com.igonso.eh.model.CommunityToplistCategory.UPLOADER, com.igonso.eh.model.ToplistPeriod.PAST_YEAR).first().name)
        assertEquals("topMonth", parsedTable.entriesFor(com.igonso.eh.model.CommunityToplistCategory.UPLOADER, com.igonso.eh.model.ToplistPeriod.PAST_MONTH).first().name)
        assertEquals("topDay", parsedTable.entriesFor(com.igonso.eh.model.CommunityToplistCategory.UPLOADER, com.igonso.eh.model.ToplistPeriod.YESTERDAY).first().name)
    }

    @Test
    fun urlBuilderEmitsDateJumpRangeAndFavoritesSortOrder() {
        val builder = EhUrlBuilder { EhNetworkConfig() }
        val jumpUrl = builder.listUrl(
            SearchQuery(
                tab = SearchTab.FRONT,
                keyword = "language:chinese$",
                jump = "6m",
            )
        )
        assertTrue("Expected jump=6m in $jumpUrl", jumpUrl.contains("jump=6m"))

        val rangeUrl = builder.listUrl(
            SearchQuery(
                tab = SearchTab.FRONT,
                range = 42,
            )
        )
        assertTrue("Expected range=42 in $rangeUrl", rangeUrl.contains("range=42"))

        val favSortUrl = builder.favoritesUrl(
            favcat = 2,
            keyword = "touhou",
            sortOrder = com.igonso.eh.model.FavoritesSortOrder.BY_PUBLISHED,
        )
        assertTrue("Expected inline_set=fs_p in $favSortUrl", favSortUrl.contains("inline_set=fs_p"))
        assertTrue("Expected favcat=2 in $favSortUrl", favSortUrl.contains("favcat=2"))
        assertTrue("Expected f_search=touhou in $favSortUrl", favSortUrl.contains("f_search=touhou"))
    }

    @Test
    fun `searchByImage handles two-stage 302 redirect, pagination, and empty f_shash rejection`() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.target
                return when {
                    path.startsWith("/image_lookup.php") && request.bodySize == 1L -> {
                        MockResponse(
                            code = 302,
                            headers = okhttp3.Headers.headersOf(
                                "Location",
                                "/?f_shash=&fs_from=",
                            ),
                        )
                    }
                    path.startsWith("/image_lookup.php") -> {
                        MockResponse(
                            code = 302,
                            headers = okhttp3.Headers.headersOf(
                                "Location",
                                "/?f_shash=abcdef0123456789&fs_from=lookup.jpg&fs_similar=on&fs_exp=on",
                            ),
                        )
                    }
                    path.contains("f_shash=abcdef0123456789") && path.contains("next=1001") -> {
                        MockResponse(
                            code = 200,
                            body = """
                                <html><body>
                                <table class="itg"><tr>
                                  <td class="gl3c"><a href="https://e-hentai.org/g/2002/bbbb2222/"><div class="glink">Page Two Match</div></a></td>
                                </tr></table>
                                </body></html>
                            """.trimIndent(),
                        )
                    }
                    path.contains("f_shash=abcdef0123456789") -> {
                        MockResponse(
                            code = 200,
                            body = """
                                <html><body>
                                <table class="itg"><tr>
                                  <td class="gl3c"><a href="https://e-hentai.org/g/1001/aaaa1111/"><div class="glink">Page One Match</div></a></td>
                                </tr></table>
                                <a id="unext" href="https://e-hentai.org/?f_shash=abcdef0123456789&next=1001">Next &gt;</a>
                                </body></html>
                            """.trimIndent(),
                        )
                    }
                    else -> MockResponse(code = 404, body = "not found")
                }
            }
        }
        server.start()
        val baseUrl = server.url("").toString().trimEnd('/')
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(baseUrlOverride = baseUrl, sniBypassEnabled = false),
            cookieJar = EhCookieJar(),
        )
        try {
            val api = EhApiClient(transport)
            val page1 = api.searchByImage(
                imageBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()),
                fileName = "lookup.jpg",
                useSimilarity = true,
                showExpunged = true,
            )
            assertEquals(1, page1.items.size)
            assertEquals(1001L, page1.items.first().gid)
            assertEquals("1001", page1.nextCursor)
            val resolvedUrl = page1.resolvedLookupUrl
            assertNotNull(resolvedUrl)
            assertTrue(resolvedUrl!!.contains("f_shash=abcdef0123456789"))

            val page2 = api.fetchGalleryListByUrl(resolvedUrl, nextCursor = page1.nextCursor)
            assertEquals(1, page2.items.size)
            assertEquals(2002L, page2.items.first().gid)

            // Verify empty f_shash redirect produces a clear actionable error instead of silent 0 results
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = MockResponse(
                    code = 302,
                    headers = okhttp3.Headers.headersOf("Location", "/?f_shash=&fs_from="),
                )
            }
            try {
                api.searchByImage(imageBytes = byteArrayOf(1, 2, 3), fileName = "bad.jpg")
                fail("Expected EhException for empty f_shash redirect")
            } catch (e: EhException) {
                assertTrue(e.message.orEmpty().contains("未能识别"))
            }
        } finally {
            transport.close()
            server.close()
        }
    }
}
