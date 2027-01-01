package com.igonso.app.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

const val IGONSO_GITHUB_REPO_URL = "https://github.com/seethith/Igonso"
const val IGONSO_GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/seethith/Igonso/releases/latest"

data class AppReleaseInfo(
    val version: String,
    val tagName: String,
    val name: String,
    val notes: String,
    val htmlUrl: String,
    val downloadUrl: String?,
    val publishedAt: String,
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(
        val latestVersion: String? = null,
        val detailMessage: String = "当前已经是最新版本。",
    ) : AppUpdateState
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateState
    data class Error(val message: String) : AppUpdateState
}

/** Strips leading `v`/`V` and build suffixes such as `-debug`, `-release`, `+41`. */
fun normalizeVersionString(raw: String): String {
    val trimmed = raw.trim().removePrefix("v").removePrefix("V")
    return trimmed.substringBefore('-').substringBefore('+').trim()
}

/**
 * Compares two semantic version strings (e.g. `"v1.0.10"` vs `"1.0.2-debug"`).
 * Returns `> 0` when [remote] is newer than [current], `0` when equal, `< 0` when older.
 */
fun compareSemanticVersions(remote: String, current: String): Int {
    val remoteParts = normalizeVersionString(remote)
        .split('.')
        .mapNotNull { seg -> seg.takeWhile(Char::isDigit).toIntOrNull() }
    val currentParts = normalizeVersionString(current)
        .split('.')
        .mapNotNull { seg -> seg.takeWhile(Char::isDigit).toIntOrNull() }
    if (remoteParts.isEmpty() && currentParts.isEmpty()) {
        return normalizeVersionString(remote).compareTo(normalizeVersionString(current))
    }
    val maxLen = maxOf(remoteParts.size, currentParts.size)
    for (i in 0 until maxLen) {
        val r = remoteParts.getOrElse(i) { 0 }
        val c = currentParts.getOrElse(i) { 0 }
        if (r != c) return r.compareTo(c)
    }
    return 0
}

/** Parses GitHub `/releases/latest` JSON payload into [AppReleaseInfo]. */
fun parseGithubReleaseJson(rawJson: String): AppReleaseInfo {
    val root = JsonParser.parseString(rawJson).asJsonObject
    val tagName = root.optString("tag_name").orEmpty().trim()
    val version = normalizeVersionString(tagName).ifBlank { tagName }
    val name = root.optString("name").orEmpty().trim().ifBlank { tagName.ifBlank { "新版本" } }
    val notes = root.optString("body").orEmpty().trim()
    val htmlUrl = root.optString("html_url").orEmpty().trim()
        .takeIf { it.startsWith("https://", ignoreCase = true) }
        ?: "$IGONSO_GITHUB_REPO_URL/releases"
    val publishedAt = root.optString("published_at").orEmpty().trim()

    var fallbackApkUrl: String? = null
    var preferredReleaseApkUrl: String? = null
    val assets = root.get("assets")?.takeIf { it.isJsonArray }?.asJsonArray
    if (assets != null) {
        for (el in assets) {
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val assetName = obj.optString("name").orEmpty().lowercase()
            val url = obj.optString("browser_download_url").orEmpty().trim()
            if (!url.startsWith("https://", ignoreCase = true)) continue
            if (assetName.endsWith(".apk")) {
                if (fallbackApkUrl == null) fallbackApkUrl = url
                if ("release" in assetName && "debug" !in assetName) {
                    preferredReleaseApkUrl = url
                    break
                }
            }
        }
    }

    return AppReleaseInfo(
        version = version,
        tagName = tagName.ifBlank { "v$version" },
        name = name,
        notes = notes,
        htmlUrl = htmlUrl,
        downloadUrl = preferredReleaseApkUrl ?: fallbackApkUrl,
        publishedAt = publishedAt,
    )
}

private fun JsonObject.optString(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString

/**
 * Isolated GitHub Releases update checker:
 * uses a clean OkHttpClient with zero E-Hentai cookies and strict HTTPS enforcement.
 */
object IgonsoUpdateChecker {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                if (!req.url.isHttps) {
                    throw IOException("已拒绝非 HTTPS 重定向：${req.url.host}")
                }
                chain.proceed(req)
            }
            .build()
    }

    suspend fun checkLatestRelease(currentVersion: String): AppUpdateState = withContext(Dispatchers.IO) {
        val cleanCurrent = normalizeVersionString(currentVersion).ifBlank { "0.0.0" }
        val request = Request.Builder()
            .url(IGONSO_GITHUB_LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "Igonso/$cleanCurrent")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> AppUpdateState.UpToDate(
                        detailMessage = "当前已经是最新版本（GitHub 仓库暂未发布正式 Release）。",
                    )
                    403 -> AppUpdateState.Error("GitHub API 请求频率受限，请稍后再试或直接访问仓库。")
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        if (body.isBlank()) {
                            AppUpdateState.Error("检查更新失败：GitHub 返回内容为空。")
                        } else {
                            val release = parseGithubReleaseJson(body)
                            if (release.version.isBlank()) {
                                AppUpdateState.UpToDate(detailMessage = "当前已经是最新版本。")
                            } else if (compareSemanticVersions(release.version, cleanCurrent) > 0) {
                                AppUpdateState.UpdateAvailable(release)
                            } else {
                                AppUpdateState.UpToDate(
                                    latestVersion = release.version,
                                    detailMessage = "当前已经是最新版本。",
                                )
                            }
                        }
                    }
                    else -> AppUpdateState.Error("检查更新失败（HTTP ${response.code}）。")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            AppUpdateState.Error("检查更新失败：无法连接 GitHub（${err.message?.take(60) ?: err::class.java.simpleName}）")
        }
    }
}
