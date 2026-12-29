package com.igonso.eh.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val DOH_SERVER_ALIDNS = "alidns"
const val DOH_SERVER_TENCENT = "tencent"
const val DOH_SERVER_CLOUDFLARE = "cloudflare"
const val DOH_SERVER_QUAD9 = "quad9"
const val DOH_SERVER_CUSTOM = "custom"

data class DohServer(
    val id: String,
    val name: String,
    val displayUrl: String,
    val endpointUrl: String = displayUrl,
    val bootstrapHost: String? = null,
    val bootstrapIps: List<String> = emptyList(),
)

val builtinEhDohServers = listOf(
    DohServer(
        id = DOH_SERVER_ALIDNS,
        name = "阿里 DNS (国内快)",
        displayUrl = "https://dns.alidns.com/dns-query",
        bootstrapHost = "dns.alidns.com",
        bootstrapIps = listOf("223.5.5.5", "223.6.6.6"),
    ),
    DohServer(
        id = DOH_SERVER_TENCENT,
        name = "腾讯 DNSPod (国内快)",
        displayUrl = "https://doh.pub/dns-query",
        bootstrapHost = "doh.pub",
        bootstrapIps = listOf("1.12.12.12", "120.53.53.53"),
    ),
    DohServer(
        id = DOH_SERVER_CLOUDFLARE,
        name = "Cloudflare 1.1.1.1",
        displayUrl = "https://cloudflare-dns.com/dns-query",
        bootstrapHost = "cloudflare-dns.com",
        bootstrapIps = listOf("1.1.1.1", "1.0.0.1"),
    ),
    DohServer(
        id = DOH_SERVER_QUAD9,
        name = "Quad9 9.9.9.9",
        displayUrl = "https://dns.quad9.net/dns-query",
        bootstrapHost = "dns.quad9.net",
        bootstrapIps = listOf("9.9.9.9", "149.112.112.112"),
    ),
)

fun resolveEhDohServer(selectedId: String, customUrl: String = ""): DohServer {
    if (selectedId == DOH_SERVER_CUSTOM) {
        val valid = customUrl.trim().toHttpUrlOrNull()?.takeIf { it.isHttps }?.toString().orEmpty()
        if (valid.isNotBlank()) {
            return DohServer(
                id = DOH_SERVER_CUSTOM,
                name = "自定义 DoH",
                displayUrl = valid,
            )
        }
    }
    return builtinEhDohServers.firstOrNull { it.id == selectedId } ?: builtinEhDohServers.first()
}
