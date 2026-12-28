// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shows the touchpad panel as an overlay on the bottom screen.
 *
 * Mouse: a virtual uinput mouse, so the pointer lives on the top screen like a USB mouse.
 * Keyboard: the normal Android keyboard opens on the bottom screen (the panel takes focus for it);
 * typed characters are injected as key presses aimed at the top display, where RustDesk keeps its
 * own focus.
 */
class InputService : Service(), KeyGridView.Listener, ImeTarget.Sink, TouchpadView.Pinch {
    private enum class ImeMode { NONE, TEXT, NUMBER }

    private val main = Handler(Looper.getMainLooper())
    private var mouse: Mouse? = null
    private var keys: Keys? = null
    private var windowManager: WindowManager? = null
    private var root: View? = null
    private var overlayLp: WindowManager.LayoutParams? = null
    private var bottomDisplayId = Display.DEFAULT_DISPLAY

    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var drawer: View
    private lateinit var centerButton: TextView
    private lateinit var kbdToggle: TextView
    private lateinit var numToggle: TextView
    private lateinit var special: KeyGridView
    private lateinit var imeTarget: ImeTarget
    private var imeMode = ImeMode.NONE
    private var imeVisible = false

    private var mouseStatus = "…"
    private var keysStatus = "…"

    /** Modifier keycode -> 1 latched (one-shot) / 2 locked. */
    private val mods = LinkedHashMap<Int, Int>()
    private val modLatchedAt = HashMap<Int, Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, notification())
        if (root == null) prepareAndShow()
        return START_NOT_STICKY
    }

    private fun prepareAndShow() {
        Thread({
            if (!Settings.canDrawOverlays(this)) {
                PService.exec("appops set $packageName SYSTEM_ALERT_WINDOW allow")
                PService.exec("pm grant $packageName android.permission.POST_NOTIFICATIONS")
            }
            main.post {
                if (root != null) return@post
                if (Settings.canDrawOverlays(this) || overlayAllowedViaAppops()) {
                    showOverlay()
                } else {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    stopSelf()
                }
            }
        }, "Prepare").start()
    }

    private fun overlayAllowedViaAppops(): Boolean = runCatching {
        val ops = getSystemService(android.app.AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow("android:system_alert_window", applicationInfo.uid, packageName) ==
            android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun bottomDisplay(): Display {
        val dm = getSystemService(DisplayManager::class.java)
        return dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            ?: dm.getDisplay(Display.DEFAULT_DISPLAY)
    }

    private fun showOverlay() {
        val display = bottomDisplay()
        val ctx = createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val wm = ctx.getSystemService(WindowManager::class.java)
        val m = Mouse(this) { _, s -> mouseStatus = s; updateStatus() }
        val k = Keys(this) { _, s -> keysStatus = s; updateStatus() }
        mouse = m
        keys = k

        val view = buildUi(ctx, m)
        // Not focusable by default, so RustDesk on the top screen keeps focus (uiautomator and
        // hardware keys follow focus). Only while the Android keyboard is open does the panel take it.
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "ThorRustDeskInput"
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        wm.addView(view, lp)
        overlayLp = lp
        bottomDisplayId = display.displayId
        windowManager = wm
        root = view
        Log.i(TAG, "overlay on display ${display.displayId} (${display.name})")
        m.start()
        k.start()
    }

    private fun updateStatus() {
        if (::status.isInitialized) status.text = "Status – Maus: $mouseStatus · Tastatur/Gesten: $keysStatus"
    }

    private fun dp(ctx: Context, v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi(ctx: Context, m: Mouse): View {
        val col = object : LinearLayout(ctx) {
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                // A click on the top screen takes focus there and the keyboard goes away with it.
                if (!hasWindowFocus && imeMode != ImeMode.NONE) closeIme()
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.BG)
            setPadding(dp(ctx, 6f), dp(ctx, 6f), dp(ctx, 6f), dp(ctx, 6f))
            setOnApplyWindowInsetsListener { v, insets ->
                val visible = insets.isVisible(WindowInsets.Type.ime())
                // Closed from the keyboard itself (hide button / Back): drop our keyboard mode too.
                if (imeVisible && !visible && imeMode != ImeMode.NONE) main.post { closeIme() }
                imeVisible = visible
                // Optional extra keys appear only together with the Android keyboard.
                if (::special.isInitialized) {
                    special.visibility = if (visible && imeMode != ImeMode.NONE && prefs.specialKeys) View.VISIBLE else View.GONE
                }
                v.onApplyWindowInsets(insets)
            }
        }

        fun barButton(text: String, onClick: () -> Unit) = TextView(ctx).apply {
            this.text = text
            setTextColor(Theme.TEXT)
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dp(ctx, 16f), 0, dp(ctx, 16f), 0)
            background = GradientDrawable().apply { cornerRadius = dp(ctx, 10f).toFloat(); setColor(Theme.BUTTON); setStroke(dp(ctx, 1f), Theme.BORDER) }
            setOnClickListener { onClick() }
        }

        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        kbdToggle = barButton("⌨  Tastatur") { toggleIme(ImeMode.TEXT) }
        numToggle = barButton("Numpad  ▦") { toggleIme(ImeMode.NUMBER) }
        val gear = barButton("⚙") { toggleDrawer() }
        centerButton = barButton(CENTER_LABEL) { recenter() }
        val close = barButton("✕") { stopSelf() }
        val barH = dp(ctx, 48f)
        val gapLp = { w: Int, weight: Float -> LinearLayout.LayoutParams(w, barH, weight).apply { leftMargin = dp(ctx, 3f); rightMargin = dp(ctx, 3f) } }
        bar.addView(kbdToggle, gapLp(LinearLayout.LayoutParams.WRAP_CONTENT, 0f))
        bar.addView(gear, gapLp(LinearLayout.LayoutParams.WRAP_CONTENT, 0f))
        bar.addView(centerButton, gapLp(0, 1f))
        bar.addView(close, gapLp(LinearLayout.LayoutParams.WRAP_CONTENT, 0f))
        bar.addView(numToggle, gapLp(LinearLayout.LayoutParams.WRAP_CONTENT, 0f))
        col.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, barH).apply { bottomMargin = dp(ctx, 4f) })

        col.addView(TouchpadView(ctx, m, prefs, this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        col.addView(KeyGridView(ctx, Layouts.mouseButtons, dp(ctx, 52f), this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        special = KeyGridView(ctx, Layouts.special, dp(ctx, 44f), this).apply { visibility = View.GONE }
        col.addView(special, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        imeTarget = ImeTarget(ctx, this)
        col.addView(imeTarget, LinearLayout.LayoutParams(1, 1))

        val frame = android.widget.FrameLayout(ctx)
        frame.addView(col, android.widget.FrameLayout.LayoutParams(-1, -1))
        drawer = SettingsDrawer.build(
            ctx, prefs,
            onClose = { toggleDrawer() },
            onUpdateAvailable = { available ->
                gear.text = if (available) "⚙ •" else "⚙"
                gear.contentDescription = if (available) "Einstellungen. Update verfügbar." else "Einstellungen"
            },
        ) { status = it; updateStatus() }
        drawer.visibility = View.GONE
        frame.addView(drawer, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        return frame
    }

    // --- Settings drawer --------------------------------------------------------------------

    private fun toggleDrawer() {
        val open = drawer.visibility != View.VISIBLE
        if (open) {
            closeIme()
            drawer.visibility = View.VISIBLE
            drawer.post {
                drawer.translationY = drawer.height.toFloat()
                drawer.animate().translationY(0f).setDuration(180).start()
            }
        } else {
            drawer.animate().translationY(drawer.height.toFloat()).setDuration(160)
                .withEndAction { drawer.visibility = View.GONE }.start()
        }
    }

    // --- Pinch zoom and recentring on the top screen ---------------------------------------

    private var pinchHalf = 0f
    private var lastHalf = 0f

    private fun topSize(): android.graphics.Point {
        val p = android.graphics.Point()
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(p)
        return p
    }

    /**
     * Two virtual fingers on the top screen, along its long axis, [half] apart from their centre,
     * which starts in the middle of the screen and follows the touchpad fingers (pan).
     */
    private fun sendPinch(phase: Int, half: Float, panX: Float = lastPanX, panY: Float = lastPanY) {
        val size = topSize()
        val landscape = size.x >= size.y
        val maxHalf = maxOf(size.x, size.y) / 2f - 20f
        val h = half.coerceIn(25f, maxHalf)
        // Keep both fingers on the screen; a pan that would push one off simply stops there.
        val cx = (size.x / 2f + panX * PAN_GAIN).coerceIn(if (landscape) h + 10 else 10f, size.x - (if (landscape) h + 10 else 10f))
        val cy = (size.y / 2f + panY * PAN_GAIN).coerceIn(if (landscape) 10f else h + 10, size.y - (if (landscape) 10f else h + 10))
        lastHalf = h; lastPanX = panX; lastPanY = panY
        if (landscape) keys?.pinch(phase, cx - h, cy, cx + h, cy)
        else keys?.pinch(phase, cx, cy - h, cx, cy + h)
    }

    private var lastPanX = 0f
    private var lastPanY = 0f

    override fun pinchStart() {
        val size = topSize()
        pinchHalf = minOf(size.x, size.y) / 4f
        sendPinch(0, pinchHalf, 0f, 0f)
    }

    override fun pinchUpdate(ratio: Float, panX: Float, panY: Float) = sendPinch(2, pinchHalf * ratio, panX, panY)

    override fun pinchEnd() = sendPinch(1, lastHalf)

    @Volatile private var recentering = false

    /** Uses RustDesk's own "Reset canvas" menu entry (see [RootRecenter]). */
    private fun recenter() {
        val k = keys ?: return
        if (recentering) return
        recentering = true
        centerButton.text = "⊡  …"
        val timeout = Runnable { if (recentering) finishRecenter("keine Antwort") }
        main.postDelayed(timeout, 10_000)
        k.recenter(topSize().y) { result ->
            main.removeCallbacks(timeout)
            finishRecenter(result)
        }
    }

    private fun finishRecenter(result: String) {
        Log.i(TAG, "recenter: $result")
        recentering = false
        centerButton.text = "⊡  $result"
        main.postDelayed({ if (!recentering) centerButton.text = CENTER_LABEL }, 1500)
    }

    // --- Android keyboard ----------------------------------------------------------------

    private fun imm() = imeTarget.context.getSystemService(InputMethodManager::class.java)

    private fun setFocusable(on: Boolean) {
        val lp = overlayLp ?: return
        val flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (flags == lp.flags) return
        lp.flags = flags
        root?.let { windowManager?.updateViewLayout(it, lp) }
    }

    private fun toggleIme(mode: ImeMode) {
        if (imeMode == mode) { closeIme(); return }
        val wasOpen = imeMode != ImeMode.NONE
        imeMode = mode
        imeTarget.numeric = mode == ImeMode.NUMBER
        markToggles()
        if (!wasOpen) {
            setFocusable(true)
            // The tap on the button happened while the panel could not take focus, so the bottom
            // screen is not the focused display yet. A tap on the panel's empty top edge fixes that.
            root?.let { keys?.tap(it.width / 2, 2, bottomDisplayId) }
        }
        val show = Runnable {
            if (imeMode == ImeMode.NONE) return@Runnable
            imeTarget.requestFocus()
            imm().restartInput(imeTarget)
            imm().showSoftInput(imeTarget, 0)
        }
        imeTarget.postDelayed(show, if (wasOpen) 0 else 150)
        imeTarget.postDelayed({ if (imeMode != ImeMode.NONE && !imeVisible) show.run() }, 450)
        imeTarget.postDelayed({
            if (imeMode != ImeMode.NONE && !imeVisible) {
                root?.let { keys?.tap(it.width / 2, 2, bottomDisplayId) }
                imeTarget.postDelayed(show, 150)
            }
        }, 900)
    }

    private fun closeIme() {
        if (imeMode == ImeMode.NONE) return
        imeMode = ImeMode.NONE
        imm().hideSoftInputFromWindow(imeTarget.windowToken, 0)
        imeTarget.clearFocus()
        special.visibility = View.GONE
        markToggles()
        setFocusable(false)
    }

    private fun markToggles() {
        fun mark(t: TextView, on: Boolean) =
            (t.background as GradientDrawable).setColor(if (on) Theme.ACTIVE else Theme.BUTTON)
        mark(kbdToggle, imeMode == ImeMode.TEXT)
        mark(numToggle, imeMode == ImeMode.NUMBER)
    }

    /** Active modifiers for the next key; one-shot ones are used up. */
    private fun takeMods(): List<Int> {
        val active = mods.keys.toList()
        if (mods.values.any { it == 1 }) {
            mods.entries.removeAll { it.value == 1 }
            if (::special.isInitialized) special.invalidate()
        }
        return active
    }

    override fun typeText(text: String) {
        val k = keys ?: return
        for (c in text) {
            val s = KeyMap.forChar(c, prefs.layout) ?: continue
            val held = takeMods().toMutableList()
            if (s.shift && KeyEvent.KEYCODE_SHIFT_LEFT !in held) held += KeyEvent.KEYCODE_SHIFT_LEFT
            if (s.altGr) held += KeyEvent.KEYCODE_ALT_RIGHT
            k.stroke(s.keycode, held)
            // ^ ´ ` are dead keys on a German layout; a space after them yields the plain character.
            if (s.dead) k.stroke(KeyEvent.KEYCODE_SPACE, emptyList())
        }
    }

    override fun backspace(count: Int) {
        val held = takeMods()
        repeat(count) { keys?.stroke(KeyEvent.KEYCODE_DEL, held) }
    }

    override fun forwardDelete(count: Int) {
        val held = takeMods()
        repeat(count) { keys?.stroke(KeyEvent.KEYCODE_FORWARD_DEL, held) }
    }

    override fun keyDown(event: KeyEvent) {
        val code = event.keyCode
        if (code in PASSTHROUGH || code in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12) {
            keys?.stroke(code, takeMods())
        } else {
            val ch = event.getUnicodeChar(event.metaState)
            if (ch > 0) typeText(ch.toChar().toString())
        }
    }

    override fun enter() { keys?.stroke(KeyEvent.KEYCODE_ENTER, takeMods()) }

    // --- KeyGridView.Listener (mouse buttons + special keys) -------------------------------

    override fun onKeyDown(key: Key) {
        when (key.kind) {
            Key.Kind.MOUSE -> mouse?.button(key.code, true)
            Key.Kind.MOD -> {
                val now = SystemClock.uptimeMillis()
                val next = when (mods[key.code] ?: 0) {
                    0 -> 1
                    1 -> if (now - (modLatchedAt[key.code] ?: 0) < 400) 2 else 0
                    else -> 0
                }
                if (next == 0) mods.remove(key.code) else mods[key.code] = next
                if (next == 1) modLatchedAt[key.code] = now
                special.invalidate()
            }
            Key.Kind.NORMAL -> keys?.stroke(key.code, takeMods())
        }
    }

    override fun onKeyUp(key: Key) {
        if (key.kind == Key.Kind.MOUSE) mouse?.button(key.code, false)
    }

    override fun modState(key: Key): Int = mods[key.code] ?: 0
    override fun shifted(): Boolean = false

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Touchpad aktiv", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, InputService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Thor RustDesk Input")
            .setContentText("Touchpad und Tastatur auf dem unteren Bildschirm")
            .addAction(Notification.Action.Builder(null, "Beenden", stop).build())
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        mouse?.stop(); mouse = null
        keys?.stop(); keys = null
        root?.let { runCatching { windowManager?.removeView(it) } }
        root = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ThorRDInput"
        private const val CHANNEL = "input"
        /** Top-screen pixels per touchpad pixel when moving the picture. */
        private const val PAN_GAIN = 1.6f
        private const val CENTER_LABEL = "⊡  Bild zentrieren"
        const val ACTION_STOP = "dev.steinhorst.thorrustdeskinput.STOP"

        private val PASSTHROUGH = setOf(
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        )
    }
}
