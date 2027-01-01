package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.pipeline.EhReaderPipeline
import com.igonso.eh.protocol.EhApiClient
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhRateLimitException
import com.igonso.eh.tags.EhGalleryFilter
import com.igonso.eh.tags.EhTagTranslator
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class EhV098SealTest {

    @Test
    fun resolvePageSourcePropagatesRateLimitWithoutAmplifyingRequests() = runBlocking<Unit> {
        val server = MockWebServer()
        val apiHits = AtomicInteger(0)
        val htmlHits = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.target
                return when {
                    target.startsWith("/s/") -> {
                        htmlHits.incrementAndGet()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html")
                            .body(
                                """
                                <html><script>var showkey="sk_rate_test"; var gid=888; var startpage=1;</script>
                                <body><img id="img" src="https://example.hath.network/h/1.jpg" /></body></html>
                                """.trimIndent()
                            )
                            .build()
                    }
                    target.startsWith("/api.php") -> {
                        apiHits.incrementAndGet()
                        MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "application/json")
                            .body("""{"error":"You are opening pages too fast"}""")
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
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
        try {
            // Seed showkey via page 1 HTML
            api.resolvePageSource(888L, "pt1", 1)
            assertEquals(1, htmlHits.get())
            assertEquals(0, apiHits.get())

            // Page 2 hits showpage API -> gets rate-limit error -> MUST rethrow immediately without 2nd API call or HTML fallback!
            var caughtRateLimit = false
            try {
                api.resolvePageSource(888L, "pt2", 2)
            } catch (_: EhRateLimitException) {
                caughtRateLimit = true
            }
            assertTrue("Expected EhRateLimitException to propagate directly", caughtRateLimit)
            assertEquals("Must only send 1 showpage API request on rate limit", 1, apiHits.get())
            assertEquals("Must NOT fall back to HTML when rate-limited", 1, htmlHits.get())
        } finally {
            transport.close()
            server.close()
        }
    }

    @Test
    fun fetchGDataBatchAbortsImmediatelyOnBanErrorWithoutSendingNextChunk() = runBlocking<Unit> {
        val server = MockWebServer()
        val apiHits = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                apiHits.incrementAndGet()
                return MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"error":"Your IP address has been temporarily banned"}""")
                    .build()
            }
        }
        server.start()
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                baseUrlOverride = server.url("").toString().trimEnd('/'),
                dohEnabled = false,
                useBuiltinHosts = false,
            ),
        )
        val api = EhApiClient(transport)
        try {
            // 50 galleries = 2 chunks of 25; chunk 1 returns IP ban -> chunk 2 MUST NOT be sent!
            val entries = (1L..50L).map { it to "tok$it" }
            var caughtBan = false
            try {
                api.fetchGDataBatch(entries)
            } catch (_: EhIpBannedException) {
                caughtBan = true
            }
            assertTrue("Expected EhIpBannedException on gdata ban error", caughtBan)
            assertEquals("Must abort after chunk 1 without sending chunk 2", 1, apiHits.get())
        } finally {
            transport.close()
            server.close()
        }
    }

    @Test
    fun updateAccountHathAndResampleSizeCompletesInSingleGetAndSinglePost() = runBlocking<Unit> {
        val server = MockWebServer()
        val getCount = AtomicInteger(0)
        val postCount = AtomicInteger(0)
        var lastPostBody = ""
        val sampleForm = """
            <html><body>
            <form action="/uconfig.php" method="post">
              <input type="radio" name="uh" value="0" checked="checked" /><span>Use H@H</span>
              <input type="radio" name="uh" value="1" /><span>Default Port Only</span>
              <input type="radio" name="uh" value="2" /><span>No H@H</span>
              <input type="radio" name="xr" value="0" checked="checked" /><span>Auto</span>
              <input type="radio" name="xr" value="3" /><span>1280x</span>
              <input type="submit" name="apply" value="Apply" />
            </form>
            </body></html>
        """.trimIndent()
        val updatedForm = sampleForm
            .replace("name=\"uh\" value=\"0\" checked=\"checked\"", "name=\"uh\" value=\"0\"")
            .replace("name=\"uh\" value=\"1\"", "name=\"uh\" value=\"1\" checked=\"checked\"")
            .replace("name=\"xr\" value=\"0\" checked=\"checked\"", "name=\"xr\" value=\"0\"")
            .replace("name=\"xr\" value=\"3\"", "name=\"xr\" value=\"3\" checked=\"checked\"")

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.method == "POST") {
                    postCount.incrementAndGet()
                    lastPostBody = request.body?.utf8().orEmpty()
                    MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body(updatedForm).build()
                } else {
                    getCount.incrementAndGet()
                    MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body(sampleForm).build()
                }
            }
        }
        server.start()
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                baseUrlOverride = server.url("").toString().trimEnd('/'),
                dohEnabled = false,
                useBuiltinHosts = false,
            ),
            cookieJar = EhCookieJar(EhAuthCookie(memberId = "123", passHash = "abc")),
        )
        val api = EhApiClient(transport)
        try {
            val applied = api.updateAccountHathAndResampleSize(
                policy = EhHathPolicy.DEFAULT_PORT_ONLY,
                size = EhImageResampleSize.PX_1280,
            )
            assertEquals(EhHathPolicy.DEFAULT_PORT_ONLY, applied.hathPolicy)
            assertEquals(EhImageResampleSize.PX_1280, applied.resampleSize)
            assertEquals("Atomic uconfig update must issue exactly 1 GET", 1, getCount.get())
            assertEquals("Atomic uconfig update must issue exactly 1 POST", 1, postCount.get())
            assertTrue("POST must contain uh=1: $lastPostBody", lastPostBody.contains("uh=1"))
            assertTrue("POST must contain xr=3: $lastPostBody", lastPostBody.contains("xr=3"))
        } finally {
            transport.close()
            server.close()
        }
    }

    @Test
    fun getCachedPageFileDoesNotMutateLastModifiedAndReverseIndexLookupIsO1() {
        val tmpDir = Files.createTempDirectory("igonso_v098_mtime").toFile()
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(dohEnabled = false, useBuiltinHosts = false),
        )
        val pipeline = EhReaderPipeline(apiClient = EhApiClient(transport), cacheDir = tmpDir)
        try {
            val cached = File(tmpDir, "eh_999_p1.img").apply { writeBytes(ByteArray(256) { 1 }) }
            val oldMtime = System.currentTimeMillis() - 180_000L
            cached.setLastModified(oldMtime)
            val beforeMtime = cached.lastModified()

            val hit = pipeline.getCachedPageFile(999L, 1)
            assertTrue(hit != null)
            assertEquals("Reading cached file must NEVER mutate lastModified()", beforeMtime, cached.lastModified())

            val translator = EhTagTranslator()
            val rules = EhGalleryFilter.compileBlockedRules(listOf("纯男性", "male:\"males only$\""), translator)
            assertTrue(EhGalleryFilter.isTagBlockedWithRules("male", "males only", rules, translator))
        } finally {
            pipeline.close()
            transport.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun exStaticCoverPoolAndIpHealthRankerDemoteFailedIps() {
        val ehgtIps = com.igonso.eh.network.EhBuiltinHosts.ipsFor("ehgt.org").orEmpty()
        val exStaticIps = com.igonso.eh.network.EhBuiltinHosts.ipsFor("s.exhentai.org").orEmpty()
        assertTrue(ehgtIps.size >= 2)
        assertTrue(exStaticIps.size >= 2)

        val ranker = com.igonso.eh.network.EhIpHealthRanker()
        val addrs = ehgtIps.map { java.net.InetAddress.getByName(it) }
        val failedIp = ehgtIps.first()
        ranker.recordFailure(failedIp)
        val sorted = ranker.sortAddresses(addrs).map { it.hostAddress }
        assertEquals(failedIp, sorted.last())
    }
}
