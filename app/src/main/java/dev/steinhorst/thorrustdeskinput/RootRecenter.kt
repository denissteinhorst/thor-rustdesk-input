// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.UiAutomation
import android.graphics.Rect
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Runs inside the root injector process. Triggers RustDesk's own "Reset canvas" through the
 * accessibility tree of the top display: round button (if the toolbar is hidden) -> 6th toolbar
 * button (⋮) -> "Reset canvas" -> chevron on the right to hide the toolbar again.
 *
 * Uses a UiAutomation connection with FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES, so other
 * accessibility services (e.g. Thor Back Button Hero) keep running, and reads all displays, so it does
 * not matter which screen currently has focus.
 */
class RootRecenter(private val tap: (Int, Int) -> Unit) {
    private class Item(val node: AccessibilityNodeInfo, val bounds: Rect, val desc: String, val clickable: Boolean)

    private var ua: UiAutomation? = null
    private var thread: HandlerThread? = null

    // UiAutomation.connect/disconnect are hidden API. They run in the root app_process, not in the app,
    // and there is no public way to get a UiAutomation outside instrumentation.
    @SuppressLint("SoonBlockedPrivateApi", "PrivateApi", "DiscouragedPrivateApi")
    private fun connect(): UiAutomation {
        ua?.let { return it }
        val t = HandlerThread("RecenterUa").apply { start() }
        thread = t
        val connCls = Class.forName("android.app.UiAutomationConnection")
        val conn = connCls.getDeclaredConstructor().newInstance()
        val iface = Class.forName("android.app.IUiAutomationConnection")
        val ctor = UiAutomation::class.java.getDeclaredConstructor(Looper::class.java, iface)
        ctor.isAccessible = true
        val u = ctor.newInstance(t.looper, conn)
        val connectM = UiAutomation::class.java.getDeclaredMethod("connect", Int::class.javaPrimitiveType)
        connectM.isAccessible = true
        connectM.invoke(u, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        u.serviceInfo = u.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        ua = u
        return u
    }

    @SuppressLint("SoonBlockedPrivateApi", "DiscouragedPrivateApi")
    fun close() {
        runCatching {
            ua?.let { u ->
                val m = UiAutomation::class.java.getDeclaredMethod("disconnect")
                m.isAccessible = true
                m.invoke(u)
            }
        }
        ua = null
        thread?.quitSafely()
        thread = null
    }

    /** All RustDesk nodes on the top display, flattened. */
    private fun snapshot(u: UiAutomation): List<Item> {
        val out = ArrayList<Item>()
        val windows = u.windowsOnAllDisplays.get(0) ?: return out
        for (w in windows) {
            val root = w.root ?: continue
            if (root.packageName?.toString()?.startsWith(PKG) != true) continue
            val stack = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                val r = Rect().also { n.getBoundsInScreen(it) }
                out += Item(n, r, n.contentDescription?.toString() ?: "", n.isClickable)
                for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
            }
        }
        return out
    }

    private fun toolbar(items: List<Item>, h: Int) =
        items.filter { it.clickable && it.bounds.bottom >= h - 2 && it.bounds.height() < h / 5 && it.bounds.width() < h / 5 }
            .sortedBy { it.bounds.left }

    private fun <T> waitFor(u: UiAutomation, ms: Long, pick: (List<Item>) -> T?): T? {
        val until = SystemClock.uptimeMillis() + ms
        while (true) {
            pick(snapshot(u))?.let { return it }
            if (SystemClock.uptimeMillis() > until) return null
            SystemClock.sleep(60)
        }
    }

    private fun click(item: Item) {
        if (!item.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(item.bounds.centerX(), item.bounds.centerY())
    }

    /** Returns a short German result for the panel button. */
    fun run(screenH: Int): String {
        val u = try { connect() } catch (t: Throwable) { return "Kein Zugriff (${t.javaClass.simpleName})" }
        try {
            val first = waitFor(u, 1000) { it.takeIf { l -> l.isNotEmpty() } } ?: return "RustDesk nicht gefunden"
            first.firstOrNull { it.desc == RESET }?.let { click(it) } ?: run {
                if (toolbar(first, screenH).size < 6) {
                    val fab = first.filter { it.clickable && it.bounds.width() < screenH / 5 && it.bounds.bottom > screenH * 0.7 }
                        .maxByOrNull { it.bounds.right } ?: return "Leiste nicht gefunden"
                    click(fab)
                }
                val bar = waitFor(u, 2000) { toolbar(it, screenH).takeIf { b -> b.size >= 6 } } ?: return "Leiste nicht gefunden"
                click(bar[5]) // ⋮
                val reset = waitFor(u, 2000) { l -> l.firstOrNull { it.desc == RESET } } ?: return "Menü nicht gefunden"
                click(reset)
            }
            // The menu must be gone before anything else: its full-screen "Dismiss menu" layer would
            // otherwise swallow every later touch (zoom stops working).
            val menuGone = waitFor(u, 800) { l -> if (l.any { it.desc == RESET || it.desc == DISMISS }) null else l }
            if (menuGone == null) {
                waitFor(u, 300) { l -> l.firstOrNull { it.desc == DISMISS } }?.let { click(it) }
                waitFor(u, 1000) { l -> if (l.any { it.desc == RESET || it.desc == DISMISS }) null else l }
                    ?: return "zentriert, Menü blieb offen"
            }
            val hide = waitFor(u, 1500) { l -> toolbar(l, screenH).takeIf { it.size >= 6 }?.last() }
            hide?.let { click(it) }
            return "zentriert"
        } finally {
            close()
        }
    }

    companion object {
        private const val PKG = "com.carriez.flutter_hbb"
        private const val RESET = "Reset canvas"
        private const val DISMISS = "Dismiss menu"
    }
}
