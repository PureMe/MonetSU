package com.monetcarlos.monetsu.manager

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

internal enum class UpdateChannel(val label: String, val origin: String, val repo: String, val api: String) {
    GITEE("Gitee", "https://gitee.com", "monetcarlos/monetsu", "https://gitee.com/api/v5"),
    GITHUB("GitHub", "https://github.com", "monetcarlos2026/MonetSU", "https://api.github.com");

    val releases get() = "$origin/$repo/releases"
    val latestApi get() = "$api/repos/$repo/releases/latest"
}

internal object UpdateFeed {
    private val tagPattern = Regex("v?([0-9]{1,6})\\.([0-9]{1,6})\\.([0-9]{1,6})")
    private val redirects = setOf(301, 302, 303, 307, 308)
    internal const val AUTO = "check_updates_automatically"
    internal const val CHANNEL = "update_channel"
    internal const val DAY_MS = 24 * 60 * 60 * 1000L

    data class Release(val channel: UpdateChannel, val tag: String, val version: String, val notes: String, val newer: Boolean) {
        val pageUrl get() = "${channel.releases}/tag/$tag"
        val apkUrl get() = "${channel.releases}/download/$tag/MonetSU-$version.apk"
    }

    class MissingApk(val version: String) : IOException("Release $version does not have a public APK")

    fun channel(): UpdateChannel =
        UpdateChannel.entries.firstOrNull { it.name == MonetSUSettings.getPreferences().getString(CHANNEL, null) }
            ?: UpdateChannel.GITHUB

    fun check(channel: UpdateChannel, installed: String): Release? {
        val published = runCatching { checkApi(channel, installed) }
        val info = published.getOrNull() ?: runCatching { checkPublic(channel, installed) }.getOrElse {
            throw published.exceptionOrNull() ?: it
        } ?: return null

        if (info.newer) verifyApk(info)
        return info
    }

    private fun checkApi(channel: UpdateChannel, installed: String): Release? =
        request(channel, URI.create(channel.latestApi), "application/json", api = true) { connection, code ->
            if (code == 404) return@request null
            if (code != 200) throw IOException("Release API returned HTTP $code")
            val bytes = connection.inputStream.use { stream ->
                val output = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read == -1) break
                    total += read
                    if (total > 256 * 1024) throw IOException("Release response exceeded the size limit")
                    output.write(chunk, 0, read)
                }
                output.toByteArray()
            }
            val release = JSONObject(bytes.toString(Charsets.UTF_8))
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) return@request null
            release(channel, release.getString("tag_name"), installed, release.optString("body"))
        }

    private fun checkPublic(channel: UpdateChannel, installed: String): Release? {
        val address = URI.create("${channel.releases}/latest")
        val tag = request(channel, address, "text/html") { connection, code ->
            if (code == 404) return@request null
            val path = sameOriginRedirect(address, channel, connection, code)
            val prefix = "/${channel.repo}/releases/tag/"
            if (!path.startsWith(prefix)) throw IOException("Unexpected public release path")
            path.removePrefix(prefix)
        } ?: return null
        return release(channel, tag, installed)
    }

    private fun verifyApk(info: Release) {
        val channel = info.channel
        val asset = URI.create(info.apkUrl)
        val name = asset.rawPath.substringAfterLast('/')
        request(channel, asset, "*/*", method = "HEAD") { connection, code ->
            if (code == 404) throw MissingApk(info.version)
            if (code == 200 && connection.contentType?.substringBefore(';') in
                setOf("application/vnd.android.package-archive", "application/octet-stream")
            ) return@request
            when (channel) {
                UpdateChannel.GITEE -> {
                    val path = sameOriginRedirect(asset, channel, connection, code)
                    val expected = Regex("${Regex.escape("/${channel.repo}/attach_files/")}[0-9]+/download/${Regex.escape(name)}")
                    if (!expected.matches(path)) throw IOException("Unexpected Gitee attachment")
                }
                UpdateChannel.GITHUB -> {
                    val download = redirectTarget(asset, connection, code)
                    if (download.scheme != "https" || download.rawAuthority != "release-assets.githubusercontent.com" ||
                        !download.rawPath.startsWith("/github-production-release-asset/") || download.rawFragment != null
                    ) throw IOException("Unexpected GitHub attachment")
                }
            }
        }
    }

    private fun sameOriginRedirect(address: URI, channel: UpdateChannel, connection: HttpURLConnection, code: Int): String {
        val target = redirectTarget(address, connection, code)
        if (target.scheme != "https" || target.rawAuthority != URI.create(channel.origin).rawAuthority ||
            target.rawQuery != null || target.rawFragment != null
        ) throw IOException("Unexpected update redirect")
        return target.rawPath
    }

    private fun redirectTarget(address: URI, connection: HttpURLConnection, code: Int): URI {
        if (code !in redirects) throw IOException("Unexpected release HTTP status $code")
        return address.resolve(connection.getHeaderField("Location") ?: throw IOException("Missing redirect"))
    }

    private fun <T> request(
        channel: UpdateChannel,
        address: URI,
        accept: String,
        method: String = "GET",
        api: Boolean = false,
        read: (HttpURLConnection, Int) -> T,
    ): T {
        val prefs = MonetSUSettings.getPreferences()
        val cooldownKey = "update_retry_until_${channel.name}_${if (api) "api" else "public"}"
        val now = System.currentTimeMillis()
        if (now < prefs.getLong(cooldownKey, 0L)) throw IOException("Release endpoint is in its retry interval")

        val connection = address.toURL().openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 7000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.setRequestProperty("Accept", accept)
            val code = connection.responseCode
            if (code == 403 || code == 429 || (code == 503 && connection.getHeaderField("Retry-After") != null)) {
                val receivedAt = System.currentTimeMillis()
                val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                    ?.takeIf { it >= 0 && it < (Long.MAX_VALUE - receivedAt) / 1000L }
                    ?.let { receivedAt + it * 1000L }
                    ?: connection.getHeaderFieldDate("Retry-After", 0L)
                val resetAt = connection.getHeaderField("X-RateLimit-Reset")?.trim()?.toLongOrNull()
                    ?.takeIf { it in 1..Long.MAX_VALUE / 1000L }?.times(1000L) ?: 0L
                val retryAt = maxOf(receivedAt + 60_000L, retryAfter, resetAt)
                prefs.edit().putLong(cooldownKey, retryAt).apply()
                throw IOException("Release endpoint rate limited or unavailable (HTTP $code)")
            }
            read(connection, code)
        } finally {
            connection.disconnect()
        }
    }

    private fun release(channel: UpdateChannel, tag: String, installed: String, notes: String = ""): Release? {
        val latest = tagPattern.matchEntire(tag)?.groupValues?.drop(1) ?: return null
        val current = tagPattern.matchEntire(installed)?.groupValues?.drop(1) ?: throw IOException("Unexpected installed version")
        val newer = latest.zip(current).firstNotNullOfOrNull { (available, own) ->
            available.toInt().compareTo(own.toInt()).takeIf { it != 0 }
        }?.let { it > 0 } ?: false
        return Release(channel, tag, latest.joinToString("."), notes.trim().take(1500), newer)
    }
}
