package com.igonso.eh

import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.pipeline.EhBodyStallFetcher
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * End-to-end MockWebServer3 verification of the Igonso :eh-core backend engine:
 * - Stage 0 lazy ptoken preview page fetching
 * - Stage 1 showkey bootstrap + ultra-fast api.php `showpage` JSON path
 * - Stage 2 Body-Stall watchdog triggering automatic `?nl=` H@H node switch & node cooldown
 * - Proactive cooldown skipping + in-flight deduplication + disk cache hits + Benchmark report
 */
class EhApiClientAndPipelineMockTest {

    private lateinit var controlServer: MockWebServer
    private lateinit var slowHathServer: MockWebServer
    private lateinit var fastHathServer: MockWebServer
    private lateinit var cacheDir: File

    private val htmlSinglePageHits = AtomicInteger()
    private val showpageApiHits = AtomicInteger()
    private val fastHathHits = AtomicInteger()
    private val slowHathHits = AtomicInteger()
    private val detailPage1Hits = AtomicInteger()

    @Before
    fun setUp() {
        cacheDir = Files.createTempDirectory("igonso_eh_test").toFile()
        controlServer = MockWebServer()
        slowHathServer = MockWebServer()
        fastHathServer = MockWebServer()

        val fakeImageBytes = ByteArray(140 * 1024) { idx -> (idx % 251).toByte() }

        // Slow/stalled H@H node: drips only 4 KB/sec -> triggers Body-Stall watchdog rapidly
        slowHathServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                slowHathHits.incrementAndGet()
                return MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body(Buffer().write(fakeImageBytes))
                    .throttleBody(4 * 1024L, 1L, TimeUnit.SECONDS)
                    .build()
            }
        }

        // Fast H@H node: full speed
        fastHathServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                fastHathHits.incrementAndGet()
                return MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body(Buffer().write(fakeImageBytes))
                    .build()
            }
        }

        slowHathServer.start()
        fastHathServer.start()

        val slowUrl = slowHathServer.url("/h/slow/page.jpg").toString()
        val fastUrl = fastHathServer.url("/h/fast/page.jpg").toString()

        controlServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.target
                return when {
                    target.startsWith("/g/999001/tok999/") && target.contains("p=1") -> {
                        detailPage1Hits.incrementAndGet()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body(
                                """
                                <html><body>
                                  <h1 id="gn">Test Gallery</h1>
                                  <div id="gdd"><table><tr><td class="gdt1">Length:</td><td class="gdt2">25 pages</td></tr></table></div>
                                  <table class="ptt"><tr><td><a href="?p=0">1</a></td><td><a href="?p=1">2</a></td></tr></table>
                                  <div id="gdt">
                                    <a href="/s/a100000021/999001-21"><img src="/t21.jpg"/></a>
                                  </div>
                                </body></html>
                                """.trimIndent()
                            )
                            .build()
                    }
                    target.startsWith("/g/999001/tok999/") -> {
                        val links = (1..20).joinToString("\n") { p ->
                            val hex = "a1%08x".format(p)
                            """<a href="/s/$hex/999001-$p"><img src="/t$p.jpg"/></a>"""
                        }
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body(
                                """
                                <html><body>
                                  <h1 id="gn">Test Gallery</h1>
                                  <div id="gdd"><table><tr><td class="gdt1">Length:</td><td class="gdt2">25 pages</td></tr></table></div>
                                  <table class="ptt"><tr><td><a href="?p=0">1</a></td><td><a href="?p=1">2</a></td></tr></table>
                                  <div id="gdt">$links</div>
                                </body></html>
                                """.trimIndent()
                            )
                            .build()
                    }
                    target.startsWith("/s/") -> {
                        htmlSinglePageHits.incrementAndGet()
                        // If ?nl= is present, return the fast H@H node!
                        val hasNl = target.contains("nl=")
                        // Page 2 initially points to slow H@H node to test Body-Stall auto-nl rescue
                        val imgSrc = if (!hasNl && target.contains("-2")) slowUrl else fastUrl
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body(
                                """
                                <html><head><script>var showkey="sk_mock_01";</script></head><body>
                                  <div id="i2">1200 x 1700</div>
                                  <img id="img" src="$imgSrc" />
                                  <a id="loadfail" onclick="return nl('nl_rescue_42')">reload</a>
                                </body></html>
                                """.trimIndent()
                            )
                            .build()
                    }
                    target == "/api.php" -> {
                        val body = request.body?.utf8().orEmpty()
                        if (body.contains("\"showpage\"")) {
                            showpageApiHits.incrementAndGet()
                            val isPage2 = body.contains("\"page\":2")
                            val isPage3 = body.contains("\"page\":3")
                            // Page 2 and Page 3 are initially assigned the slow H@H node
                            val assignedUrl = if (isPage2 || isPage3) slowUrl else fastUrl
                            val json = """
                                {
                                  "i3": "<img id=\"img\" src=\"$assignedUrl\" />",
                                  "i6": "<a id=\"loadfail\" onclick=\"return nl('nl_from_showpage')\">reload</a>",
                                  "x": 1280,
                                  "y": 1920
                                }
                            """.trimIndent()
                            MockResponse.Builder()
                                .code(200)
                                .addHeader("Content-Type", "application/json")
                                .body(json)
                                .build()
                        } else {
                            MockResponse.Builder()
                                .code(200)
                                .addHeader("Content-Type", "application/json")
                                .body("""{"gmetadata":[{"gid":999001,"token":"tok999","title":"GData Title","category":"Doujinshi","filecount":"25","rating":"4.90","tags":["language:chinese"]}]}""")
                                .build()
                        }
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        controlServer.start()
    }

    @After
    fun tearDown() {
        controlServer.close()
        slowHathServer.close()
        fastHathServer.close()
        cacheDir.deleteRecursively()
    }

    @Test
    fun fullThreeStagePipelineWithShowpageAndBodyStallAutoNlSwitch() = runBlocking {
        val baseUrl = controlServer.url("/").toString().trimEnd('/')
        val transport = EhDualChannelTransport(
            EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                dohEnabled = false,
                baseUrlOverride = baseUrl,
            )
        )
        val api = EhApiClient(transport)
        val fastStallFetcher = EhBodyStallFetcher(
            clientProvider = { transport.hathClient },
            headersTimeoutMs = 3_000L,
            bodyStallGraceMs = 350L,
            bodyStallMinBytesPerSec = 32L * 1024L,
            bodyStallMinRemainingBytes = 32L * 1024L,
        )
        val pipeline = EhReaderPipeline(
            apiClient = api,
            cacheDir = cacheDir,
            totalNetworkConcurrency = 4,
            backgroundNetworkConcurrency = 1,
            fetcher = fastStallFetcher,
        )

        try {
            // 1. Seed detail page 0 (pages 1..20)
            val detail = api.fetchGalleryDetail(999001L, "tok999", 0)
            pipeline.seedGalleryDetail(detail)
            assertEquals(20, detail.pageTokens.size)

            // 2. Page 1 bootstraps showkey via HTML -> fast H@H node
            val p1 = pipeline.loadVisiblePage(999001L, "tok999", 1)
            assertFalse(p1.fromDiskCache)
            assertEquals(0, p1.nlSwitchCount)
            assertEquals("sk_mock_01", api.cachedShowkey(999001L))

            // 3. Page 2 uses api.php `showpage` JSON! Gets slow H@H node -> Body-Stall watchdog trips -> auto `?nl=` switches to fast H@H!
            val p2 = pipeline.loadVisiblePage(999001L, "tok999", 2)
            assertEquals(1, p2.nlSwitchCount)
            assertTrue("Slow node should have been hit once before stall rescue", slowHathHits.get() >= 1)
            assertTrue("showpage JSON API should have been used", showpageApiHits.get() >= 1)
            assertTrue(
                "Slow H@H node should now be in cooldown",
                transport.hathHealth.isCooledDown(slowHathServer.url("/h/slow/page.jpg").toString()),
            )

            // 4. Page 3 is also assigned slow H@H by showpage, but because that node is already cooled down,
            // pipeline PROACTIVELY triggers `?nl=` without wasting time hitting the slow node again!
            val slowHitsBeforeP3 = slowHathHits.get()
            val p3 = pipeline.loadVisiblePage(999001L, "tok999", 3)
            assertEquals(1, p3.nlSwitchCount)
            assertEquals("Proactive cooldown skip should avoid hitting slow node", slowHitsBeforeP3, slowHathHits.get())

            // 5. Stage 0 lazy preview page fetch: page 21 triggers p=1 detail fetch automatically
            val p21 = pipeline.loadVisiblePage(999001L, "tok999", 21)
            assertEquals(1, detailPage1Hits.get())
            assertTrue(p21.file.exists())

            // 6. Disk cache hit on repeat page 1 load (0ms, no extra H@H hit)
            val fastHitsBeforeCache = fastHathHits.get()
            val p1Cached = pipeline.loadVisiblePage(999001L, "tok999", 1)
            assertTrue(p1Cached.fromDiskCache)
            assertEquals(fastHitsBeforeCache, fastHathHits.get())

            // 7. In-flight deduplication: 3 concurrent visible callers for page 4 only fetch H@H once
            val fastHitsBeforeDedup = fastHathHits.get()
            val concurrent = (1..3).map {
                async { pipeline.loadVisiblePage(999001L, "tok999", 4) }
            }.awaitAll()
            assertEquals(3, concurrent.size)
            assertEquals(fastHitsBeforeDedup + 1, fastHathHits.get())

            // 8. gdata batch JSON check
            val gdata = api.fetchGDataBatch(listOf(999001L to "tok999"))
            assertEquals(1, gdata.size)
            assertEquals("GData Title", gdata.first().title)

            val metrics = pipeline.metricsSnapshot()
            assertTrue(metrics.bodyStallsRescued >= 1)
            assertTrue(metrics.nlSwitches >= 2)
        } finally {
            pipeline.close()
        }
    }
}
