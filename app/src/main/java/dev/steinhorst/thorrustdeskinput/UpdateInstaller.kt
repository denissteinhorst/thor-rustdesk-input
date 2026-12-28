// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Hands a verified release of this app to Android's confirmation and signature checks. */
object UpdateInstaller {
    private const val ACTION_RESULT = "dev.steinhorst.thorrustdeskinput.UPDATE_RESULT"

    private class Cancelled : IOException()

    /** Called from a worker thread. The result is a message for the settings drawer. */
    fun install(
        context: Context,
        release: UpdateChecker.Release,
        cancelled: () -> Boolean = { false },
        progress: (Int) -> Unit = {},
    ): String {
        if (!context.packageManager.canRequestPackageInstalls()) {
            return "Android muss Installationen aus dieser Quelle erlauben."
        }
        return try {
            transfer(context, release, cancelled, progress)
            "Bestätige die Installation im Android-Dialog."
        } catch (_: Cancelled) {
            "Update abgebrochen."
        } catch (_: IOException) {
            "Der APK-Download ist fehlgeschlagen oder beschädigt."
        } catch (_: RuntimeException) {
            "Android konnte die Installation nicht vorbereiten."
        }
    }

    private fun transfer(context: Context, release: UpdateChecker.Release, cancelled: () -> Boolean, progress: (Int) -> Unit) {
        val installer = context.packageManager.packageInstaller
        // A session left behind by an earlier try would only hold storage.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.bytes)
            if (Build.VERSION.SDK_INT >= 31) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(id).use { session ->
                val connection = UpdateChecker.connect(release.url)
                try {
                    if (connection.responseCode != 200) throw IOException("Download failed")
                    session.openWrite("base.apk", 0, release.bytes).use { output ->
                        connection.inputStream.use { input ->
                            copyVerified(input, output, release) { percent ->
                                if (cancelled()) throw Cancelled()
                                progress(percent)
                            }
                        }
                        session.fsync(output)
                    }
                } finally {
                    connection.disconnect()
                }
                val callback = PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, ResultReceiver::class.java).setAction(ACTION_RESULT),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
                committed = true
            }
        } finally {
            if (!committed) runCatching { installer.abandonSession(id) }
        }
    }

    internal fun copyVerified(
        input: InputStream,
        output: OutputStream,
        release: UpdateChecker.Release,
        progress: (Int) -> Unit = {},
    ) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        var copied = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            copied += count
            if (copied > release.bytes) throw IOException("APK is larger than expected")
            digest.update(buffer, 0, count)
            output.write(buffer, 0, count)
            progress((copied * 100 / release.bytes).toInt())
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        if (copied != release.bytes || sha256 != release.sha256) throw IOException("APK verification failed")
    }

    /** Names Android's refusal; a signature or version clash is the common one. */
    internal fun refusalMessage(status: Int): String = when (status) {
        PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
            "Signatur oder Version passt nicht zur installierten App."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Für das Update ist nicht genug Speicherplatz frei."
        else -> "Android konnte das Update nicht installieren."
    }

    class ResultReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_RESULT) return
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    }
                    val launched = confirm != null && runCatching {
                        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.isSuccess
                    if (!launched) {
                        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
                        if (id >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(id) }
                        showFailure(context)
                    }
                }
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
                else -> showFailure(context, intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE))
            }
        }

        private fun showFailure(context: Context, status: Int = PackageInstaller.STATUS_FAILURE) {
            Toast.makeText(context, refusalMessage(status), Toast.LENGTH_LONG).show()
        }
    }
}
