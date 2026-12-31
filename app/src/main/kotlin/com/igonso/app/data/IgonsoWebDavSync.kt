package com.igonso.app.data

import com.igonso.app.data.store.AndroidKeystoreCookieCipher
import com.igonso.app.data.store.AtomicJsonFileStore
import com.igonso.app.data.store.CookieCipher
import com.igonso.app.data.store.EncryptedBlobDto
import com.igonso.app.data.store.EncryptedPayload
import com.igonso.app.data.store.GalleryReadProgressDto
import com.igonso.app.data.store.IgonsoStoreJson
import com.igonso.app.data.store.PageBookmarkDto
import com.igonso.app.data.store.QuickSearchBookmarkDto
import com.igonso.app.data.store.ReadHistoryEntryDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.TimeUnit

@Serializable
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remotePath: String = "Igonso/igonso_sync_v1.json",
) {
    val isConfigured: Boolean
        get() = serverUrl.trim().startsWith("http", ignoreCase = true) && username.isNotBlank() && password.isNotBlank()

    fun resolvedFileUrl(): String {
        val base = serverUrl.trim().trimEnd('/')
        val rel = remotePath.trim().trimStart('/').ifBlank { "Igonso/igonso_sync_v1.json" }
        return "$base/$rel"
    }

    fun resolvedParentDirUrls(): List<String> {
        val base = serverUrl.trim().trimEnd('/')
        val rel = remotePath.trim().trimStart('/').ifBlank { "Igonso/igonso_sync_v1.json" }
        val parts = rel.split('/').filter { it.isNotBlank() }
        if (parts.size <= 1) return emptyList()
        val dirs = mutableListOf<String>()
        var acc = base
        for (i in 0 until parts.size - 1) {
            acc = "$acc/${parts[i]}"
            dirs += "$acc/"
        }
        return dirs
    }
}

/**
 * Credential-free two-way WebDAV sync snapshot (NEVER contains E-Hentai login cookies!).
 */
@Serializable
data class WebDavSyncSnapshot(
    val schemaVersion: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val readProgress: Map<Long, GalleryReadProgressDto> = emptyMap(),
    val readHistory: List<ReadHistoryEntryDto> = emptyList(),
    val quickSearchBookmarks: List<QuickSearchBookmarkDto> = emptyList(),
    val pageBookmarks: List<PageBookmarkDto> = emptyList(),
    val blockedTags: List<String> = emptyList(),
    val commentFilterKeywords: List<String> = emptyList(),
)

/** Pure deterministic two-way merge between local and remote sync snapshots (unit-testable on JVM). */
fun mergeWebDavSyncSnapshots(
    local: WebDavSyncSnapshot,
    remote: WebDavSyncSnapshot,
): WebDavSyncSnapshot {
    // 1. Reading progress: keep newest timestamp per gid (higher page wins ties)
    val mergedProgress = LinkedHashMap<Long, GalleryReadProgressDto>(local.readProgress)
    remote.readProgress.forEach { (gid, r) ->
        val l = mergedProgress[gid]
        if (l == null || r.updatedAtMs > l.updatedAtMs || (r.updatedAtMs == l.updatedAtMs && r.lastPage > l.lastPage)) {
            mergedProgress[gid] = r
        }
    }

    // 2. Read history: union by gid keeping newest entry, sorted by updatedAtMs desc, capped at 120
    val historyByGid = LinkedHashMap<Long, ReadHistoryEntryDto>()
    (local.readHistory + remote.readHistory).forEach { h ->
        val prev = historyByGid[h.gid]
        if (prev == null || h.updatedAtMs > prev.updatedAtMs) {
            historyByGid[h.gid] = h
        }
    }
    val mergedHistory = historyByGid.values
        .sortedByDescending { it.updatedAtMs }
        .take(120)

    // 3. Quick search bookmarks: preserve local order, union by id (keep newer metadata on conflict)
    val quickById = LinkedHashMap<String, QuickSearchBookmarkDto>()
    local.quickSearchBookmarks.forEach { quickById[it.id] = it }
    remote.quickSearchBookmarks.forEach { r ->
        val l = quickById[r.id]
        if (l == null || r.createdAtMs > l.createdAtMs) {
            quickById[r.id] = r
        }
    }
    val mergedQuick = quickById.values.take(80)

    // 4. Page bookmarks: union by (gid, pageIndex) keeping newest
    val pageByKey = LinkedHashMap<Pair<Long, Int>, PageBookmarkDto>()
    (local.pageBookmarks + remote.pageBookmarks).forEach { pb ->
        val k = pb.gid to pb.pageIndex
        val prev = pageByKey[k]
        if (prev == null || pb.createdAtMs > prev.createdAtMs) {
            pageByKey[k] = pb
        }
    }
    val mergedPages = pageByKey.values
        .sortedByDescending { it.createdAtMs }
        .take(300)

    // 5. Blocked tags & comment filters: clean union
    val mergedBlocked = (local.blockedTags + remote.blockedTags)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
    val mergedComments = (local.commentFilterKeywords + remote.commentFilterKeywords)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    return WebDavSyncSnapshot(
        schemaVersion = 1,
        updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs, System.currentTimeMillis()),
        readProgress = mergedProgress,
        readHistory = mergedHistory,
        quickSearchBookmarks = mergedQuick,
        pageBookmarks = mergedPages,
        blockedTags = mergedBlocked,
        commentFilterKeywords = mergedComments,
    )
}

