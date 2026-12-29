package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.network.HathNodeHealthRegistry
import com.igonso.eh.pipeline.EhBodyStallFetcher
import com.igonso.eh.pipeline.EhNetworkScheduler
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import com.igonso.eh.protocol.EhException
import com.igonso.eh.protocol.EhOriginGpRequiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class EhPipelineCeilingUpgradesTest {

    @Test
    fun uconfigHathPolicyReadAndUpdatePreservesOtherFormFields() = runBlocking {
        val postedBody = AtomicReference<String>("")
        val currentVal = AtomicReference("0")
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.target.startsWith("/uconfig.php")) {
                    if (request.method == "POST") {
                        val body = request.body?.utf8().orEmpty()
                        postedBody.set(body)
                        val match = Regex("""(?:^|&)load_through_hath=([^&]+)""").find(body)
                        if (match != null) currentVal.set(match.groupValues[1])
                    }
                    val v = currentVal.get()
                    return MockResponse.Builder()
                        .code(200)
                        .addHeader("Set-Cookie", "uconfig=uh_p; Path=/")
                        .body(
                            """
                            <html><body>
                            <!-- Form 1: Profile selector form (must NOT be submitted!) -->
                            <form action="uconfig.php" method="post" id="profile_form">
                              <select name="profile_action"><option value="select" selected>Default</option></select>
                              <input type="submit" name="profile_set" value="Select" />
                            </form>
                            <!-- Form 2: Real uconfig settings form with dynamic radio name -->
                            <form action="uconfig.php" method="post" id="uconfig">
                              <input type="hidden" name="profile_name" value="Default" />
                              <input type="radio" name="load_through_hath" id="lh_0" value="0" ${if (v == "0") "checked" else ""} /><label for="lh_0">Any client (Recommended)</label>
                              <input type="radio" name="load_through_hath" id="lh_1" value="1" ${if (v == "1") "checked" else ""} /><label for="lh_1">Default port clients only</label>
                              <input type="radio" name="load_through_hath" id="lh_2" value="2" ${if (v == "2") "checked" else ""} /><label for="lh_2">No (Modern browsers only)</label>
                              <input type="checkbox" name="xr" value="1" checked />
                              <input type="submit" name="apply" value="Apply" />
                            </form>
                            </body></html>
                            """.trimIndent()
                        )
                        .build()
                }
                return MockResponse.Builder().code(404).build()
            }
        }
        server.start()
        try {
            val transport = EhDualChannelTransport(
                initialConfig = EhNetworkConfig(baseUrlOverride = server.url("/").toString().trimEnd('/')),
                cookieJar = EhCookieJar(EhAuthCookie(memberId = "123", passHash = "abc")),
            )
            val api = EhApiClient(transport)
            assertEquals(EhHathPolicy.ANY_CLIENT, api.fetchAccountHathPolicy())
            val updated = api.updateAccountHathPolicy(EhHathPolicy.DEFAULT_PORT_ONLY)
            assertEquals(EhHathPolicy.DEFAULT_PORT_ONLY, updated)
            assertTrue(postedBody.get().contains("profile_name=Default"))
            assertTrue(postedBody.get().contains("xr=1"))
            assertTrue(postedBody.get().contains("load_through_hath=1"))
            assertEquals("uh_p", transport.cookieJar.authCookie.uconfig)
        } finally {
            server.close()
        }
    }

    @Test
    fun originFallbackStreamsAndDetectsGpRequiredCircuitBreaker() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.target
                return when {
                    p.startsWith("/fullimg/gp") -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/html; charset=UTF-8")
                        .body("<html><body>Downloading original files of this gallery during peak hours requires GP, and you do not have enough.</body></html>")
                        .build()
                    p.startsWith("/fullimg/ok") -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "image/jpeg")
                        .body(Buffer().write(ByteArray(2048) { 0x42 }))
                        .build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        val tmpDir = Files.createTempDirectory("igonso_origin_test").toFile()
        try {
            val transport = EhDualChannelTransport(
                initialConfig = EhNetworkConfig(baseUrlOverride = server.url("/").toString().trimEnd('/')),
                cookieJar = EhCookieJar(EhAuthCookie(memberId = "123", passHash = "abc")),
            )
            val api = EhApiClient(transport)
            val okFile = tmpDir.resolve("ok.jpg")
            val written = api.fetchOriginImageToFile(server.url("/fullimg/ok").toString(), server.url("/").toString(), okFile)
            assertEquals(2048L, written)
            assertEquals(2048L, okFile.length())

            var caughtGp = false
            try {
                api.fetchOriginImageToFile(server.url("/fullimg/gp").toString(), server.url("/").toString(), tmpDir.resolve("gp.jpg"))
            } catch (_: EhOriginGpRequiredException) {
                caughtGp = true
            }
            assertTrue("Should detect GP required HTML rejection", caughtGp)
        } finally {
            tmpDir.deleteRecursively()
            server.close()
        }
    }

    @Test
    fun priorFailedNlDoesNotCauseZeroSwitchAbortOnFreshVisibleLoad() = runBlocking {
        val controlServer = MockWebServer()
        val deadServer = MockWebServer()
        val goodServer = MockWebServer()

        deadServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().code(500).build()
        }
        goodServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body(Buffer().write(ByteArray(1024) { 0x2A }))
                    .build()
        }
        deadServer.start()
        goodServer.start()

        var goodAvailable = false
        controlServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.target
                return when {
                    p.startsWith("/s/pt1/999-1") && !p.contains("nl=") -> MockResponse.Builder()
                        .code(200)
                        .body(
                            """
                            <html><body>
                              <img id="img" src="${deadServer.url("/img/dead")}" />
                              <a id="loadfail" onclick="return nl('111-222')">reload</a>
                            </body></html>
                            """.trimIndent()
                        )
                        .build()
                    p.startsWith("/s/pt1/999-1") && p.contains("nl=") -> MockResponse.Builder()
                        .code(200)
                        .body(
                            """
                            <html><body>
                              <img id="img" src="${if (goodAvailable) goodServer.url("/img/good") else deadServer.url("/img/dead2")}" />
                              <a id="loadfail" onclick="return nl('333-444')">reload</a>
                            </body></html>
                            """.trimIndent()
                        )
                        .build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        controlServer.start()
        val cacheDir = Files.createTempDirectory("igonso_nl_test").toFile()
        try {
            val transport = EhDualChannelTransport(
                initialConfig = EhNetworkConfig(baseUrlOverride = controlServer.url("/").toString().trimEnd('/')),
            )
            val api = EhApiClient(transport)
            val pipeline = EhReaderPipeline(apiClient = api, cacheDir = cacheDir, visibleDelayedRaceMs = 0L)
            pipeline.seedGalleryDetail(
                GalleryDetail(
                    gid = 999L,
                    token = "tok",
                    title = "Test",
                    pages = 1,
                    pageTokens = listOf(PageTokenEntry(1, "pt1")),
                )
            )
            // First attempt fails when only deadServer is available -> records '111-222' in pageFailedNls
            runCatching { pipeline.loadVisiblePage(999L, "tok", 1) }

            // Now goodServer is assigned on nl=111-222 -> fresh visible load MUST NOT short-circuit at nl×0!
            goodAvailable = true
            val res = pipeline.loadVisiblePage(999L, "tok", 1)
            assertEquals(1024L, res.bytes)
            assertTrue("Should perform at least 1 nl switch to escape dead node", res.nlSwitchCount >= 1)
        } finally {
            cacheDir.deleteRecursively()
            controlServer.close()
            deadServer.close()
            goodServer.close()
        }
    }

    @Test
    fun hathHealthAppliesShortCooldownForStallAndLongCooldownOnlyForHardDead() {
        val clock = AtomicLong(1_000_000L)
        val registry = HathNodeHealthRegistry(nowMillis = { clock.get() })

        // Slow-but-alive body stall should cool Client ID for ~4 min (NOT 6 hours!) and cluster for ~5 min (NOT 12 hours!)
        val slowUrl1 = "https://node1.slowcluster.hath.network:443/h/1.jpg"
        val slowUrl2 = "https://node2.slowcluster.hath.network:443/h/2.jpg"
        val slowUrl3 = "https://node3.slowcluster.hath.network:443/h/3.jpg"
        registry.recordBodyStall(slowUrl1, observedBytesPerSec = 20_000L, reloadNl = "55555-1")
        registry.recordBodyStall(slowUrl2, observedBytesPerSec = 18_000L, reloadNl = "55556-1")
        registry.recordBodyStall(slowUrl3, observedBytesPerSec = 15_000L, reloadNl = "55557-1")
        assertTrue(registry.isCooledDown(slowUrl1, reloadNl = "55555-1"))

        // Advance 6 minutes -> slow cluster & transient stalled Client ID MUST recover automatically!
        clock.addAndGet(6L * 60L * 1_000L)
        assertFalse(
            "Slow-alive node/cluster must recover after 6 min instead of being blacklisted for 6-12h",
            registry.isCooledDown(slowUrl1, reloadNl = "55555-1"),
        )

        // Hard-dead TCP blackhole cluster (3 hard failures, 0 successes) should stay cooled after 6 min!
        val deadUrl = "https://d1.deadcluster.hath.network:443/h/1.jpg"
        repeat(3) { registry.recordFailure(deadUrl, reloadNl = "99999-1") }
        clock.addAndGet(6L * 60L * 1_000L)
        assertTrue(registry.isHardDeadClusterOrNode(deadUrl, reloadNl = "99999-1"))
        assertTrue(registry.isCooledDown(deadUrl, reloadNl = "99999-1"))
    }

    @Test
    fun visibleDeadlineThrowsRegularEhExceptionInsteadOfCancellationException() = runBlocking {
        val slowControl = MockWebServer()
        slowControl.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder()
                    .code(200)
                    .headersDelay(2_000L, TimeUnit.MILLISECONDS)
                    .body("<html></html>")
                    .build()
        }
        slowControl.start()
        val cacheDir = Files.createTempDirectory("igonso_timeout_test").toFile()
        try {
            val transport = EhDualChannelTransport(
                initialConfig = EhNetworkConfig(baseUrlOverride = slowControl.url("/").toString().trimEnd('/')),
            )
            val pipeline = EhReaderPipeline(
                apiClient = EhApiClient(transport),
                cacheDir = cacheDir,
                visibleLoadDeadlineMs = 250L,
            )
            pipeline.seedGalleryDetail(
                GalleryDetail(gid = 777L, token = "tok", title = "Timeout", pages = 1, pageTokens = listOf(PageTokenEntry(1, "pt1")))
            )
            var thrown: Throwable? = null
            try {
                pipeline.loadVisiblePage(777L, "tok", 1)
            } catch (t: Throwable) {
                thrown = t
            } finally {
                pipeline.close()
            }
            assertNotNull(thrown)
            assertTrue("Deadline timeout must throw EhException, got $thrown", thrown is EhException)
            assertFalse("Deadline timeout must NOT leak as CancellationException", thrown is CancellationException)
        } finally {
            cacheDir.deleteRecursively()
            slowControl.close()
        }
    }

    @Test
    fun rescuePermitNeverDeadlocksWhenAllPrimarySlotsAreFull() = runBlocking {
        val scheduler = EhNetworkScheduler(totalConcurrency = 2, initialBackgroundConcurrency = 1, rescueConcurrency = 2)
        val p1 = scheduler.acquire(isVisible = { true }, hasVisibleRequest = { true })
        val p2 = scheduler.acquire(isVisible = { true }, hasVisibleRequest = { true })
        try {
            val rescue = withTimeout(200L) {
                scheduler.acquire(isVisible = { true }, hasVisibleRequest = { true }, isRescueRace = true)
            }
            rescue.close()
        } finally {
            p1.close()
            p2.close()
        }
    }

    @Test
    fun bodyStallFetcherRejectsHtmlErrorMasqueradingAsImage() = runBlocking {
        val badHath = MockWebServer()
        badHath.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body("<html><body>502 Bad Gateway</body></html>")
                    .build()
        }
        badHath.start()
        val tmpDir = Files.createTempDirectory("igonso_html_guard_test").toFile()
        try {
            val transport = EhDualChannelTransport()
            val fetcher = EhBodyStallFetcher(clientProvider = { transport.hathClient })
            val scheduler = EhNetworkScheduler(totalConcurrency = 2, initialBackgroundConcurrency = 1)
            var rejected = false
            try {
                fetcher.fetchToTempFile(
                    url = badHath.url("/img.jpg").toString(),
                    referer = "https://e-hentai.org/",
                    tempFileFactory = { File(tmpDir, "out.part") },
                    acquirePermit = { scheduler.acquire(isVisible = { true }, hasVisibleRequest = { true }) },
                    shouldPreempt = { false },
                )
            } catch (e: EhException) {
                rejected = e.message.orEmpty().contains("HTML")
            }
            assertTrue("Should reject HTML error payload masquerading as image/jpeg", rejected)
        } finally {
            tmpDir.deleteRecursively()
            badHath.close()
        }
    }

    @Test
    fun splitRoutingModeBuildsProxyFallbackClientOnlyInSplitMode() {
        val direct = EhDualChannelTransport(EhNetworkConfig(routingMode = EhRoutingMode.DIRECT_DOH))
        assertNull(direct.hathProxyFallbackClient)

        val split = EhDualChannelTransport(
            EhNetworkConfig(
                routingMode = EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT,
                proxy = EhProxyConfig(type = EhProxyType.HTTP, host = "127.0.0.1", port = 7890),
            )
        )
        assertNotNull(split.hathProxyFallbackClient)

        val full = EhDualChannelTransport(
            EhNetworkConfig(
                routingMode = EhRoutingMode.FULL_PROXY,
                proxy = EhProxyConfig(type = EhProxyType.HTTP, host = "127.0.0.1", port = 7890),
            )
        )
        assertNull(full.hathProxyFallbackClient)
    }
}
