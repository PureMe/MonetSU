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

    data class Release(val tag: String, val version: String, val notes: String, val newer: Boolean)

    fun channel(): UpdateChannel =
        UpdateChannel.entries.firstOrNull { it.name == MonetSUSettings.getPreferences().getString(CHANNEL, null) }
            ?: UpdateChannel.GITHUB

    fun check(channel: UpdateChannel, installed: String): Release? {
        val published = runCatching { checkApi(channel, installed) }
        if (channel != UpdateChannel.GITEE || published.getOrNull()?.newer == true) return published.getOrThrow()
        val fallback = runCatching { checkGiteePublic(channel, installed) }
        return fallback.getOrDefault(null) ?: published.getOrElse { throw fallback.exceptionOrNull() ?: it }
    }

    private fun checkApi(channel: UpdateChannel, installed: String): Release? =
        request(URI.create(channel.latestApi), "application/json") { connection, code ->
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
            val info = release(release.getString("tag_name"), installed, release.optString("body")) ?: return@request null
            val assets = release.optJSONArray("assets") ?: return@request null
            val name = apkName(info.version)
            (0 until assets.length()).firstNotNullOfOrNull { index ->
                val asset = assets.optJSONObject(index)
                info.takeIf {
                    asset?.optString("name") == name &&
                        asset.optString("browser_download_url") == "${channel.releases}/download/${info.tag}/$name"
                }
            }
        }

    private fun checkGiteePublic(channel: UpdateChannel, installed: String): Release? {
        val address = URI.create("${channel.releases}/latest")
        val tag = request(address, "text/html") { connection, code ->
            if (code == 404) return@request null
            val path = sameOriginRedirect(address, channel, connection, code)
            val prefix = "/${channel.repo}/releases/tag/"
            if (!path.startsWith(prefix)) throw IOException("Unexpected Gitee release path")
            path.removePrefix(prefix)
        } ?: return null
        val info = release(tag, installed) ?: return null
        val name = apkName(info.version)
        val asset = URI.create("${channel.releases}/download/$tag/$name")
        return request(asset, "*/*", "HEAD") { connection, code ->
            if (code == 404) return@request null
            val path = sameOriginRedirect(asset, channel, connection, code)
            val expected = Regex("${Regex.escape("/${channel.repo}/attach_files/")}[0-9]+/download/${Regex.escape(name)}")
            if (!expected.matches(path)) throw IOException("Unexpected Gitee attachment")
            info
        }
    }

    private fun sameOriginRedirect(address: URI, channel: UpdateChannel, connection: HttpURLConnection, code: Int): String {
        if (code !in redirects) throw IOException("Unexpected release HTTP status $code")
        val target = address.resolve(connection.getHeaderField("Location") ?: throw IOException("Missing redirect"))
        if (target.scheme != "https" || target.rawAuthority != URI.create(channel.origin).rawAuthority ||
            target.rawQuery != null || target.rawFragment != null
        ) throw IOException("Unexpected update redirect")
        return target.rawPath
    }

    private fun <T> request(address: URI, accept: String, method: String = "GET",
        read: (HttpURLConnection, Int) -> T): T {
        val connection = address.toURL().openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 7000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.setRequestProperty("Accept", accept)
            read(connection, connection.responseCode)
        } finally {
            connection.disconnect()
        }
    }

    private fun release(tag: String, installed: String, notes: String = ""): Release? {
        val latest = tagPattern.matchEntire(tag)?.groupValues?.drop(1) ?: return null
        val current = tagPattern.matchEntire(installed)?.groupValues?.drop(1) ?: throw IOException("Unexpected installed version")
        val newer = latest.zip(current).firstNotNullOfOrNull { (available, own) ->
            available.toInt().compareTo(own.toInt()).takeIf { it != 0 }
        }?.let { it > 0 } ?: false
        return Release(tag, latest.joinToString("."), notes.trim().take(1500), newer)
    }

    private fun apkName(version: String) = "MonetSU-$version.apk"
}