/** Hardware Keystore AES-256-GCM store for WebDAV credentials (never plaintext on disk). */
class EncryptedWebDavConfigStore(
    file: File,
    private val cipher: CookieCipher = AndroidKeystoreCookieCipher(alias = "igonso_webdav_cfg_aes_gcm_v1"),
) {
    private val blobStore = AtomicJsonFileStore(file, EncryptedBlobDto.serializer())

    fun load(): WebDavConfig {
        val blob = blobStore.readOrNull() ?: return WebDavConfig()
        return runCatching {
            val iv = Base64.getDecoder().decode(blob.iv)
            val ct = Base64.getDecoder().decode(blob.ct)
            val plain = cipher.decrypt(EncryptedPayload(iv, ct), AAD)
            IgonsoStoreJson.decodeFromString(WebDavConfig.serializer(), String(plain, StandardCharsets.UTF_8))
        }.getOrDefault(WebDavConfig())
    }

    fun save(config: WebDavConfig): Boolean {
        if (config.serverUrl.isBlank() && config.username.isBlank() && config.password.isBlank()) {
            blobStore.delete()
            return true
        }
        return runCatching {
            val raw = IgonsoStoreJson.encodeToString(WebDavConfig.serializer(), config).toByteArray(StandardCharsets.UTF_8)
            val enc = cipher.encrypt(raw, AAD)
            blobStore.write(
                EncryptedBlobDto(
                    v = 1,
                    iv = Base64.getEncoder().encodeToString(enc.iv),
                    ct = Base64.getEncoder().encodeToString(enc.ciphertext),
                )
            )
        }.getOrDefault(false)
    }

    private companion object {
        val AAD = "igonso:webdav_config:v1".toByteArray(StandardCharsets.UTF_8)
    }
}

/**
 * Validates WebDAV endpoint transport safety:
 * - `https://` is always allowed.
 * - `http://` is allowed ONLY for private LAN / loopback / Tailscale CGNAT / mDNS hosts so home
 *   NAS / Alist servers (`http://192.168.x.x:5244`) work without leaking Basic Auth over public internet.
 * Returns `null` when valid, or a user-facing error message when rejected.
 */
fun validateWebDavServerUrl(rawUrl: String): String? {
    val parsed = rawUrl.trim().toHttpUrlOrNull()
        ?: return "WebDAV 地址格式无效，请以 https:// 或局域网 http:// 开头"
    if (parsed.isHttps) return null
    return if (isPrivateOrLocalWebDavHost(parsed.host)) {
        null
    } else {
        "公网 WebDAV 请使用 https:// 以防账号密码明文泄露（仅局域网/本机允许 http://）"
    }
}

