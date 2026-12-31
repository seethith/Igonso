package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDirectSslSocketFactory
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.pipeline.EhNetworkScheduler
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class EhV095DirectOptimizationTest {

    @Test
    fun `hathClient attaches SNI-less SSL and cookieJar while split mode routes non-H@H origin images to controlClient`() {
        val directTransport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                sniBypassEnabled = true,
            ),
            cookieJar = EhCookieJar(EhAuthCookie(memberId = "100", passHash = "hash100")),
        )
        try {
            assertSame(directTransport.cookieJar, directTransport.hathClient.cookieJar)
            assertTrue(directTransport.hathClient.sslSocketFactory is EhDirectSslSocketFactory)
            assertSame(directTransport.hathClient, directTransport.imageClientForUrl("https://e-hentai.org/fullimg/1.jpg"))
        } finally {
            directTransport.close()
        }

        val splitTransport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT,
                proxy = EhProxyConfig(type = EhProxyType.HTTP, host = "127.0.0.1", port = 7890),
                sniBypassEnabled = true,
            ),
            cookieJar = EhCookieJar(EhAuthCookie(memberId = "100", passHash = "hash100")),
        )
        try {
            // Official non-H@H origin URL in SPLIT mode must route through proxied controlClient
            assertSame(splitTransport.controlClient, splitTransport.imageClientForUrl("https://exhentai.org/fullimg/1.jpg"))
            // H@H node in SPLIT mode stays on fast direct hathClient (with SNI-less for 3-part official CDNs)
            assertSame(splitTransport.hathClient, splitTransport.imageClientForUrl("https://abc.xyz.hath.network:443/h/img"))
            assertNotSame(splitTransport.controlClient, splitTransport.hathClient)
            assertTrue(splitTransport.hathClient.sslSocketFactory is EhDirectSslSocketFactory)
        } finally {
            splitTransport.close()
        }
    }

    @Test
    fun `scheduler yields background image streams while visible page is active in direct bandwidth-exclusive mode`() {
        val directScheduler = EhNetworkScheduler(
            totalConcurrency = 6,
            initialBackgroundConcurrency = 2,
            yieldBackgroundOnVisibleProvider = { true },
        )
        assertTrue(directScheduler.shouldYieldBackground(hasVisibleRequest = true))
        assertFalse(directScheduler.shouldYieldBackground(hasVisibleRequest = false))

        val proxyScheduler = EhNetworkScheduler(
            totalConcurrency = 6,
            initialBackgroundConcurrency = 2,
            yieldBackgroundOnVisibleProvider = { false },
        )
        assertFalse(proxyScheduler.shouldYieldBackground(hasVisibleRequest = true))
    }

    @Test
    fun `uconfig fetches and updates official image resample size while preserving other form fields`() = runBlocking {
        val server = MockWebServer()
        val selectedXr = AtomicReference("a")
        val lastPostedBody = AtomicReference("")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "POST") {
                    val body = request.body?.utf8().orEmpty()
                    lastPostedBody.set(body)
                    val xrMatch = Regex("""(?:^|&)xr=([^&]+)""").find(body)
                    if (xrMatch != null) selectedXr.set(xrMatch.groupValues[1])
                }
                val xr = selectedXr.get()
                fun chk(v: String) = if (xr == v) "checked=\"checked\"" else ""
                val html = """
                    <html><body>
                    <form id="uconfig" action="/uconfig.php" method="post">
                      <input type="hidden" name="dm" value="e" />
                      <label><input type="radio" name="uh" value="0" /> Any client</label>
                      <label><input type="radio" name="uh" value="1" checked="checked" /> Default port only</label>
                      <label><input type="radio" name="uh" value="2" /> No (Modern Browser)</label>
                      <label><input type="radio" name="xr" value="a" ${chk("a")} /> Auto</label>
                      <label><input type="radio" name="xr" value="780" ${chk("780")} /> 780x</label>
                      <label><input type="radio" name="xr" value="980" ${chk("980")} /> 980x</label>
                      <label><input type="radio" name="xr" value="1280" ${chk("1280")} /> 1280x</label>
                      <label><input type="radio" name="xr" value="1600" ${chk("1600")} /> 1600x</label>
                      <label><input type="radio" name="xr" value="2400" ${chk("2400")} /> 2400x</label>
                      <input type="submit" name="apply" value="Apply" />
                    </form>
                    </body></html>
                """.trimIndent()
                return MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/html; charset=utf-8")
                    .body(html)
                    .build()
            }
        }
        server.start()
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                baseUrlOverride = server.url("").toString().trimEnd('/'),
                dohEnabled = false,
                useBuiltinHosts = false,
            ),
            cookieJar = EhCookieJar(EhAuthCookie(memberId = "12345", passHash = "passhash123")),
        )
        try {
            val api = EhApiClient(transport)
            val initial = api.fetchAccountImageConfig()
            assertEquals(EhHathPolicy.DEFAULT_PORT_ONLY, initial.hathPolicy)
            assertEquals(EhImageResampleSize.AUTO, initial.resampleSize)

            val updated = api.updateAccountResampleSize(EhImageResampleSize.PX_1280)
            assertEquals(EhImageResampleSize.PX_1280, updated)
            val posted = lastPostedBody.get()
            assertTrue("Expected xr=1280 in POST body: $posted", posted.contains("xr=1280"))
            assertTrue("Expected preserved dm=e in POST body: $posted", posted.contains("dm=e"))
            assertTrue("Expected preserved uh=1 in POST body: $posted", posted.contains("uh=1"))
        } finally {
            transport.close()
            server.close()
        }
    }

    @Test
    fun `prefetch promoted to visible arms delayed race and penalizes slow primary loser`() = runBlocking {
        val server = MockWebServer()
        val validJpeg = ByteArray(16 * 1024) { i -> (i and 0xFF).toByte() }.apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
            this[3] = 0xE0.toByte()
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.target
                return when {
                    target.startsWith("/s/") && target.contains("nl=") -> {
                        val fastImg = server.url("/img/fast.jpg").toString()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html; charset=utf-8")
                            .body("""<html><body><img id="img" src="$fastImg"/><a id="loadfail" onclick="return nl('fast-2')"></a></body></html>""")
                            .build()
                    }
                    target.startsWith("/s/") -> {
                        val slowImg = server.url("/img/slow.jpg").toString()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html; charset=utf-8")
                            .body("""<html><body><script>var showkey="sk999";</script><img id="img" src="$slowImg"/><a id="loadfail" onclick="return nl('slow-1')"></a></body></html>""")
                            .build()
                    }
                    target == "/img/slow.jpg" -> {
                        // Stall headers long enough for promoted delayed race (250ms) to beat it!
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "image/jpeg")
                            .headersDelay(2_500L, TimeUnit.MILLISECONDS)
                            .body(Buffer().write(validJpeg))
                            .build()
                    }
                    target == "/img/fast.jpg" -> {
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "image/jpeg")
                            .body(Buffer().write(validJpeg))
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        val cacheDir = Files.createTempDirectory("igonso_v095_race_test").toFile()
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.FULL_PROXY, // non-DIRECT so background prefetch starts immediately
                proxy = EhProxyConfig(type = EhProxyType.SYSTEM),
                baseUrlOverride = server.url("").toString().trimEnd('/'),
                dohEnabled = false,
                useBuiltinHosts = false,
            ),
            cookieJar = EhCookieJar(),
        )
        val pipeline = EhReaderPipeline(
            apiClient = EhApiClient(transport),
            cacheDir = cacheDir,
            visibleDelayedRaceMs = 250L,
            visibleLoadDeadlineMs = 8_000L,
        )
        try {
            pipeline.seedGalleryDetail(
                GalleryDetail(
                    gid = 999L,
                    token = "tok999",
                    title = "Race Test",
                    pages = 2,
                    pageTokens = listOf(
                        PageTokenEntry(1, "pt11111111"),
                        PageTokenEntry(2, "pt22222222"),
                    ),
                )
            )
            // Start Page 2 as background PREFETCH first
            pipeline.onPageFocused(gid = 999L, galleryToken = "tok999", currentPage = 1, totalPages = 2)
            delay(120L)

            // Now user flips to Page 2 -> promotes existing in-flight PREFETCH to VISIBLE!
            val result = pipeline.loadVisiblePage(gid = 999L, galleryToken = "tok999", pageIndex = 2)
            assertEquals(validJpeg.size.toLong(), result.bytes)
            assertTrue(
                "Promoted prefetch must trigger delayed rescue race",
                pipeline.metricsSnapshot().delayedRacesTriggered >= 1L,
            )
            assertTrue(
                "Winning rescue must switch via nl",
                result.nlSwitchCount >= 1,
            )
            // Slow primary node must be recorded as stalled in hathHealth!
            val stats = transport.hathHealth.snapshot()
            assertTrue(
                "Slow primary loser must be penalized with stall >= 1, stats=$stats",
                stats.any { it.stallCount >= 1 },
            )
        } finally {
            pipeline.close()
            transport.close()
            server.close()
            cacheDir.deleteRecursively()
        }
    }
}
