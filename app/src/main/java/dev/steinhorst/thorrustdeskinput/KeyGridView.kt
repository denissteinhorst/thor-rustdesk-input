// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/** Draws a grid of keys and reports multi-touch presses/releases per key. */
@SuppressLint("ViewConstructor")
class KeyGridView(
    context: Context,
    private val rows: List<List<Key>>,
    private val rowHeightPx: Int,
    private val listener: Listener,
) : View(context) {

    interface Listener {
        fun onKeyDown(key: Key)
        fun onKeyUp(key: Key)
        /** 0 = off, 1 = latched, 2 = locked; only asked for modifier keys. */
        fun modState(key: Key): Int
        fun shifted(): Boolean
    }

    private val rects = ArrayList<Pair<RectF, Key>>()
    private val active = HashMap<Int, Int>() // pointer id -> index in rects
    private val gap = 6f * resources.displayMetrics.density / 2f

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.BUTTON }
    private val specialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.BUTTON_ALT }
    private val pressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.ACTIVE }
    private val latchedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.ACTIVE }
    private val lockedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.LOCKED }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.TEXT
        textAlign = Paint.Align.CENTER
        textSize = 17f * resources.displayMetrics.scaledDensity
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), rows.size * rowHeightPx + paddingTop + paddingBottom)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rects.clear()
        val usableW = (w - paddingLeft - paddingRight).toFloat()
        rows.forEachIndexed { r, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            var x = paddingLeft.toFloat()
            val top = paddingTop + r * rowHeightPx.toFloat()
            for (key in row) {
                val kw = usableW * key.weight / total
                rects += RectF(x + gap, top + gap, x + kw - gap, top + rowHeightPx - gap) to key
                x += kw
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val pressed = active.values.toSet()
        val shifted = listener.shifted()
        val radius = 8f * resources.displayMetrics.density
        rects.forEachIndexed { i, (rect, key) ->
            val paint = when {
                i in pressed -> pressedPaint
                key.kind == Key.Kind.MOD && listener.modState(key) == 2 -> lockedPaint
                key.kind == Key.Kind.MOD && listener.modState(key) == 1 -> latchedPaint
                key.kind != Key.Kind.NORMAL || key.label.length > 1 -> specialPaint
                else -> keyPaint
            }
            canvas.drawRoundRect(rect, radius, radius, paint)
            val label = if (shifted) key.shiftLabel else key.label
            val y = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText(label, rect.centerX(), y, textPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val hit = rects.indexOfFirst { it.first.contains(e.getX(idx), e.getY(idx)) }
                if (hit >= 0) {
                    active[e.getPointerId(idx)] = hit
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onKeyDown(rects[hit].second)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                active.remove(e.getPointerId(e.actionIndex))?.let {
                    listener.onKeyUp(rects[it].second)
                    invalidate()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                active.values.forEach { listener.onKeyUp(rects[it].second) }
                active.clear()
                invalidate()
            }
        }
        return true
    }
}
