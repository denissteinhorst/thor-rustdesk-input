// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Parcel
import android.util.Log

/**
 * Bridge to AYN's root daemon "pservice" (uid 0), the backend of Settings -> Thor -> "Run Script as
 * Root". Works because the Thor ships with SELinux permissive. Same contract as in
 * Thor Back Button Hero: code 0, data = string array [command, "0"], reply = stdout bytes.
 */
object PService {
    private const val TAG = "ThorRDInput"
    private const val SERVICE = "PServerBinder"
    private val lock = Any()

    fun isAvailable(): Boolean = exec("id")?.contains("uid=0") == true

    /** Runs [cmd] as root; returns stdout (first line only), or null when pservice is unreachable. */
    fun exec(cmd: String): String? = synchronized(lock) {
        val binder = service() ?: return@synchronized null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeStringArray(arrayOf(cmd, "0"))
            if (!binder.transact(0, data, reply, 0)) return@synchronized null
            reply.createByteArray()?.let { String(it) } ?: ""
        } catch (t: Throwable) {
            Log.w(TAG, "pservice transact: $t")
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    @SuppressLint("PrivateApi")
    private fun service(): IBinder? = try {
        Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, SERVICE) as? IBinder
    } catch (t: Throwable) {
        Log.w(TAG, "pservice lookup: $t")
        null
    }

    /** Single-quotes [s] for sh. */
    fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
