package com.igonso.eh

import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.pipeline.EhBodyStallFetcher
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

class EhAntiPingPongAndPtokenTest {

    private lateinit var controlServer: MockWebServer
    private lateinit var deadHath1: MockWebServer
    private lateinit var deadHath2: MockWebServer
    private lateinit var fastHath: MockWebServer
    private lateinit var cacheDir: File
    private val recordedSinglePageTargets = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        cacheDir = Files.createTempDirectory("igonso_pingpong_test").toFile()
        controlServer = MockWebServer()
        deadHath1 = MockWebServer()
        deadHath2 = MockWebServer()
        fastHath = MockWebServer()

        val imgBytes = ByteArray(100 * 1024) { (it % 251).toByte() }
        deadHath1.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder().code(502).build()
        }
        deadHath2.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder().code(503).build()
        }
        fastHath.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(imgBytes))
                .build()
        }
        deadHath1.start()
        deadHath2.start()
        fastHath.start()

        val dead1Url = deadHath1.url("/h/dead1/p.jpg").toString()
        val dead2Url = deadHath2.url("/h/dead2/p.jpg").toString()
        val fastUrl = fastHath.url("/h/fast/p.jpg").toString()

        controlServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.target
                return when {
                    target.startsWith("/g/888001/tok888/") && target.contains("p=1") -> {
                        // 40-per-page gallery: p=1 has pages 41..80
                        val links = (41..60).joinToString("\n") { p ->
                            val hex = "b2%08x".format(p)
                            """<a href="/s/$hex/888001-$p"><img src="/t$p.jpg"/></a>"""
                        }
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body("""<html><body><h1 id="gn">40-Stride Gallery</h1><div id="gdd"><table><tr><td class="gdt1">Length:</td><td class="gdt2">60 pages</td></tr></table></div><div id="gdt">$links</div></body></html>""")
                            .build()
                    }
                    target.startsWith("/g/888001/tok888/") -> {
                        // p=0 has 40 items (1..40)
                        val links = (1..40).joinToString("\n") { p ->
                            val hex = "b2%08x".format(p)
                            """<a href="/s/$hex/888001-$p"><img src="/t$p.jpg"/></a>"""
                        }
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body("""<html><body><h1 id="gn">40-Stride Gallery</h1><div id="gdd"><table><tr><td class="gdt1">Length:</td><td class="gdt2">60 pages</td></tr></table></div><div id="gdt">$links</div></body></html>""")
                            .build()
                    }
                    target.startsWith("/s/") -> {
                        recordedSinglePageTargets.add(target)
                        val hasNl1 = target.contains("nl=nl_dead_1")
                        val hasNl2 = target.contains("nl=nl_dead_2")
                        val (imgSrc, nextNl) = when {
                            hasNl1 && hasNl2 -> fastUrl to "nl_fast_3"
                            hasNl1 -> dead2Url to "nl_dead_2"
                            else -> dead1Url to "nl_dead_1"
                        }
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body(
                                """
                                <html><head><script>var showkey="sk_anti_pp";</script></head><body>
                                  <a id="next" href="/s/b200000029/888001-41">next</a>
                                  <img id="img" src="$imgSrc" />
                                  <a id="loadfail" onclick="return nl('$nextNl')">reload</a>
                                </body></html>
                                """.trimIndent()
                            )
                            .build()
                    }
                    target == "/api.php" -> {
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "application/json")
                            .body(
                                """
                                {
                                  "i3": "<a onclick=\"return load_image(42, 'b20000002a')\"><img id=\"img\" src=\"$fastUrl\" /></a>",
                                  "i6": "<a id=\"loadfail\" onclick=\"return nl('nl_ok')\">reload</a>",
                                  "x": 1000,
                                  "y": 1400
                                }
                                """.trimIndent()
                            )
                            .build()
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
        deadHath1.close()
        deadHath2.close()
        fastHath.close()
        cacheDir.deleteRecursively()
    }

    @Test
    fun cumulativeNlChainPreventsDeadNodePingPongAndHarvestsShowpagePtokens() = runBlocking {
        val baseUrl = controlServer.url("/").toString().trimEnd('/')
        val transport = EhDualChannelTransport(
            EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                dohEnabled = false,
                baseUrlOverride = baseUrl,
            )
        )
        val api = EhApiClient(transport)
        val pipeline = EhReaderPipeline(
            apiClient = api,
            cacheDir = cacheDir,
            fetcher = EhBodyStallFetcher(clientProvider = { transport.hathClient }),
        )
        try {
            // 1. Load page 1: dead1 -> ?nl=nl_dead_1 (dead2) -> ?nl=nl_dead_1&nl=nl_dead_2 (fast!)
            val p1 = pipeline.loadVisiblePage(888001L, "tok888", 1)
            assertEquals(2, p1.nlSwitchCount)
            assertEquals(listOf("nl_dead_1", "nl_dead_2"), p1.nlChain)
            assertTrue(
                "Final retry URL must carry BOTH nl params cumulatively",
                recordedSinglePageTargets.any { it.contains("nl=nl_dead_1") && it.contains("nl=nl_dead_2") },
            )

            // 2. Page 41 ptoken was harvested for FREE from Page 1's #next link, and Page 41's
            // showpage JSON harvests Page 42's ptoken (`b20000002a`) for FREE!
            val p41 = pipeline.loadVisiblePage(888001L, "tok888", 41)
            assertTrue(p41.resolvedViaShowpage)
            val p42Token = pipeline.ensurePageToken(888001L, "tok888", 42)
            assertEquals("b20000002a", p42Token)

            // 3. Jumping to page 55 on a 40-per-page gallery self-heals p=1 fetch accurately
            val p55Token = pipeline.ensurePageToken(888001L, "tok888", 55)
            assertEquals("b200000037", p55Token)
        } finally {
            pipeline.close()
        }
    }

    @Test
    fun showkeySingleFlightPreventsConcurrentHtmlStorm() = runBlocking {
        val baseUrl = controlServer.url("/").toString().trimEnd('/')
        val transport = EhDualChannelTransport(
            EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                dohEnabled = false,
                baseUrlOverride = baseUrl,
            )
        )
        val api = EhApiClient(transport)
        recordedSinglePageTargets.clear()

        // Fire 5 concurrent resolvePageSource calls on a cold gallery (no showkey yet)
        val jobs = (1..5).map { p ->
            async {
                api.resolvePageSource(888001L, "b2%08x".format(p), p)
            }
        }
        val results = jobs.map { it.await() }
        assertEquals(5, results.size)
        // Exactly 1 call should have hit HTML `/s/...` to bootstrap showkey; the other 4 used showpage JSON!
        assertEquals(1, recordedSinglePageTargets.size)
        assertEquals(4, results.count { it.resolvedViaShowpageApi })
    }

    @Test
    fun official3PartSpriteCdnEnablesSniLessWhile4PartHathKeepsStandardSni() {
        assertTrue(com.igonso.eh.network.EhBuiltinHosts.isOfficialSpriteHathCdn("zurswtyclg.hath.network"))
        assertTrue(com.igonso.eh.network.EhBuiltinHosts.supportsSniLessDirect("zurswtyclg.hath.network"))
        assertTrue(com.igonso.eh.network.EhBuiltinHosts.supportsSniLessDirect("sunvxqrqcj.hath.network"))
        assertTrue(!com.igonso.eh.network.EhBuiltinHosts.isOfficialSpriteHathCdn("shnsfhl.ptlgbgdifuha.hath.network"))
        assertTrue(!com.igonso.eh.network.EhBuiltinHosts.supportsSniLessDirect("shnsfhl.ptlgbgdifuha.hath.network"))
    }

    @Test
    fun delayedVisibleRaceAdvancesSourceOnDualFailureWithoutReplayingNodeB() = runBlocking {
        // Use a slow-failing primary mock so delayed visible race fires at 50ms, both primary & secondary fail,
        // and verify outer loop advances to node C (`nl=nl_r1&nl=nl_r2`) instead of replaying node B!
        val slowDead1 = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse.Builder()
                        .code(502)
                        .headersDelay(250L, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .build()
            }
            start()
        }
        val customControl = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val target = request.target
                    return when {
                        target.startsWith("/g/888002/") -> MockResponse(
                            body = """<html><head><title>Race Test</title></head><body>
                               <h1 id="gn">Race Test</h1>
                               <div id="gdd"><table><tr><td class="gdt1">Length:</td><td class="gdt2">1 pages</td></tr></table></div>
                               <div id="gdt"><a href="/s/aa00000001/888002-1"><div></div></a></div>
                               </body></html>""".trimIndent()
                        )
                        target.startsWith("/s/aa00000001/888002-1") -> {
                            recordedSinglePageTargets.add(target)
                            val (imgUrl, nl) = when {
                                target.contains("nl=nl_r1") && target.contains("nl=nl_r2") ->
                                    fastHath.url("/img/ok.jpg").toString() to "nl_fast"
                                target.contains("nl=nl_r1") ->
                                    deadHath2.url("/img/bad2.jpg").toString() to "nl_r2"
                                else ->
                                    slowDead1.url("/img/bad1.jpg").toString() to "nl_r1"
                            }
                            MockResponse(
                                body = """<html><body><script>var showkey="sk_race";</script>
                                   <img id="img" src="$imgUrl" />
                                   <a id="loadfail" onclick="return nl('$nl')">Reload</a>
                                   </body></html>""".trimIndent()
                            )
                        }
                        else -> MockResponse(code = 404)
                    }
                }
            }
            start()
        }
        val baseUrl = customControl.url("/").toString().trimEnd('/')
        val transport = EhDualChannelTransport(
            EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                dohEnabled = false,
                baseUrlOverride = baseUrl,
            )
        )
        val pipeline = EhReaderPipeline(
            apiClient = EhApiClient(transport),
            cacheDir = cacheDir,
            visibleDelayedRaceMs = 50L,
            fetcher = EhBodyStallFetcher(clientProvider = { transport.hathClient }),
        )
        recordedSinglePageTargets.clear()
        try {
            val res = pipeline.loadVisiblePage(888002L, "tokrace", 1)
            assertEquals(listOf("nl_r1", "nl_r2"), res.nlChain)
            assertTrue(
                "Must advance to cumulative nl_r1 & nl_r2 after dual race failure",
                recordedSinglePageTargets.any { it.contains("nl=nl_r1") && it.contains("nl=nl_r2") },
            )
            // Must NOT replay `nl=nl_r1` (without nl_r2) more than once!
            val singleR1Calls = recordedSinglePageTargets.count { it.contains("nl=nl_r1") && !it.contains("nl=nl_r2") }
            assertEquals("Must not replay node B after delayed race dual failure", 1, singleR1Calls)
        } finally {
            pipeline.close()
            customControl.close()
            slowDead1.close()
        }
    }

    @Test
    fun prefetchJoinForwardsLiveStatusAndReplaysLatestStatusToVisibleCaller() = runBlocking {
        val regScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        val registry = com.igonso.eh.pipeline.EhInFlightRegistry<String, String>(regScope)
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        try {
            val prefetchJob = async {
                registry.request("p13", com.igonso.eh.pipeline.EhRequestPriority.PREFETCH, onStatus = null) { handle ->
                    handle.emitStatus("正在连接节点 alpha...")
                    started.complete(Unit)
                    release.await()
                    handle.emitStatus("节点较慢，正在抢跑备用节点...")
                    "done"
                }
            }
            started.await()
            val received = java.util.concurrent.CopyOnWriteArrayList<String>()
            val visibleJob = async {
                registry.request("p13", com.igonso.eh.pipeline.EhRequestPriority.VISIBLE, onStatus = { received.add(it) }) {
                    error("Should join existing prefetch entry!")
                }
            }
            kotlinx.coroutines.delay(50L)
            assertTrue("Visible joiner must receive replayed status immediately", received.contains("正在连接节点 alpha..."))
            release.complete(Unit)
            assertEquals("done", visibleJob.await())
            assertEquals("done", prefetchJob.await())
            assertTrue("Visible joiner must receive live subsequent status", received.contains("节点较慢，正在抢跑备用节点..."))
        } finally {
            regScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        }
    }

    @Test
    fun parseSinglePageHtmlExtractsOriginFullimgFromI6AndLoggedInOriginFallbackRescuesDeadCycle() = runBlocking {
        // 1. Verify modern E-Hentai `#i6` fullimg link is parsed (not just legacy `#i7`)
        val sampleHtml = """
            <html><body>
              <img id="img" src="https://dead.hath.network/h/abc.jpg" />
              <div id="i6">
                <div><a href="#" id="loadfail" onclick="return nl('52882-1')">Reload</a></div>
                <div><a href="https://e-hentai.org/fullimg/4435476/2/tok/orig.jpg">Download original 1280 x 1800</a></div>
              </div>
            </body></html>
        """.trimIndent()
        val parsed = com.igonso.eh.protocol.EhHtmlParser.parseSinglePageHtml(sampleHtml, 4435476L, "ab12345678", 2)
        assertEquals("https://e-hentai.org/fullimg/4435476/2/tok/orig.jpg", parsed.originUrl)

        // 2. Verify logged-in originUrl fallback ACTUALLY rescues when all H@H nodes in a 2-node cycle are dead!
        val originBytes = ByteArray(1024) { 0x42 }
        val customControl = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val target = request.target
                    return when {
                        target.startsWith("/g/888003/") -> MockResponse(
                            body = """<html><head><title>Origin Test</title></head><body>
                               <h1 id="gn">Origin Test</h1>
                               <div id="gdd"><table><tr><td class="gdt1">Length:</td><td class="gdt2">1 pages</td></tr></table></div>
                               <div id="gdt"><a href="/s/cc00000001/888003-1"><div></div></a></div>
                               </body></html>""".trimIndent()
                        )
                        target.startsWith("/s/cc00000001/888003-1") -> {
                            val (imgUrl, nl) = if (target.contains("nl=52882-1")) {
                                deadHath2.url("/img/dead2.jpg").toString() to "52883-1"
                            } else {
                                deadHath1.url("/img/dead1.jpg").toString() to "52882-1"
                            }
                            val fullImgUrl = url("/fullimg/888003/1/secret/orig.jpg").toString()
                            MockResponse(
                                body = """<html><body><script>var showkey="sk_orig";</script>
                                   <img id="img" src="$imgUrl" />
                                   <div id="i6">
                                     <a id="loadfail" onclick="return nl('$nl')">Reload</a>
                                     <a href="$fullImgUrl">Download original</a>
                                   </div>
                                   </body></html>""".trimIndent()
                            )
                        }
                        target.startsWith("/fullimg/") -> MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "image/jpeg")
                            .body(okio.Buffer().write(originBytes))
                            .build()
                        else -> MockResponse(code = 404)
                    }
                }
            }
            start()
        }
        val baseUrl = customControl.url("/").toString().trimEnd('/')
        val cookieJar = com.igonso.eh.network.EhCookieJar(
            initialCookie = com.igonso.eh.model.EhAuthCookie(memberId = "12345", passHash = "abcdef123456"),
        )
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                dohEnabled = false,
                baseUrlOverride = baseUrl,
            ),
            cookieJar = cookieJar,
        )
        // Pre-cool both H@H nodes as hard-dead (simulating persisted 12h blacklist!)
        repeat(4) {
            transport.hathHealth.recordFailure(deadHath1.url("/img/dead1.jpg").toString(), reloadNl = "52882-1")
            transport.hathHealth.recordFailure(deadHath2.url("/img/dead2.jpg").toString(), reloadNl = "52883-1")
        }
        val pipeline = EhReaderPipeline(
            apiClient = EhApiClient(transport),
            cacheDir = cacheDir,
            fetcher = EhBodyStallFetcher(clientProvider = { transport.hathClient }),
        )
        try {
            val res = pipeline.loadVisiblePage(888003L, "tokorig", 1)
            assertEquals("e-hentai-origin", res.hathNode)
            assertEquals(1024L, res.bytes)
        } finally {
            pipeline.close()
            customControl.close()
        }
    }
}
