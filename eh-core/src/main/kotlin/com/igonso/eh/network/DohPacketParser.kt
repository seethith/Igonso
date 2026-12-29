package com.igonso.eh.network

import java.net.InetAddress
import java.net.UnknownHostException

data class DohDnsRecord(
    val address: InetAddress,
    val ttlSeconds: Long,
)

/** Thrown when a healthy DoH server authoritatively reports NXDOMAIN (rcode=3). */
class DohNxDomainException(message: String) : UnknownHostException(message)

/** Strict DNS wire-format parser for RFC 8484 DoH responses. */
object DohPacketParser {
    const val CLASS_IN = 1
    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    private const val DNS_HEADER_SIZE = 12
    private const val RCODE_NXDOMAIN = 3

    fun buildQueryPacket(hostname: String, type: Int): ByteArray {
        val labels = hostname.trimEnd('.').split('.').filter { it.isNotEmpty() }
        val out = java.io.ByteArrayOutputStream()
        // Transaction ID = 0 (recommended for DoH caching), Flags = 0x0100 (RD=1), QDCOUNT=1
        out.write(byteArrayOf(0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.size > 63) {
                throw UnknownHostException("DNS label exceeds 63 bytes: $hostname")
            }
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00)
        out.write((type shr 8) and 0xff)
        out.write(type and 0xff)
        out.write(0x00)
        out.write(CLASS_IN)
        return out.toByteArray()
    }

    fun parse(bytes: ByteArray, requestedType: Int): List<DohDnsRecord> {
        if (bytes.size < DNS_HEADER_SIZE) throw UnknownHostException("DoH 响应不完整")
        val flags = bytes.u16(2)
        val rcode = flags and 0x000f
        if (rcode == RCODE_NXDOMAIN) {
            throw DohNxDomainException("DoH NXDOMAIN (rcode=3)")
        }
        if (rcode != 0) {
            throw UnknownHostException("DoH 解析失败，rcode=$rcode")
        }
        val questionCount = bytes.u16(4)
        val answerCount = bytes.u16(6)
        var offset = DNS_HEADER_SIZE
        repeat(questionCount) {
            offset = bytes.skipName(offset)
            offset += 4
            if (offset > bytes.size) throw UnknownHostException("DoH 问题段无效")
        }
        val records = mutableListOf<DohDnsRecord>()
        repeat(answerCount) {
            offset = bytes.skipName(offset)
            if (offset + 10 > bytes.size) throw UnknownHostException("DoH 回答段无效")
            val type = bytes.u16(offset)
            val recordClass = bytes.u16(offset + 2)
            val ttl = bytes.u32(offset + 4)
            val length = bytes.u16(offset + 8)
            offset += 10
            if (offset + length > bytes.size) throw UnknownHostException("DoH 地址数据无效")
            if (recordClass == CLASS_IN && type == requestedType &&
                ((type == TYPE_A && length == 4) || (type == TYPE_AAAA && length == 16))
            ) {
                records += DohDnsRecord(
                    InetAddress.getByAddress(bytes.copyOfRange(offset, offset + length)),
                    ttl,
                )
            }
            offset += length
        }
        return records
    }

    private fun ByteArray.u16(offset: Int): Int {
        if (offset < 0 || offset + 2 > size) throw UnknownHostException("DoH 响应不完整")
        return ((this[offset].toInt() and 0xff) shl 8) or (this[offset + 1].toInt() and 0xff)
    }

    private fun ByteArray.u32(offset: Int): Long {
        if (offset < 0 || offset + 4 > size) throw UnknownHostException("DoH 响应不完整")
        return ((this[offset].toLong() and 0xff) shl 24) or
            ((this[offset + 1].toLong() and 0xff) shl 16) or
            ((this[offset + 2].toLong() and 0xff) shl 8) or
            (this[offset + 3].toLong() and 0xff)
    }

    private fun ByteArray.skipName(start: Int): Int {
        var offset = start
        while (offset < size) {
            val sizeByte = this[offset].toInt() and 0xff
            when {
                sizeByte == 0 -> return offset + 1
                sizeByte and 0xc0 == 0xc0 -> {
                    if (offset + 1 >= size) throw UnknownHostException("DoH 域名压缩格式无效")
                    return offset + 2
                }
                sizeByte and 0xc0 != 0 || offset + sizeByte >= size ->
                    throw UnknownHostException("DoH 域名压缩格式无效")
                else -> offset += sizeByte + 1
            }
        }
        throw UnknownHostException("DoH 域名超出响应范围")
    }
}