internal fun isPrivateOrLocalWebDavHost(rawHost: String): Boolean {
    val h = rawHost.trim().lowercase().trim('[', ']')
    if (h.isBlank()) return false
    if (h == "localhost" || h == "127.0.0.1" || h == "::1") return true
    if (!h.contains('.') && !h.contains(':')) return true // single-label LAN hostname (e.g. `nas`, `synology`)
    if (h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") ||
        h.endsWith(".home.arpa") || h.endsWith(".internal")
    ) {
        return true
    }
    // IPv4 RFC 1918 + loopback + link-local + RFC 6598 CGNAT/Tailscale (100.64.0.0/10)
    val v4 = h.split('.')
    if (v4.size == 4) {
        val o0 = v4[0].toIntOrNull()
        val o1 = v4[1].toIntOrNull()
        val o2 = v4[2].toIntOrNull()
        val o3 = v4[3].toIntOrNull()
        if (o0 != null && o1 != null && o2 != null && o3 != null &&
            o0 in 0..255 && o1 in 0..255 && o2 in 0..255 && o3 in 0..255
        ) {
            return o0 == 10 ||
                o0 == 127 ||
                (o0 == 192 && o1 == 168) ||
                (o0 == 172 && o1 in 16..31) ||
                (o0 == 169 && o1 == 254) ||
                (o0 == 100 && o1 in 64..127)
        }
    }
    // IPv6 ULA (fc00::/7) or link-local (fe80::/10)
    if (h.contains(':')) {
        val first = h.substringBefore(':').padStart(4, '0')
        if (first.startsWith("fc") || first.startsWith("fd") || first.startsWith("fe8") ||
            first.startsWith("fe9") || first.startsWith("fea") || first.startsWith("feb")
        ) {
            return true
        }
    }
    return false
}

/** Lightweight standard OkHttp WebDAV client (compatible with 坚果云 / Nextcloud / Alist / Synology). */
class IgonsoWebDavClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .addNetworkInterceptor(
            Interceptor { chain ->
                val req = chain.request()
                val err = validateWebDavServerUrl(req.url.toString())
                if (err != null) throw IOException(err)
                chain.proceed(req)
            }
        )
        .build(),
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun authHeader(config: WebDavConfig): String =
        Credentials.basic(config.username.trim(), config.password, StandardCharsets.UTF_8)

    suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("请填写完整的 WebDAV 地址、账号和应用密码"))
        }
        validateWebDavServerUrl(config.serverUrl)?.let { err ->
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        runCatching {
            val baseUrl = config.serverUrl.trim().trimEnd('/') + "/"
            val req = Request.Builder()
                .url(baseUrl)
                .method("PROPFIND", ByteArray(0).toRequestBody(null))
                .header("Authorization", authHeader(config))
                .header("Depth", "0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code in 200..299 || resp.code == 207) {
                    "连接成功 (HTTP ${resp.code})"
                } else if (resp.code == 401 || resp.code == 403) {
                    throw IOException("认证失败 (HTTP ${resp.code})，请检查用户名或应用专用密码")
                } else {
                    throw IOException("服务器返回 HTTP ${resp.code}")
                }
            }
        }
    }

    private fun ensureParentDirectories(config: WebDavConfig) {
        val auth = authHeader(config)
        for (dirUrl in config.resolvedParentDirUrls()) {
            val req = Request.Builder()
                .url(dirUrl)
                .method("MKCOL", ByteArray(0).toRequestBody(null))
                .header("Authorization", auth)
                .build()
            runCatching { httpClient.newCall(req).execute().close() }
        }
    }

    suspend fun downloadSnapshot(config: WebDavConfig): Result<WebDavSyncSnapshot?> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("请先配置 WebDAV 服务器信息"))
        }
        validateWebDavServerUrl(config.serverUrl)?.let { err ->
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        runCatching {
            val req = Request.Builder()
                .url(config.resolvedFileUrl())
                .get()
                .header("Authorization", authHeader(config))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                when {
                    resp.code == 404 -> null
                    resp.code == 401 || resp.code == 403 -> throw IOException("WebDAV 认证失败 (HTTP ${resp.code})")
                    !resp.isSuccessful -> throw IOException("拉取云端同步失败 (HTTP ${resp.code})")
                    else -> {
                        val body = resp.body.string()
                        if (body.isBlank()) null
                        else IgonsoStoreJson.decodeFromString(WebDavSyncSnapshot.serializer(), body)
                    }
                }
            }
        }
    }

    suspend fun uploadSnapshot(config: WebDavConfig, snapshot: WebDavSyncSnapshot): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("请先配置 WebDAV 服务器信息"))
        }
        validateWebDavServerUrl(config.serverUrl)?.let { err ->
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        runCatching {
            ensureParentDirectories(config)
            val json = IgonsoStoreJson.encodeToString(WebDavSyncSnapshot.serializer(), snapshot)
            val req = Request.Builder()
                .url(config.resolvedFileUrl())
                .put(json.toRequestBody(jsonMediaType))
                .header("Authorization", authHeader(config))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    throw IOException("WebDAV 认证失败 (HTTP ${resp.code})")
                }
                if (!resp.isSuccessful && resp.code != 201 && resp.code != 204) {
                    throw IOException("上传云端同步失败 (HTTP ${resp.code})")
                }
            }
        }
    }
}
