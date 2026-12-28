// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.content.Context
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File
import java.io.OutputStream
import java.util.UUID

/**
 * Socket link to a root process started through pservice. The app listens on an abstract socket,
 * the root process connects back, and only uid 0 peers are accepted. [command] builds the shell
 * command that starts the root process for a given socket name.
 */
class RootLink(
    private val context: Context,
    private val id: String,
    private val command: (socket: String) -> String,
    private val onStatus: (ok: Boolean, text: String) -> Unit,
    private val onLine: (String) -> Unit = {},
) {
    private val socketName = "${context.packageName}.$id.${UUID.randomUUID()}"
    private val writerThread = HandlerThread("RootLink-$id").apply { start() }
    private val writer = Handler(writerThread.looper)
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var server: LocalServerSocket? = null
    @Volatile private var client: LocalSocket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var closed = false
    private var failures = 0

    fun start() {
        Thread({ run() }, "RootLink-$id-accept").apply { isDaemon = true }.start()
    }

    private fun run() {
        while (!closed && failures < 5) {
            status(false, "startet …")
            if (!PService.isAvailable()) { status(false, "kein Root (pservice)"); return }
            val srv = try { LocalServerSocket(socketName) } catch (e: Exception) {
                status(false, "Socket-Fehler"); return
            }
            server = srv
            if (closed) { srv.close(); return }
            launch()
            try {
                val sock = srv.accept()
                if (sock.peerCredentials.uid != 0) {
                    Log.w(TAG, "$id: rejecting peer uid=${sock.peerCredentials.uid}")
                    sock.close(); failures++; continue
                }
                client = sock
                val reader = sock.inputStream.bufferedReader()
                val ready = reader.readLine() ?: throw IllegalStateException("closed")
                Log.i(TAG, "$id: $ready")
                out = sock.outputStream
                failures = 0
                status(ready.startsWith("READY"), if (ready.startsWith("READY")) "ok" else ready)
                while (true) {
                    val line = reader.readLine() ?: break
                    main.post { onLine(line) }
                }
            } catch (e: Exception) {
                if (!closed) Log.w(TAG, "$id link: $e")
            } finally {
                out = null
                runCatching { client?.close() }
                runCatching { srv.close() }
                client = null; server = null
            }
            if (closed) return
            failures++
            status(false, "getrennt, neuer Versuch …")
            Thread.sleep(1500)
        }
        if (!closed) status(false, "startet nicht")
    }

    private fun launch() {
        Thread({
            // pservice reaps its shell at once; background the process and sleep so it can detach.
            val script = File(context.cacheDir, "start_$id.sh")
            runCatching {
                script.writeText("${command(socketName)} >/dev/null 2>&1 &\nsleep 1\n")
                PService.exec("sh ${PService.q(script.absolutePath)}")
            }.onFailure { Log.w(TAG, "$id launch: $it") }
            script.delete()
        }, "RootLink-$id-launch").apply { isDaemon = true }.start()
    }

    private fun status(ok: Boolean, s: String) = main.post { onStatus(ok, s) }

    fun send(line: String) {
        writer.post {
            val o = out ?: return@post
            try { o.write(line.toByteArray()) } catch (e: Exception) { Log.w(TAG, "$id write: $e") }
        }
    }

    fun stop(quitLine: String? = null) {
        closed = true
        writer.post {
            quitLine?.let { runCatching { out?.write(it.toByteArray()) } }
            runCatching { client?.shutdownInput(); client?.shutdownOutput(); client?.close() }
            runCatching { server?.close() }
            writerThread.quitSafely()
        }
    }

    companion object { private const val TAG = "ThorRDInput" }
}

/** Virtual uinput mouse (native helper). The pointer lives on the top screen like a USB mouse. */
class Mouse(context: Context, onStatus: (Boolean, String) -> Unit) {
    private val link = RootLink(context, "mouse", { sock ->
        val bin = File(context.applicationInfo.nativeLibraryDir, "libinputhelper.so").absolutePath
        "${PService.q(bin)} ${PService.q(sock)} ${Process.myUid()}"
    }, onStatus)

    fun start() = link.start()
    fun stop() = link.stop("Q\n")
    fun move(dx: Int, dy: Int) { if (dx != 0 || dy != 0) link.send("M $dx $dy\n") }
    fun button(btn: Int, down: Boolean) = link.send("B $btn ${if (down) 1 else 0}\n")
    fun wheel(v: Int, h: Int) { if (v != 0 || h != 0) link.send("W $v $h\n") }
}

/** Key injector (root app_process) that targets the top display. */
class Keys(context: Context, onStatus: (Boolean, String) -> Unit) {
    private var recenterDone: ((String) -> Unit)? = null
    private val link = RootLink(context, "keys", { sock ->
        "CLASSPATH=${PService.q(context.applicationInfo.sourceDir)} app_process /system/bin " +
            "${RootInjector::class.java.name} ${PService.q(sock)} ${Process.myUid()}"
    }, onStatus) { line ->
        if (line.startsWith("R ")) { recenterDone?.invoke(line.substring(2)); recenterDone = null }
    }

    /** Asks the root process to run RustDesk's "Reset canvas"; [done] gets the result on the main thread. */
    fun recenter(screenH: Int, done: (String) -> Unit) {
        recenterDone = done
        link.send("R $screenH\n")
    }

    fun start() = link.start()
    fun stop() = link.stop()

    /** Raw key event to the top display. */
    fun event(down: Boolean, keycode: Int, meta: Int) {
        val action = if (down) 0 else 1
        link.send("E $action ${KeyMap.wireKeycode(keycode)} ${KeyMap.scanOf(keycode)} $meta $TARGET_DISPLAY\n")
    }

    /** Presses [keycode] once with the given modifier keycodes held around it. */
    fun stroke(keycode: Int, mods: Collection<Int>) {
        var meta = 0
        for (m in mods) { meta = meta or KeyMap.metaOf(m); event(true, m, meta) }
        event(true, keycode, meta)
        event(false, keycode, meta)
        for (m in mods.reversed()) { meta = meta and KeyMap.metaOf(m).inv(); event(false, m, meta) }
    }

    /** Two-finger touch on the top display: phase 0 start, 2 move, 1 end. */
    fun pinch(phase: Int, x0: Float, y0: Float, x1: Float, y1: Float) =
        link.send("T $phase ${x0.toInt()} ${y0.toInt()} ${x1.toInt()} ${y1.toInt()} $TARGET_DISPLAY\n")

    /** Single tap on the top display. */
    fun tap(x: Int, y: Int, display: Int = TARGET_DISPLAY) = link.send("C $x $y $display\n")

    companion object { const val TARGET_DISPLAY = 0 }
}
