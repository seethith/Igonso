package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.pipeline.EhBodyStallFetcher
import com.igonso.eh.pipeline.EhHathBodyStallException
import com.igonso.eh.pipeline.EhNetworkPermit
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class EhV097HardeningTest {

    @Test
    fun cookieJarNeverLeaksAuthCookiesOverCleartextHttpExceptLoopback() {
        val jar = EhCookieJar(
            initialCookie = EhAuthCookie(
                memberId = "12345",
                passHash = "secret_hash_value",
                igneous = "secret_igneous",
            ),
        )
        // HTTPS e-hentai / exhentai MUST receive cookies marked Secure
        val httpsEh = jar.loadForRequest("https://e-hentai.org/".toHttpUrl())
        assertTrue(httpsEh.any { it.name == "ipb_pass_hash" && it.secure })
        val httpsEx = jar.loadForRequest("https://exhentai.org/".toHttpUrl())
        assertTrue(httpsEx.any { it.name == "igneous" && it.secure })

        // Cleartext HTTP to e-hentai / exhentai MUST receive ZERO auth cookies!
        assertTrue(jar.loadForRequest("http://e-hentai.org/".toHttpUrl()).isEmpty())
        assertTrue(jar.loadForRequest("http://exhentai.org/".toHttpUrl()).isEmpty())

        // Localhost mock loopback remains allowed for JVM MockWebServer tests
        val loopback = jar.loadForRequest("http://127.0.0.1:8080/".toHttpUrl())
        assertTrue(loopback.any { it.name == "ipb_pass_hash" && !it.secure })
    }

    @Test
    fun bodyStallFetcherPortAwareTimeoutsAndNoPostHeaderPreemption() = runBlocking<Unit> {
        val client = OkHttpClient()
        val fetcher = EhBodyStallFetcher(clientProvider = { client })

        // Standard 443 port gets generous timeout vs non-standard high port fast-fail
        val (stdHdr, stdTls) = fetcher.resolvePortAwareTimeouts("https://node.example.hath.network:443/h/abc", useRelaxed = false)
        val (hiHdr, hiTls) = fetcher.resolvePortAwareTimeouts("https://node.example.hath.network:30005/h/abc", useRelaxed = false)
        assertTrue("Standard 443 headers ($stdHdr) > high port ($hiHdr)", stdHdr > hiHdr)
        assertTrue("Standard 443 TLS ($stdTls) > high port ($hiTls)", stdTls > hiTls)

        // Verify post-header body streaming is NEVER aborted by shouldPreempt() once HTTP 200 arrives!
        val server = MockWebServer()
        val bodyBytes = ByteArray(128 * 1024) { (it % 251).toByte() }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(bodyBytes))
                .throttleBody(32 * 1024L, 150, TimeUnit.MILLISECONDS)
                .build(),
        )
        server.start()
        val tmpDir = Files.createTempDirectory("igonso_v097_preempt").toFile()
        try {
            val preemptFlag = AtomicBoolean(false)
            val downloaded = fetcher.fetchToTempFile(
                url = server.url("/h/test.jpg").toString(),
                referer = "https://e-hentai.org/",
                tempFileFactory = { File(tmpDir, "dl.part") },
                acquirePermit = { EhNetworkPermit {} },
                shouldPreempt = { preemptFlag.get() },
                onBodyProgress = { read, _, _ ->
                    // Simulate a VISIBLE page arriving mid-body: MUST NOT kill this already-streaming prefetch!
                    if (read > 0L) preemptFlag.set(true)
                },
            )
            assertEquals(bodyBytes.size.toLong(), downloaded.bytes)
            assertTrue(preemptFlag.get())
            downloaded.file.delete()
        } finally {
            server.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun bodyStallFetcherProtectsAlmostDoneStreamsViaEtaButStillAbortsSlowLongStreams() = runBlocking<Unit> {
        val server = MockWebServer()
        // 1) 80KB at ~40KB/s => ETA ~2s (<= 6.5s): protected by ETA even though < 55KB/s!
        val smallSlowPayload = ByteArray(80 * 1024) { 0x2A }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(smallSlowPayload))
                .throttleBody(20 * 1024L, 500, TimeUnit.MILLISECONDS)
                .build(),
        )
        // 2) 600KB at ~16KB/s => ETA ~35s (> 6.5s) & < 55KB/s => MUST abort via EhHathBodyStallException!
        val hugeSlowPayload = ByteArray(600 * 1024) { 0x2B }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/jpeg")
                .body(Buffer().write(hugeSlowPayload))
                .throttleBody(8 * 1024L, 500, TimeUnit.MILLISECONDS)
                .build(),
        )
        server.start()
        val tmpDir = Files.createTempDirectory("igonso_v097_eta").toFile()
        val client = OkHttpClient.Builder().readTimeout(10, TimeUnit.SECONDS).build()
        val fetcher = EhBodyStallFetcher(
            clientProvider = { client },
            bodyStallGraceMs = 800L,
            bodyStallMinBytesPerSec = 55L * 1024L,
            bodyStallMinRemainingBytes = 16L * 1024L,
        )
        try {
            val rescued = fetcher.fetchToTempFile(
                url = server.url("/h/almost_done.jpg").toString(),
                referer = "https://e-hentai.org/",
                tempFileFactory = { File(tmpDir, "small.part") },
                acquirePermit = { EhNetworkPermit {} },
                shouldPreempt = { false },
            )
            assertEquals(smallSlowPayload.size.toLong(), rescued.bytes)
            rescued.file.delete()

            var stalled = false
            try {
                fetcher.fetchToTempFile(
                    url = server.url("/h/huge_crawl.jpg").toString(),
                    referer = "https://e-hentai.org/",
                    tempFileFactory = { File(tmpDir, "huge.part") },
                    acquirePermit = { EhNetworkPermit {} },
                    shouldPreempt = { false },
                )
            } catch (_: EhHathBodyStallException) {
                stalled = true
            }
            assertTrue("Expected huge crawling stream to trigger Body-Stall", stalled)
        } finally {
            server.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun pipelineSkipsExternalOfflinePagesOnPrefetchAndEmitsResolvedDimensions() = runBlocking<Unit> {
        val server = MockWebServer()
        val imgHits = AtomicInteger(0)
        val dimWidth = AtomicInteger(0)
        val dimHeight = AtomicInteger(0)
        val fakeJpeg = ByteArray(2048) { 0x42 }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.target
                return when {
                    target.startsWith("/s/") -> {
                        val imgUrl = server.url("/h/page.jpg").toString()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body(
                                """
                                <html><script>var showkey="sk123"; var gid=777; var startpage=1;</script>
                                <body>
                                  <div id="i2"><div>1280 x 1920 :: 120.0 KiB</div></div>
                                  <img id="img" src="$imgUrl" />
                                </body></html>
                                """.trimIndent()
                            )
                            .build()
                    }
                    target.startsWith("/h/") -> {
                        imgHits.incrementAndGet()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "image/jpeg")
                            .body(Buffer().write(fakeJpeg))
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        val tmpDir = Files.createTempDirectory("igonso_v097_offline").toFile()
        val offlineP2 = File(tmpDir, "offline_p2.img").apply { writeBytes(ByteArray(1024) { 0x55 }) }
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                baseUrlOverride = server.url("").toString().trimEnd('/'),
                dohEnabled = false,
                useBuiltinHosts = false,
                sniBypassEnabled = false,
            ),
        )
        val api = EhApiClient(transport)
        val pipeline = EhReaderPipeline(
            apiClient = api,
            cacheDir = File(tmpDir, "cache").apply { mkdirs() },
            imagePrefetchCount = 1,
            metaLookaheadCount = 1,
            externalLocalFileProvider = { gid, p -> if (gid == 777L && p == 2) offlineP2 else null },
            onPageDimensionsResolved = { _, _, w, h ->
                dimWidth.set(w)
                dimHeight.set(h)
            },
        )
        try {
            pipeline.seedGalleryDetail(
                GalleryDetail(
                    gid = 777L,
                    token = "tok777",
                    title = "Test",
                    pages = 3,
                    pageTokens = listOf(
                        PageTokenEntry(1, "pt1"),
                        PageTokenEntry(2, "pt2"),
                        PageTokenEntry(3, "pt3"),
                    ),
                )
            )
            // Focus page 1 -> page 2 is already in externalLocalFileProvider, so ZERO network image hits!
            pipeline.onPageFocused(gid = 777L, galleryToken = "tok777", currentPage = 1, totalPages = 3)
            delay(350L)
            assertEquals("Page 2 offline file must not be re-fetched over network", 0, imgHits.get())

            // Resolving page 1 emits exact showpage/HTML dimensions (1280x1920)
            pipeline.ensureResolvedMeta(777L, "tok777", 1)
            assertEquals(1280, dimWidth.get())
            assertEquals(1920, dimHeight.get())
        } finally {
            pipeline.close()
            transport.close()
            server.close()
            tmpDir.deleteRecursively()
        }
    }
}
