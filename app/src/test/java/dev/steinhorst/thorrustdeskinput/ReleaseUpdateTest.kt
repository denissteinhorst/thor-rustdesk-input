// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest

class ReleaseUpdateTest {
    private val apk = "sample apk".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }

    @Test
    fun acceptsTheProjectsNewerStableRelease() {
        val result = UpdateChecker.parse(release("v1.10.0").toString(), "1.9.9") as UpdateChecker.Result.Available

        assertEquals("v1.10.0", result.release.tag)
        assertEquals(apk.size.toLong(), result.release.bytes)
        assertEquals(digest, result.release.sha256)
    }

    @Test
    fun currentAndOlderVersionsDoNotOfferAnInstall() {
        assertEquals(UpdateChecker.Result.Current, UpdateChecker.parse(release("v1.10.0").toString(), "1.10.0"))
        assertEquals(UpdateChecker.Result.Current, UpdateChecker.parse(release("v1.9.2").toString(), "1.10.0"))
    }

    @Test
    fun draftPrereleaseAndInvalidVersionsAreRejected() {
        val draft = release().put("draft", true)
        val pre = release().put("prerelease", true)
        for (invalid in listOf(draft, pre, release("v1.0.0-rc.1"), release("v01.0.0"), release("v99999999999.0.0"))) {
            assertTrue(UpdateChecker.parse(invalid.toString(), "0.1.0") is UpdateChecker.Result.Failed)
        }
    }

    @Test
    fun foreignAssetsAndMissingChecksumsAreRejected() {
        val foreign = release()
        foreign.getJSONArray("assets").getJSONObject(0).put("browser_download_url", "https://example.com/other.apk")
        val missing = release()
        missing.getJSONArray("assets").getJSONObject(0).remove("digest")

        assertTrue(UpdateChecker.parse(foreign.toString(), "0.1.0") is UpdateChecker.Result.Failed)
        assertTrue(UpdateChecker.parse(missing.toString(), "0.1.0") is UpdateChecker.Result.Failed)
    }

    @Test
    fun acceptsOnlyTheAnnouncedLengthAndDigest() {
        val available = UpdateChecker.parse(release().toString(), "0.1.0") as UpdateChecker.Result.Available
        val output = ByteArrayOutputStream()
        UpdateInstaller.copyVerified(ByteArrayInputStream(apk), output, available.release)
        assertArrayEquals(apk, output.toByteArray())

        for (invalid in listOf(apk + 0.toByte(), apk.copyOf(apk.size - 1), ByteArray(apk.size))) {
            assertThrows(IOException::class.java) {
                UpdateInstaller.copyVerified(ByteArrayInputStream(invalid), ByteArrayOutputStream(), available.release)
            }
        }
    }

    @Test
    fun rateLimitsNameTheWaitingTime() {
        assertTrue(UpdateChecker.refused(403, "0", "1180", null, 1000).message.contains("in etwa 3 Min."))
        assertTrue(UpdateChecker.refused(429, null, null, null, 1000).message.contains("später"))
        assertTrue(UpdateChecker.refused(403, "12", null, null, 1000).message.contains("abgelehnt"))
    }

    @Test
    fun reportsDownloadProgressUpToTheWholeFile() {
        val available = UpdateChecker.parse(release().toString(), "0.1.0") as UpdateChecker.Result.Available
        val seen = mutableListOf<Int>()
        UpdateInstaller.copyVerified(ByteArrayInputStream(apk), ByteArrayOutputStream(), available.release) { seen += it }
        assertEquals(100, seen.last())
    }

    private fun release(tag: String = "v1.0.0"): JSONObject {
        val asset = JSONObject()
            .put("name", "thor-rustdesk-input.apk")
            .put("browser_download_url", "${UpdateChecker.REPOSITORY}/releases/download/$tag/thor-rustdesk-input.apk")
            .put("size", apk.size)
            .put("digest", "sha256:$digest")
        return JSONObject().put("tag_name", tag).put("assets", JSONArray().put(asset))
    }
}
