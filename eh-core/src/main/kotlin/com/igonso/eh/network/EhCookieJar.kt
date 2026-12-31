package com.igonso.eh.network

import com.igonso.eh.model.EhAuthCookie
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * Deterministic security-hardened & thread-safe cookie jar for E-Hentai / ExHentai:
 * - Always injects `nw=1` (bypass offensive content warning interstitial)
 * - Injects auth cookies ONLY to E-Hentai / ExHentai control hosts (NEVER leaks secrets to `ehgt.org` CDN!)
 * - Scopes `igneous` strictly to `exhentai.org` / `*.exhentai.org` (plus localhost mock hosts)
 * - Serializes all `authCookie` updates under a lock so concurrent `Set-Cookie` headers never clobber each other
 * - Sanitizes values & filters invalid sentinels (`deleted`, `0`, `mystery`, `expired`)
 */
class EhCookieJar(
    initialCookie: EhAuthCookie = EhAuthCookie(),
    private val extraAuthHostsProvider: () -> Set<String> = { emptySet() },
    private val onCookieUpdated: (EhAuthCookie) -> Unit = {},
) : CookieJar {

    private val cookieLock = Any()

    @Volatile
    var authCookie: EhAuthCookie = sanitizeAuthCookie(initialCookie)
        private set

    private data class ScopedCookie(val value: String, val expiresAtMs: Long)
    private val extraSessionCookies = ConcurrentHashMap<String, ScopedCookie>()

    fun updateAuthCookie(cookie: EhAuthCookie, clearExtraSession: Boolean = false) {
        val clean = sanitizeAuthCookie(cookie)
        synchronized(cookieLock) {
            if (clearExtraSession) extraSessionCookies.clear()
            authCookie = clean
        }
        onCookieUpdated(clean)
    }

    fun clearAuth() {
        updateAuthCookie(EhAuthCookie(), clearExtraSession = true)
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!isEhAuthHost(url.host)) return
        val now = System.currentTimeMillis()
        var updatedToNotify: EhAuthCookie? = null
        synchronized(cookieLock) {
            var current = authCookie
            var changed = false
            for (cookie in cookies) {
                val safeValue = EhAuthCookie.sanitizeCookieValue(cookie.value)
                val isCleared = cookie.expiresAt <= now ||
                    safeValue.isBlank() ||
                    safeValue.equals("deleted", ignoreCase = true)
                when (cookie.name) {
                    "ipb_member_id" -> {
                        val next = if (isCleared || safeValue == "0") "" else safeValue
                        if (next != current.memberId) {
                            current = current.copy(memberId = next)
                            changed = true
                        }
                    }
                    "ipb_pass_hash" -> {
                        val next = if (isCleared) "" else safeValue
                        if (next != current.passHash) {
                            current = current.copy(passHash = next)
                            changed = true
                        }
                    }
                    "igneous" -> {
                        val next = if (isCleared || safeValue.equals("mystery", true) || safeValue.equals("expired", true)) "" else safeValue
                        if (next != current.igneous) {
                            current = current.copy(igneous = next)
                            changed = true
                        }
                    }
                    "sk" -> {
                        val next = if (isCleared) "" else safeValue
                        if (next != current.sk) {
                            current = current.copy(sk = next)
                            changed = true
                        }
                    }
                    "uconfig" -> {
                        val next = if (isCleared) "" else safeValue
                        if (next != current.uconfig) {
                            current = current.copy(uconfig = next)
                            changed = true
                        }
                    }
                    else -> {
                        val scopedKey = "${cookieDomainBucket(url.host)}|${cookie.name}"
                        if (isCleared) {
                            extraSessionCookies.remove(scopedKey)
                        } else {
                            extraSessionCookies[scopedKey] = ScopedCookie(safeValue, cookie.expiresAt)
                        }
                    }
                }
            }
            if (changed) {
                authCookie = current
                updatedToNotify = current
            }
        }
        updatedToNotify?.let(onCookieUpdated)
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!isEhAuthHost(url.host)) return emptyList()
        // Never leak high-sensitivity E-Hentai auth cookies over cleartext HTTP (exempt local mock loopback only).
        if (!url.isHttps && !isLoopbackHost(url.host)) return emptyList()
        val now = System.currentTimeMillis()
        val c = authCookie
        val result = mutableListOf<Cookie>()
        fun addCookie(name: String, rawValue: String) {
            val safe = EhAuthCookie.sanitizeCookieValue(rawValue)
            if (safe.isBlank()) return
            runCatching {
                val builder = Cookie.Builder()
                    .name(name)
                    .value(safe)
                    .domain(url.host)
                    .path("/")
                if (url.isHttps) builder.secure()
                builder.build()
            }.getOrNull()?.let { result += it }
        }
        addCookie("nw", "1")
        if (c.memberId.isNotBlank() && c.memberId != "0" && !c.memberId.equals("deleted", true)) {
            addCookie("ipb_member_id", c.memberId)
        }
        if (c.passHash.isNotBlank() && !c.passHash.equals("deleted", true)) {
            addCookie("ipb_pass_hash", c.passHash)
        }
        if (isExOrTestHost(url.host) &&
            c.igneous.isNotBlank() &&
            !c.igneous.equals("mystery", true) &&
            !c.igneous.equals("expired", true) &&
            !c.igneous.equals("deleted", true)
        ) {
            addCookie("igneous", c.igneous)
        }
        addCookie("sk", c.sk)
        addCookie("uconfig", c.uconfig)
        val bucket = cookieDomainBucket(url.host)
        extraSessionCookies.entries.forEach { (k, v) ->
            if (v.expiresAtMs <= now) {
                extraSessionCookies.remove(k, v)
            } else if (k.startsWith("$bucket|")) {
                addCookie(k.substringAfter('|'), v.value)
            }
        }
        return result
    }

    private fun sanitizeAuthCookie(cookie: EhAuthCookie): EhAuthCookie = EhAuthCookie(
        memberId = EhAuthCookie.sanitizeCookieValue(cookie.memberId),
        passHash = EhAuthCookie.sanitizeCookieValue(cookie.passHash),
        igneous = EhAuthCookie.sanitizeCookieValue(cookie.igneous),
        sk = EhAuthCookie.sanitizeCookieValue(cookie.sk),
        uconfig = EhAuthCookie.sanitizeCookieValue(cookie.uconfig),
    )

    private fun cookieDomainBucket(host: String): String {
        val h = host.lowercase()
        return when {
            h == "exhentai.org" || h.endsWith(".exhentai.org") -> "ex"
            h == "forums.e-hentai.org" -> "eh-forums"
            h == "e-hentai.org" || h.endsWith(".e-hentai.org") -> "eh"
            else -> h
        }
    }

    private fun isLoopbackHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "localhost" || h == "127.0.0.1" || h == "::1"
    }

    private fun isExOrTestHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "exhentai.org" ||
            h.endsWith(".exhentai.org") ||
            h == "localhost" ||
            h == "127.0.0.1" ||
            h in extraAuthHostsProvider()
    }

    private fun isEhAuthHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "e-hentai.org" || h.endsWith(".e-hentai.org") ||
            h == "exhentai.org" || h.endsWith(".exhentai.org") ||
            h == "localhost" || h == "127.0.0.1"
        ) return true
        return h in extraAuthHostsProvider()
    }
}
