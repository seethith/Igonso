package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhDiagnosticReportFormatter
import com.igonso.eh.network.EhDirectSslSocketFactory
import com.igonso.eh.network.EhDnsResolutionSource
import com.igonso.eh.network.EhDohDns
import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.network.EhIpHealthRanker
import com.igonso.eh.network.builtinEhDohServers
import com.igonso.eh.protocol.EhApiClient
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class EhDirectConnectAndDiagnosticsTest {

    @Test
    fun builtinHostsAndPoisonIpGuardRescuePoisonedDnsResponses() {
        assertTrue(EhBuiltinHosts.isLikelyPoisonedForEh("exhentai.org", "202.160.128.16"))
        assertTrue(EhBuiltinHosts.isLikelyPoisonedForEh("exhentai.org", "199.59.149.202"))
        assertFalse(EhBuiltinHosts.isLikelyPoisonedForEh("exhentai.org", "178.175.132.22"))
        assertFalse(EhBuiltinHosts.isLikelyPoisonedForEh("e-hentai.org", "172.66.140.62"))

        // Even when built-in hosts is turned off, if system DNS returns classic poisoned IPs,
        // EhDohDns intercepts them and falls back to built-in authoritative IPs!
        val poisonedSystemDns = Dns { _ ->
            listOf(
                InetAddress.getByName("202.160.128.16"),
                InetAddress.getByName("199.59.149.202"),
            )
        }
        val dns = EhDohDns(
            dohEnabledProvider = { false },
            dohServerProvider = { builtinEhDohServers.first() },
            useBuiltinHostsProvider = { false },
            fallbackSystemDns = poisonedSystemDns,
        )

        val resolved = dns.lookup("exhentai.org")
        val ips = resolved.map { it.hostAddress }
        assertFalse("Poisoned IP must never be returned", "202.160.128.16" in ips)
        assertFalse("Poisoned IP must never be returned", "199.59.149.202" in ips)
        assertTrue("Should rescue with built-in ExHentai origin IPs", "178.175.132.22" in ips)

        val trace = dns.lastTraceFor("exhentai.org")
        assertNotNull(trace)
        assertEquals(EhDnsResolutionSource.POISON_FALLBACK_BUILTIN, trace!!.source)
        assertEquals(listOf("202.160.128.16", "199.59.149.202"), trace.rejectedPoisonIps)
    }

    @Test
    fun hathNetworkHostsBypassOverseasDohAndUseFastLocalDns() {
        val fastLocalDns = Dns { _ -> listOf(InetAddress.getByName("114.249.20.175")) }
        val dns = EhDohDns(
            dohEnabledProvider = { true },
            // Even with an unreachable DoH URL, *.hath.network MUST NOT stall on DoH!
            dohServerProvider = {
                com.igonso.eh.network.DohServer(
                    id = "broken",
                    name = "Unreachable",
                    displayUrl = "https://192.0.2.1/dns-query",
                )
            },
            useBuiltinHostsProvider = { true },
            fallbackSystemDns = fastLocalDns,
        )

        val t0 = System.nanoTime()
        val ips = dns.lookup("aqhhhyj.ppgwqilzmutq.hath.network")
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertEquals(listOf("114.249.20.175"), ips.map { it.hostAddress })
        assertTrue("H@H DNS should resolve instantaneously without DoH timeout, took ${elapsedMs}ms", elapsedMs < 300L)
        assertEquals(EhDnsResolutionSource.HATH_FAST_DNS, dns.lastTraceFor("aqhhhyj.ppgwqilzmutq.hath.network")?.source)

        // Any *.ehgt.org subdomain resolves from built-in live pool in 0ms
        val ehgtIps = dns.lookup("s.ehgt.org").map { it.hostAddress }
        assertTrue("185.132.132.79" in ehgtIps)
    }

    @Test
    fun hathRegistryBlacklistsDeadClustersAndClientIdsAcrossPages() {
        val reg = com.igonso.eh.network.HathNodeHealthRegistry()
        // Simulate 3 distinct nodes in the same dead ISP cluster (*.ptlgbgdifuha.hath.network) failing
        reg.recordFailure("https://shnsfhl.ptlgbgdifuha.hath.network:10721/h/1", reloadNl = "52895-499542")
        reg.recordFailure("https://qsleliv.ptlgbgdifuha.hath.network:20001/h/2", reloadNl = "52896-499542")
        reg.recordFailure("https://smyjxlp.ptlgbgdifuha.hath.network:30004/h/3", reloadNl = "52897-499542")

        // Brand-new unseen host in the SAME dead cluster is immediately cooled down!
        assertTrue(reg.isCooledDown("https://brandnew.ptlgbgdifuha.hath.network:9999/h/4"))
        // Different host sharing failed Client ID `52895` is also cooled down!
        assertTrue(reg.isCooledDown("https://other.healthyzone.hath.network:443/h/5", reloadNl = "52895-999999"))
        // Healthy cluster with fresh Client ID is NOT cooled down
        assertFalse(reg.isCooledDown("https://qnhrmin.kyqmseuwemwu.hath.network:44300/h/6", reloadNl = "77777-1"))
        assertTrue(reg.cooledClustersSnapshot().any { it.clusterKey == "ptlgbgdifuha.hath.network" })

        // Verify JSON persistence across app restarts
        val json = reg.exportPersistentJson()
        val restored = com.igonso.eh.network.HathNodeHealthRegistry()
        val importedCount = restored.importPersistentJson(json)
        assertTrue(importedCount >= 4) // 1 cluster + 3 Client IDs
        assertTrue(restored.isCooledDown("https://anynew.ptlgbgdifuha.hath.network:1234/h/x"))
        assertTrue(restored.isCooledDown("https://other.good.hath.network:443/h/y", reloadNl = "52895-111"))

        // Official 3-part European sprite CDN hosts must NEVER be blacklisted even after repeated failures!
        assertTrue(EhBuiltinHosts.isOfficialSpriteHathCdn("zurswtyclg.hath.network"))
        assertTrue(EhBuiltinHosts.isOfficialSpriteHathCdn("praogxqcch.hath.network"))
        assertFalse(EhBuiltinHosts.isOfficialSpriteHathCdn("ozdppdc.qwppnkanmmvu.hath.network"))
        repeat(5) {
            reg.recordFailure("https://zurswtyclg.hath.network/c2/abc/123-0.webp")
        }
        assertFalse(reg.isCooledDown("https://zurswtyclg.hath.network/c2/abc/123-0.webp"))
    }

    @Test
    fun galleryDetailUrlOmitsNwSessionSoPreviewPaginationWorks() {
        val builder = com.igonso.eh.protocol.EhUrlBuilder { EhNetworkConfig() }
        val p1 = builder.galleryDetailUrl(4435062L, "09b8d50d57", previewPage = 1)
        assertTrue(p1.contains("p=1"))
        assertFalse("nw=session breaks E-Hentai p= pagination", p1.contains("nw=session"))
    }

    @Test
    fun ipHealthRankerPromotesFastIpsAndDemotesFailedIps() {
        val ranker = EhIpHealthRanker()
        val ipA = InetAddress.getByName("178.175.132.22")
        val ipB = InetAddress.getByName("178.175.132.20")
        val ipC = InetAddress.getByName("178.175.129.254")

        ranker.recordFailure("178.175.132.22")
        ranker.recordSuccess("178.175.129.254", 120L)
        ranker.recordSuccess("178.175.132.20", 380L)

        val sorted = ranker.sortAddresses(listOf(ipA, ipB, ipC)).map { it.hostAddress }
        assertEquals(listOf("178.175.129.254", "178.175.132.20", "178.175.132.22"), sorted)
    }

    @Test
    fun directSslSocketFactoryOmitsSniOnlyForSupportedEhDomains() {
        val factory = EhDirectSslSocketFactory(sniBypassEnabledProvider = { true })
        assertTrue(factory.shouldOmitSni("exhentai.org"))
        assertTrue(factory.shouldOmitSni("e-hentai.org"))
        assertTrue(factory.shouldOmitSni("ehgt.org"))
        assertTrue(factory.shouldOmitSni("api.e-hentai.org"))
        assertTrue(factory.shouldOmitSni("zurswtyclg.hath.network"))
        assertFalse(factory.shouldOmitSni("shnsfhl.ptlgbgdifuha.hath.network"))
        assertFalse(factory.shouldOmitSni("github.com"))

        val disabled = EhDirectSslSocketFactory(sniBypassEnabledProvider = { false })
        assertFalse(disabled.shouldOmitSni("exhentai.org"))
    }

    @Test
    fun diagnosticRecorderCapturesTracesAndSanitizesReportSecrets() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html")
                .body("<html><body><table class=\"itg\"></table></body></html>")
                .build()
        )
        server.start()
        try {
            val transport = EhDualChannelTransport(
                EhNetworkConfig(
                    routingMode = EhRoutingMode.DIRECT_DOH,
                    dohEnabled = false,
                    baseUrlOverride = server.url("/").toString().trimEnd('/'),
                )
            )
            val api = EhApiClient(transport)
            val probe = api.probeControlPlane()
            assertTrue(probe.reachable)

            val traces = transport.diagnostics.snapshot()
            assertTrue("EventListener should have recorded the probe call", traces.isNotEmpty())
            val first = traces.first()
            assertEquals("CONTROL", first.channel)
            assertEquals(200, first.httpCode)
            assertTrue(first.connectedIp.isNotBlank())

            val secretCookie = EhAuthCookie(
                memberId = "123456",
                passHash = "SUPER_SECRET_PASS_HASH",
                igneous = "SUPER_SECRET_IGNEOUS",
            )
            val report = EhDiagnosticReportFormatter.buildMarkdownReport(
                appVersion = "0.1.0-test",
                deviceSummary = "TestPhone Android 15",
                config = transport.config,
                authCookie = secretCookie,
                matrixResults = emptyList(),
                traces = traces,
                hathNodes = emptyList(),
                metrics = null,
            )
            assertTrue(report.contains("Igonso 深度诊断测试报告"))
            assertTrue(report.contains("loggedIn=`true`"))
            assertFalse("passHash must NEVER leak into exported report", report.contains("SUPER_SECRET_PASS_HASH"))
            assertFalse("igneous must NEVER leak into exported report", report.contains("SUPER_SECRET_IGNEOUS"))
        } finally {
            server.close()
        }
    }
}
