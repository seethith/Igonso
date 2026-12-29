package com.igonso.eh

import com.igonso.eh.network.DohPacketParser
import com.igonso.eh.network.EhDohDns
import com.igonso.eh.network.builtinEhDohServers
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class DohPacketParserAndDnsTest {

    @Test
    fun buildAndParseDnsQueryResponse() {
        val query = DohPacketParser.buildQueryPacket("e-hentai.org", DohPacketParser.TYPE_A)
        assertTrue(query.size > 12)

        // Minimal synthetic DNS A response for e-hentai.org -> 104.20.134.21 (TTL 300)
        val response = byteArrayOf(
            0x00, 0x00, // ID
            0x81.toByte(), 0x80.toByte(), // QR=1, RD=1, RA=1, rcode=0
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x01, // ANCOUNT=1
            0x00, 0x00, // NSCOUNT=0
            0x00, 0x00, // ARCOUNT=0
            // Question: 8 e-hentai 3 org 0, QTYPE=A, QCLASS=IN
            8, 'e'.code.toByte(), '-'.code.toByte(), 'h'.code.toByte(), 'e'.code.toByte(),
            'n'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(), 'i'.code.toByte(),
            3, 'o'.code.toByte(), 'r'.code.toByte(), 'g'.code.toByte(), 0,
            0x00, 0x01, 0x00, 0x01,
            // Answer: pointer to offset 12 (0xC00C), TYPE=A, CLASS=IN, TTL=300, RDLENGTH=4, IP
            0xC0.toByte(), 0x0C,
            0x00, 0x01,
            0x00, 0x01,
            0x00, 0x00, 0x01, 0x2C,
            0x00, 0x04,
            104, 20, 134.toByte(), 21,
        )

        val records = DohPacketParser.parse(response, DohPacketParser.TYPE_A)
        assertEquals(1, records.size)
        assertEquals("104.20.134.21", records.first().address.hostAddress)
        assertEquals(300L, records.first().ttlSeconds)
    }

    @Test
    fun customHostsOverrideWinsImmediatelyWithoutNetwork() {
        val dns = EhDohDns(
            dohEnabledProvider = { true },
            dohServerProvider = { builtinEhDohServers.first() },
            customHostsProvider = {
                mapOf(
                    "exhentai.org" to listOf("178.175.128.252"),
                    "*.ehgt.org" to listOf("104.20.135.21"),
                )
            },
            fallbackSystemDns = Dns { throw AssertionError("Should not fall back to system DNS") },
        )

        val exIps = dns.lookup("exhentai.org")
        assertEquals(listOf("178.175.128.252"), exIps.map { it.hostAddress })

        val thumbIps = dns.lookup("s.ehgt.org")
        assertEquals(listOf("104.20.135.21"), thumbIps.map { it.hostAddress })

        val literal = dns.lookup("127.0.0.1")
        assertEquals(listOf(InetAddress.getByName("127.0.0.1")), literal)
    }
}
