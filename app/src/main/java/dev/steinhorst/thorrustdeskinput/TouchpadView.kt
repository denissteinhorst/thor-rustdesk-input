// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Laptop-style touchpad:
 * 1 finger move = cursor, tap = left click, 2-finger tap = right click, 3-finger tap = middle click,
 * 2-finger drag = scroll, 2-finger pinch = zoom in RustDesk, double-tap and drag = drag with left
 * button held.
 */
@SuppressLint("ViewConstructor")
class TouchpadView(
    context: Context,
    private val mouse: Mouse,
    private val prefs: Prefs,
    private val pinch: Pinch,
) : View(context) {

    interface Pinch {
        fun pinchStart()
        /**
         * [ratio] = current finger distance / distance at the start (1 = no zoom);
         * [panX]/[panY] = how far the fingers' centre moved since the start, in touchpad pixels.
         */
        fun pinchUpdate(ratio: Float, panX: Float, panY: Float)
        fun pinchEnd()
    }

    private val density = resources.displayMetrics.density
    private val slop = 10f * density
    private val pinchSlop = 28f * density

    /** MULTI = several fingers down, not yet decided between SCROLL and CANVAS (pan/zoom in RustDesk). */
    private enum class Mode { NONE, MOVE, MULTI, SCROLL, CANVAS }

    private var mode = Mode.NONE
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var activeId = -1
    private var maxPointers = 0
    private var moved = false
    private var accX = 0f
    private var accY = 0f
    private var scrollAccX = 0f
    private var scrollAccY = 0f
    private var startSpan = 0f
    private var startCx = 0f
    private var startCy = 0f
    private var canvasZoom = false
    private var lastTapUp = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private var dragCandidate = false
    private var dragging = false

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.SURFACE }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.BORDER; style = Paint.Style.STROKE; strokeWidth = 2f * density
    }
    private val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.TEXT_MUTED; textSize = 13f * resources.displayMetrics.scaledDensity
    }
    private val hint = "Touchpad\n1 Finger: Zeiger · Tippen: Klick\n2 Finger tippen: Rechtsklick · 2 Finger ziehen: Scrollen\n" +
        "2 Finger spreizen: Zoom · 3 Finger ziehen: Bild verschieben\nDoppeltippen + ziehen: Ziehen"
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val r = 14f * density
        rect.set(4f * density, 4f * density, width - 4f * density, height - 4f * density)
        canvas.drawRoundRect(rect, r, r, bg)
        canvas.drawRoundRect(rect, r, r, border)
        val w = (width - 40 * density).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(hint, 0, hint.length, hintPaint, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        canvas.save()
        canvas.translate(20 * density, (height - layout.height) / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val now = SystemClock.uptimeMillis()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = Mode.MOVE
                activeId = e.getPointerId(0)
                downTime = now; lastT = now
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
                maxPointers = 1; moved = false
                accX = 0f; accY = 0f
                dragCandidate = prefs.tapToClick && now - lastTapUp < 300 &&
                    hypot(e.x - lastTapX, e.y - lastTapY) < 60 * density
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = maxOf(maxPointers, e.pointerCount)
                if (!dragging && (mode == Mode.MOVE || mode == Mode.MULTI)) {
                    mode = Mode.MULTI
                    lastX = centroidX(e); lastY = centroidY(e)
                    downX = lastX; downY = lastY
                    scrollAccX = 0f; scrollAccY = 0f
                    startSpan = span(e)
                }
            }
            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.MOVE -> {
                    val i = e.findPointerIndex(activeId)
                    if (i >= 0) {
                        val x = e.getX(i); val y = e.getY(i)
                        if (!moved && hypot(x - downX, y - downY) > slop) {
                            moved = true
                            if (dragCandidate) { dragging = true; mouse.button(0, true) }
                        }
                        if (moved) moveCursor(x - lastX, y - lastY, now)
                        lastX = x; lastY = y; lastT = now
                    }
                }
                Mode.MULTI -> {
                    val cx = centroidX(e); val cy = centroidY(e)
                    val fingers = e.pointerCount
                    val spread = fingers == 2 && abs(span(e) - startSpan) > pinchSlop
                    val shifted = hypot(cx - downX, cy - downY) > slop
                    if (spread || shifted) {
                        moved = true
                        // Canvas mode: 2 fingers move/zoom the picture, 3 fingers scroll.
                        // Scroll mode: 2 fingers scroll (spreading still zooms), 3 fingers move the picture.
                        val canvas = when {
                            fingers == 2 && spread && prefs.pinchZoom -> true
                            fingers == 2 -> prefs.canvasPan
                            else -> !prefs.canvasPan
                        }
                        if (canvas) {
                            mode = Mode.CANVAS
                            canvasZoom = fingers == 2 && prefs.pinchZoom
                            startSpan = span(e); startCx = cx; startCy = cy
                            pinch.pinchStart()
                        } else {
                            mode = Mode.SCROLL
                        }
                    }
                }
                Mode.SCROLL -> {
                    val cx = centroidX(e); val cy = centroidY(e)
                    scroll(cx - lastX, cy - lastY)
                    lastX = cx; lastY = cy
                }
                Mode.CANVAS -> {
                    val ratio = if (canvasZoom && e.pointerCount >= 2 && startSpan > 0) span(e) / startSpan else 1f
                    pinch.pinchUpdate(ratio, centroidX(e) - startCx, centroidY(e) - startCy)
                }
                Mode.NONE -> {}
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == Mode.CANVAS) {
                    pinch.pinchEnd()
                    mode = Mode.NONE
                } else if (mode == Mode.SCROLL || mode == Mode.MULTI) {
                    val remaining = (0 until e.pointerCount).filter { it != e.actionIndex }
                    lastX = remaining.map { e.getX(it) }.average().toFloat()
                    lastY = remaining.map { e.getY(it) }.average().toFloat()
                    downX = lastX; downY = lastY
                    if (remaining.size >= 2) startSpan = hypot(e.getX(remaining[0]) - e.getX(remaining[1]), e.getY(remaining[0]) - e.getY(remaining[1]))
                } else if (e.getPointerId(e.actionIndex) == activeId) {
                    val ni = if (e.actionIndex == 0) 1 else 0
                    activeId = e.getPointerId(ni)
                    lastX = e.getX(ni); lastY = e.getY(ni)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (mode == Mode.CANVAS) pinch.pinchEnd()
                if (dragging) {
                    mouse.button(0, false)
                    dragging = false
                } else if (prefs.tapToClick && !moved && now - downTime < 300) {
                    val btn = when (maxPointers) { 1 -> 0; 2 -> 1; else -> 2 }
                    mouse.button(btn, true)
                    mouse.button(btn, false)
                    if (maxPointers == 1) { lastTapUp = now; lastTapX = e.x; lastTapY = e.y }
                }
                mode = Mode.NONE
            }
            MotionEvent.ACTION_CANCEL -> {
                if (mode == Mode.CANVAS) pinch.pinchEnd()
                if (dragging) { mouse.button(0, false); dragging = false }
                mode = Mode.NONE
            }
        }
        return true
    }

    private fun scroll(dx: Float, dy: Float) {
        val step = 18f * density / prefs.scrollSpeed
        val sign = if (prefs.naturalScroll) 1 else -1
        scrollAccY += dy * sign
        scrollAccX += dx * sign
        val v = (scrollAccY / step).toInt()
        val h = (-scrollAccX / step).toInt()
        if (v != 0) scrollAccY -= v * step
        if (h != 0) scrollAccX += h * step
        mouse.wheel(v, h)
    }

    private fun moveCursor(dx: Float, dy: Float, now: Long) {
        val dt = (now - lastT).coerceAtLeast(1)
        val speed = hypot(dx, dy) / density / dt // dp per ms
        val gain = (0.65f + 0.6f * min(speed, 2.5f)) * prefs.pointerSpeed
        accX += dx * gain; accY += dy * gain
        val ix = accX.toInt(); val iy = accY.toInt()
        if (ix != 0 || iy != 0) {
            accX -= ix; accY -= iy
            mouse.move(ix, iy)
        }
    }

    private fun span(e: MotionEvent): Float =
        if (e.pointerCount < 2) 0f else hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun centroidX(e: MotionEvent) = (0 until e.pointerCount).map { e.getX(it) }.average().toFloat()
    private fun centroidY(e: MotionEvent) = (0 until e.pointerCount).map { e.getY(it) }.average().toFloat()
}
