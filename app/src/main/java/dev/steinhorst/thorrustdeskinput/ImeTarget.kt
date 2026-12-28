// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.annotation.SuppressLint
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * Invisible editor that the Android keyboard types into. It keeps a small real text buffer and
 * reports every cursor change back to the keyboard: Gboard waits for those reports after each key and
 * stutters or drops keys without them. Each change of the buffer is replayed as key presses for the
 * remote computer (backspaces for removed text, keys for added text).
 */
@SuppressLint("ViewConstructor")
class ImeTarget(context: Context, private val sink: Sink) : View(context) {
    interface Sink {
        fun typeText(text: String)
        fun backspace(count: Int)
        fun forwardDelete(count: Int)
        fun keyDown(event: KeyEvent)
        fun enter()
    }

    var numeric = false

    private val imm = context.getSystemService(InputMethodManager::class.java)
    private val buffer: Editable = Editable.Factory.getInstance().newEditable("")
    private var sent = ""

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(info: EditorInfo): InputConnection {
        reset()
        info.inputType = if (numeric) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        } else {
            // Visible-password: no suggestions, no auto-capitalisation, each tap is committed at once.
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        info.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_ENTER_ACTION or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        info.initialSelStart = 0
        info.initialSelEnd = 0
        return Connection()
    }

    private fun reset() {
        buffer.clear()
        Selection.setSelection(buffer, 0)
        sent = ""
    }

    /** Replays the difference between what the remote already got and the buffer now. */
    private fun sync() {
        val now = buffer.toString()
        var p = 0
        while (p < sent.length && p < now.length && sent[p] == now[p]) p++
        if (sent.length > p) sink.backspace(sent.length - p)
        if (now.length > p) sink.typeText(now.substring(p))
        sent = now
        // Keep the buffer short; drop the old head once nothing is being composed.
        if (buffer.length > 200 && BaseInputConnection.getComposingSpanStart(buffer) < 0) {
            buffer.delete(0, buffer.length - 50)
            sent = buffer.toString()
        }
        reportSelection()
    }

    private fun reportSelection() {
        imm.updateSelection(
            this, Selection.getSelectionStart(buffer), Selection.getSelectionEnd(buffer),
            BaseInputConnection.getComposingSpanStart(buffer), BaseInputConnection.getComposingSpanEnd(buffer),
        )
    }

    private inner class Connection : BaseInputConnection(this, true) {
        override fun getEditable(): Editable = buffer

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            val t = text.toString()
            if (t == "\n") { finishComposingText(); sink.enter(); return true }
            return super.commitText(text, newCursorPosition).also { sync() }
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            return super.setComposingText(text, newCursorPosition).also { sync() }
        }

        override fun finishComposingText(): Boolean {
            return super.finishComposingText().also { sync() }
        }


        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            val cursor = Selection.getSelectionStart(buffer).coerceAtLeast(0)
            // Deleting more than the buffer holds means deleting text the remote already had.
            val extraBefore = (beforeLength - cursor).coerceAtLeast(0)
            val r = super.deleteSurroundingText(beforeLength, afterLength)
            sync()
            if (extraBefore > 0) sink.backspace(extraBefore)
            return r
        }

        override fun setSelection(start: Int, end: Int): Boolean = super.setSelection(start, end).also { reportSelection() }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action != KeyEvent.ACTION_DOWN) return true
            when (event.keyCode) {
                KeyEvent.KEYCODE_DEL -> {
                    val cursor = Selection.getSelectionStart(buffer)
                    if (cursor > 0) { buffer.delete(cursor - 1, cursor); sync() } else sink.backspace(1)
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> sink.enter()
                else -> sink.keyDown(event)
            }
            return true
        }

        override fun performEditorAction(actionCode: Int): Boolean { sink.enter(); return true }
    }
}
