package com.igonso.eh.network

import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * SNI-less direct TLS SSLSocketFactory for E-Hentai / ExHentai / ehgt CDN origins.
 *
 * When direct SNI bypass is active for a supported EH domain:
 * 1. Passes the connected IP literal (not the blocked hostname) to `delegate.createSocket(...)`
 *    and clears `sslParameters.serverNames = emptyList()` so neither Android Conscrypt nor JVM JSSE
 *    emits a plaintext blocked SNI in TLS ClientHello.
 * 2. Keeps the genuine platform `SSLSocket` intact (so TLS 1.3 + HTTP/2 ALPN work natively).
 * 3. Preserves FULL system CA X509TrustManager chain validation AND OkHttp's strict HostnameVerifier
 *    against the real target domain (`exhentai.org` / `e-hentai.org` / `ehgt.org`) — zero MITM downgrade.
 */
class EhDirectSslSocketFactory(
    private val sniBypassEnabledProvider: () -> Boolean,
    private val sniBypassHostPredicate: (String) -> Boolean = { EhBuiltinHosts.supportsSniLessDirect(it) },
    private val delegate: SSLSocketFactory = defaultTrustManagerAndFactory().first,
) : SSLSocketFactory() {

    fun shouldOmitSni(host: String): Boolean =
        sniBypassEnabledProvider() && sniBypassHostPredicate(host)

    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
        if (!shouldOmitSni(host)) {
            return delegate.createSocket(s, host, port, autoClose)
        }
        val ipLiteral = s.inetAddress?.hostAddress ?: "127.0.0.1"
        val sslSocket = delegate.createSocket(s, ipLiteral, port, autoClose) as SSLSocket
        stripSniFromParameters(sslSocket)
        return sslSocket
    }

    override fun createSocket(host: String, port: Int): Socket {
        val target = if (shouldOmitSni(host)) InetAddress.getByName(host).hostAddress else host
        val sslSocket = delegate.createSocket(target, port) as SSLSocket
        if (shouldOmitSni(host)) stripSniFromParameters(sslSocket)
        return sslSocket
    }

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket {
        val target = if (shouldOmitSni(host)) InetAddress.getByName(host).hostAddress else host
        val sslSocket = delegate.createSocket(target, port, localHost, localPort) as SSLSocket
        if (shouldOmitSni(host)) stripSniFromParameters(sslSocket)
        return sslSocket
    }

    override fun createSocket(host: InetAddress, port: Int): Socket {
        val sslSocket = delegate.createSocket(host, port) as SSLSocket
        if (sniBypassEnabledProvider()) stripSniFromParameters(sslSocket)
        return sslSocket
    }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket {
        val sslSocket = delegate.createSocket(address, port, localAddress, localPort) as SSLSocket
        if (sniBypassEnabledProvider()) stripSniFromParameters(sslSocket)
        return sslSocket
    }

    private fun stripSniFromParameters(socket: SSLSocket) {
        runCatching {
            val params = socket.sslParameters
            params.serverNames = emptyList()
            socket.sslParameters = params
        }
    }

    companion object {
        fun defaultTrustManagerAndFactory(): Pair<SSLSocketFactory, X509TrustManager> {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            val trustManager = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf(trustManager), null)
            return ctx.socketFactory to trustManager
        }
    }
}
