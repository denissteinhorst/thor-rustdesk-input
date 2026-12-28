package dev.steinhorst.thorrustdeskinput

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Runs as root in a bare app_process VM (started through pservice). Injects key events with an
 * explicit target display, so they reach the focused app on the top screen (RustDesk) even while the
 * bottom panel holds focus for the system keyboard.
 *
 * Protocol, one line per event:
 *   `E <action 0=down 1=up> <keycode> <scancode> <metaState> <displayId>`  key event
 *   `T <phase 0=start 2=move 1=end> <x0> <y0> <x1> <y1> <displayId>`       two-finger touch (pinch)
 *   `C <x> <y> <displayId>`                                                single tap
 *   `R <topScreenHeight>`  RustDesk "Reset canvas"; answers `R <result>`
 */
object RootInjector {
    private const val TRACE = false

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) return
        runCatching { Looper.prepareMainLooper() }

        val imClass = Class.forName("android.hardware.input.InputManager")
        val im = imClass.getDeclaredMethod("getInstance").invoke(null)
        val inject = imClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        val setDisplayId = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)

        val socket = LocalSocket()
        var connected = false
        for (i in 0 until 50) {
            try {
                socket.connect(LocalSocketAddress(args[0], LocalSocketAddress.Namespace.ABSTRACT))
                connected = true
                break
            } catch (_: Exception) {
                Thread.sleep(100)
            }
        }
        if (!connected) return
        val out = socket.outputStream
        out.write("READY\n".toByteArray())
        out.flush()

        val reader = socket.inputStream.bufferedReader()
        var downTime = SystemClock.uptimeMillis()
        var touchDown = 0L
        fun injectTouch(action: Int, count: Int, xs: FloatArray, ys: FloatArray, display: Int) {
            val props = Array(count) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(count) { i -> MotionEvent.PointerCoords().apply { x = xs[i]; y = ys[i]; pressure = 1f; size = 0.1f } }
            val ev = MotionEvent.obtain(
                touchDown, SystemClock.uptimeMillis(), action, count, props, coords,
                0, 0, 1f, 1f, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            setDisplayId.invoke(ev, display)
            inject.invoke(im, ev, 0)
            ev.recycle()
        }
        while (true) {
            val line = reader.readLine() ?: break
            val p = line.split(' ')
            if (p.size == 7 && p[0] == "T") {
                try {
                    val xs = floatArrayOf(p[2].toFloat(), p[4].toFloat())
                    val ys = floatArrayOf(p[3].toFloat(), p[5].toFloat())
                    val d = p[6].toInt()
                    val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
                    when (p[1].toInt()) {
                        0 -> {
                            touchDown = SystemClock.uptimeMillis()
                            injectTouch(MotionEvent.ACTION_DOWN, 1, xs, ys, d)
                            injectTouch(MotionEvent.ACTION_POINTER_DOWN or second, 2, xs, ys, d)
                        }
                        2 -> injectTouch(MotionEvent.ACTION_MOVE, 2, xs, ys, d)
                        else -> {
                            injectTouch(MotionEvent.ACTION_POINTER_UP or second, 2, xs, ys, d)
                            injectTouch(MotionEvent.ACTION_UP, 1, xs, ys, d)
                        }
                    }
                } catch (_: Exception) { }
                continue
            }
            if (p.size == 2 && p[0] == "R") {
                val h = p[1].toIntOrNull() ?: continue
                Thread {
                    val tapper = { x: Int, y: Int ->
                        val xs = floatArrayOf(x.toFloat()); val ys = floatArrayOf(y.toFloat())
                        synchronized(this) {
                            touchDown = SystemClock.uptimeMillis()
                            injectTouch(MotionEvent.ACTION_DOWN, 1, xs, ys, 0)
                            injectTouch(MotionEvent.ACTION_UP, 1, xs, ys, 0)
                        }
                    }
                    val result = runCatching { RootRecenter(tapper).run(h) }.getOrElse { "Fehler: ${it.javaClass.simpleName}" }
                    synchronized(out) { runCatching { out.write("R $result\n".toByteArray()); out.flush() } }
                }.start()
                continue
            }
            if (p.size == 4 && p[0] == "C") {
                try {
                    val xs = floatArrayOf(p[1].toFloat()); val ys = floatArrayOf(p[2].toFloat())
                    touchDown = SystemClock.uptimeMillis()
                    injectTouch(MotionEvent.ACTION_DOWN, 1, xs, ys, p[3].toInt())
                    Thread.sleep(40)
                    injectTouch(MotionEvent.ACTION_UP, 1, xs, ys, p[3].toInt())
                } catch (_: Exception) { }
                continue
            }
            if (p.size < 6 || p[0] != "E") continue
            // Debug: with this marker file present, key events are only logged, not delivered.
            if (java.io.File("/data/local/tmp/trdi_dry").exists()) {
                android.util.Log.d("ThorRDInject", "dry key ${p[1]} ${p[2]}")
                continue
            }
            try {
                val action = p[1].toInt()
                val now = SystemClock.uptimeMillis()
                if (action == KeyEvent.ACTION_DOWN) downTime = now
                val ev = KeyEvent(
                    downTime, now, action, p[2].toInt(), 0, p[4].toInt(),
                    KeyCharacterMap.VIRTUAL_KEYBOARD, p[3].toInt(),
                    KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
                )
                setDisplayId.invoke(ev, p[5].toInt())
                inject.invoke(im, ev, 0) // INJECT_INPUT_EVENT_MODE_ASYNC
                if (TRACE) android.util.Log.d("ThorRDInject", "key ${p[1]} ${p[2]} t=${SystemClock.uptimeMillis()}")
            } catch (_: Exception) {
                // ignore a malformed line or a rejected event; keep serving
            }
        }
        socket.close()
    }
}
