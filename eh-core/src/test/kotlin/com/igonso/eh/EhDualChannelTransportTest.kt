package com.igonso.eh

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.network.EhCookieJar
import com.igonso.eh.network.EhDualChannelTransport
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Proxy

class EhDualChannelTransportTest {

    @Test
    fun splitRoutingUsesProxyOnlyForControlPlaneAndDirectForHath() {
        val cfg = EhNetworkConfig(
            routingMode = EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT,
            proxy = EhProxyConfig(type = EhProxyType.HTTP, host = "127.0.0.1", port = 7890),
        )
        val transport = EhDualChannelTransport(cfg)

        // Channel A uses configured HTTP proxy
        assertEquals(Proxy.Type.HTTP, transport.controlClient.proxy?.type())
        // Channel B bypasses proxy (direct H@H connection)
        assertEquals(Proxy.NO_PROXY, transport.hathClient.proxy)

        val genBefore = transport.networkGeneration
        transport.updateConfig(cfg.copy(routingMode = EhRoutingMode.FULL_PROXY))
        assertNotEquals(genBefore, transport.networkGeneration)
        assertEquals(Proxy.Type.HTTP, transport.hathClient.proxy?.type())
    }

    @Test
    fun cookieJarInjectsAuthAndCapturesRefreshedIgneous() {
        var latest = EhAuthCookie()
        val jar = EhCookieJar(
            initialCookie = EhAuthCookie.parse("ipb_member_id=1001; ipb_pass_hash=hash_xyz; igneous=old_ig"),
            onCookieUpdated = { latest = it },
        )
        val url = "https://exhentai.org/".toHttpUrl()
        val outgoing = jar.loadForRequest(url).associate { it.name to it.value }
        assertEquals("1", outgoing["nw"])
        assertEquals("1001", outgoing["ipb_member_id"])
        assertEquals("old_ig", outgoing["igneous"])

        val serverCookie = Cookie.Builder()
            .name("igneous")
            .value("fresh_ig_999")
            .domain("exhentai.org")
            .path("/")
            .build()
        jar.saveFromResponse(url, listOf(serverCookie))
        assertEquals("fresh_ig_999", jar.authCookie.igneous)
        assertEquals("fresh_ig_999", latest.igneous)
        assertTrue(jar.authCookie.hasExAccess)
    }
}
