package com.igonso.eh

import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDualChannelTransport
import okhttp3.Dns
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EhDynamicPoolAndSocks5DnsTest {

    @After
    fun tearDown() {
        EhBuiltinHosts.clearDynamicIps()
    }

    @Test
    fun `dynamic direct IP pool merges verified IPs and rejects poisoned IPs or disallowed hosts`() {
        val added = EhBuiltinHosts.mergeVerifiedDynamicIps(
            mapOf(
                "e-hentai.org" to listOf(
                    "104.20.23.154", // valid Cloudflare IP
                    "199.59.148.10", // GFW poisoned IP -> must be rejected!
                    "127.0.0.1",     // loopback poisoned IP -> must be rejected!
                    "not-an-ip",     // malformed -> must be rejected!
                ),
                "upld.e-hentai.org" to listOf("104.20.23.154"), // disallowed dynamic host -> must be rejected!
                "evil.example.com" to listOf("1.2.3.4"),        // disallowed host -> must be rejected!
            )
        )
        assertEquals(1, added)

        val ips = EhBuiltinHosts.ipsFor("e-hentai.org").orEmpty()
        assertTrue("Expected dynamic IP in pool", "104.20.23.154" in ips)
        assertTrue("Static builtin IPs must still be preserved as fallback", "172.66.140.62" in ips)
        assertFalse("Poisoned IP must never enter pool", "199.59.148.10" in ips)
        assertFalse("Loopback IP must never enter pool", "127.0.0.1" in ips)

        // Frontend subdomains inherit dynamic pool cleanly, while upld.e-hentai.org keeps its dedicated upload IPs
        assertTrue("104.20.23.154" in EhBuiltinHosts.ipsFor("forums.e-hentai.org").orEmpty())
        val upldIps = EhBuiltinHosts.ipsFor("upld.e-hentai.org").orEmpty()
        assertTrue(upldIps.isNotEmpty())
        assertFalse("Cloudflare frontend dynamic IP must never pollute upld.e-hentai.org", "104.20.23.154" in upldIps)
        assertTrue(EhBuiltinHosts.snapshotDynamicIps().keys == setOf("e-hentai.org"))
    }

    @Test
    fun `proxied DNS keeps SYSTEM for HTTP and SYSTEM proxies while protecting SOCKS5 against DNS poisoning`() {
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(routingMode = EhRoutingMode.DIRECT_DOH),
            cookieJar = EhCookieJar(),
        )
        try {
            val httpCfg = EhNetworkConfig(
                routingMode = EhRoutingMode.FULL_PROXY,
                proxy = EhProxyConfig(type = EhProxyType.HTTP, host = "127.0.0.1", port = 7890),
            )
            assertSame(Dns.SYSTEM, transport.dnsForProxiedClient(httpCfg))

            val sysCfg = EhNetworkConfig(
                routingMode = EhRoutingMode.FULL_PROXY,
                proxy = EhProxyConfig(type = EhProxyType.SYSTEM),
            )
            assertSame(Dns.SYSTEM, transport.dnsForProxiedClient(sysCfg))

            val socksCfg = EhNetworkConfig(
                routingMode = EhRoutingMode.FULL_PROXY,
                proxy = EhProxyConfig(type = EhProxyType.SOCKS5, host = "127.0.0.1", port = 1080),
            )
            val socksDns = transport.dnsForProxiedClient(socksCfg)
            assertNotSame(Dns.SYSTEM, socksDns)

            // Local proxy host resolves via SYSTEM without hitting DoH; e-hentai.org resolves via anti-poisoning dohDns
            val localAddrs = socksDns.lookup("localhost")
            assertTrue(localAddrs.isNotEmpty())
            val ehAddrs = socksDns.lookup("e-hentai.org").mapNotNull { it.hostAddress }
            assertTrue(ehAddrs.any { it == "172.66.140.62" || it == "172.66.132.196" })
        } finally {
            transport.close()
        }
    }

    @Test
    fun `dynamic IP pool prepends fresh verified IPs when full and supports dead-host replacement`() {
        val initialTwelve = (1..12).map { "104.20.23.$it" }
        assertEquals(12, EhBuiltinHosts.mergeVerifiedDynamicIps(mapOf("e-hentai.org" to initialTwelve)))
        assertEquals(1, EhBuiltinHosts.mergeVerifiedDynamicIps(mapOf("ehgt.org" to listOf("104.20.24.1"))))

        // Adding a 13th fresh IP must prepend it and evict the oldest (104.20.23.12), NEVER drop the fresh IP!
        val added = EhBuiltinHosts.mergeVerifiedDynamicIps(mapOf("e-hentai.org" to listOf("104.20.23.99")))
        assertEquals(1, added)
        val afterMerge = EhBuiltinHosts.snapshotDynamicIps()["e-hentai.org"].orEmpty()
        assertEquals(12, afterMerge.size)
        assertEquals("104.20.23.99", afterMerge.first())
        assertFalse("Oldest entry should be evicted", "104.20.23.12" in afterMerge)

        // Dead-host replacement replaces ONLY the dead host without touching healthy hosts
        val replaced = EhBuiltinHosts.replaceDynamicIpsForHosts(mapOf("e-hentai.org" to listOf("104.20.25.10")))
        assertEquals(1, replaced)
        assertEquals(listOf("104.20.25.10"), EhBuiltinHosts.snapshotDynamicIps()["e-hentai.org"])
        assertEquals(listOf("104.20.24.1"), EhBuiltinHosts.snapshotDynamicIps()["ehgt.org"])
    }

    @Test
    fun `resolveViaDohBypassingBuiltin respects disabled DoH setting`() {
        val transport = EhDualChannelTransport(
            initialConfig = EhNetworkConfig(
                routingMode = EhRoutingMode.DIRECT_DOH,
                dohEnabled = false,
            ),
            cookieJar = EhCookieJar(),
        )
        try {
            assertTrue(transport.dohDns.resolveViaDohBypassingBuiltin("e-hentai.org").isEmpty())
        } finally {
            transport.close()
        }
    }

    @Test
    fun `eh-core cleartext guard allows only loopback and hath network hosts`() {
        assertTrue(EhDualChannelTransport.isAllowedCleartextHost("localhost"))
        assertTrue(EhDualChannelTransport.isAllowedCleartextHost("127.0.0.1"))
        assertTrue(EhDualChannelTransport.isAllowedCleartextHost("abc.xyz.hath.network"))
        assertFalse(EhDualChannelTransport.isAllowedCleartextHost("e-hentai.org"))
        assertFalse(EhDualChannelTransport.isAllowedCleartextHost("exhentai.org"))
        assertFalse(EhDualChannelTransport.isAllowedCleartextHost("192.168.1.10"))
    }
}
