// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Finds newer stable versions from this project's public GitHub releases. */
object UpdateChecker {
    const val REPOSITORY = "https://github.com/denissteinhorst/thor-rustdesk-input"
    private const val LATEST = "https://api.github.com/repos/denissteinhorst/thor-rustdesk-input/releases/latest"
    private const val APK = "thor-rustdesk-input.apk"
    private val versionPattern = Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")
    private val digestPattern = Regex("sha256:([a-f0-9]{64})")

    data class Release(val tag: String, val url: String, val bytes: Long, val sha256: String)

    sealed interface Result {
        data class Available(val release: Release) : Result
        data class Failed(val message: String) : Result
        data object Current : Result
    }

    /** Called from a worker thread. */
    fun check(installed: String): Result = try {
        val connection = connect(LATEST).apply {
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            when (val code = connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { parse(it.readText(), installed) }
                404 -> Result.Failed("Auf GitHub ist noch keine öffentliche Version verfügbar.")
                403, 429 -> refused(
                    code,
                    connection.getHeaderField("X-RateLimit-Remaining"),
                    connection.getHeaderField("X-RateLimit-Reset"),
                    connection.getHeaderField("Retry-After"),
                    System.currentTimeMillis() / 1000,
                )
                else -> Result.Failed("GitHub hat einen Fehler gemeldet ($code).")
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        Result.Failed("GitHub ist gerade nicht erreichbar.")
    } catch (_: org.json.JSONException) {
        Result.Failed("GitHub hat eine ungültige Antwort geliefert.")
    }

    /** GitHub limits unauthenticated calls per address; its headers say when it answers again. */
    internal fun refused(code: Int, remaining: String?, reset: String?, retryAfter: String?, now: Long): Result.Failed {
        if (code != 429 && remaining != "0" && retryAfter == null) return Result.Failed("GitHub hat die Abfrage abgelehnt.")
        val seconds = retryAfter?.toLongOrNull() ?: reset?.toLongOrNull()?.minus(now)
        val wait = seconds?.let { "in etwa ${((it + 59) / 60).coerceIn(1, 60)} Min." } ?: "später"
        return Result.Failed("GitHub hat zu viele Anfragen erhalten. Versuche es $wait erneut.")
    }

    internal fun parse(body: String, installed: String): Result {
        val json = JSONObject(body)
        val invalid = Result.Failed("GitHub hat keine gültige Version geliefert.")
        val tag = json.optString("tag_name")
        if (!tag.startsWith("v") || json.optBoolean("draft") || json.optBoolean("prerelease")) return invalid
        val latest = parseVersion(tag.removePrefix("v")) ?: return invalid
        val current = parseVersion(installed) ?: return invalid
        val difference = latest.zip(current).firstOrNull { (a, b) -> a != b }
        if (difference == null || difference.first < difference.second) return Result.Current

        val url = "$REPOSITORY/releases/download/$tag/$APK"
        val assets = json.optJSONArray("assets") ?: return invalid
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name") != APK || asset.optString("browser_download_url") != url) continue
            val bytes = asset.optLong("size")
            val digest = digestPattern.matchEntire(asset.optString("digest"))?.groupValues?.get(1)
            if (digest != null && bytes in 1..(100L * 1024 * 1024)) {
                return Result.Available(Release(tag, url, bytes, digest))
            }
        }
        return Result.Failed("Für $tag fehlt ein gültiger APK-Download.")
    }

    private fun parseVersion(name: String): List<Int>? =
        versionPattern.matchEntire(name)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null }

    internal fun connect(url: String): HttpsURLConnection = (URL(url).openConnection() as HttpsURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 15_000
    }
}
