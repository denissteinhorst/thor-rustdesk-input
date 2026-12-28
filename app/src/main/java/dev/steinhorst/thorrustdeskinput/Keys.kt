// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.view.KeyEvent

/** One key on a grid. [code] is an Android keycode (or a mouse button index for [Kind.MOUSE]). */
data class Key(
    val label: String,
    val code: Int,
    val shiftLabel: String = label,
    val weight: Float = 1f,
    val kind: Kind = Kind.NORMAL,
) {
    enum class Kind { NORMAL, MOD, MOUSE }
}

object Layouts {
    private fun k(l: String, c: Int, w: Float = 1f) = Key(l, c, l, w)
    private fun mod(l: String, c: Int, w: Float = 1f) = Key(l, c, l, w, Key.Kind.MOD)

    /** Keys the Android keyboard lacks; shown above it. */
    val special: List<List<Key>> = listOf(
        listOf(
            k("Esc", KeyEvent.KEYCODE_ESCAPE), k("Tab", KeyEvent.KEYCODE_TAB),
            mod("Strg", KeyEvent.KEYCODE_CTRL_LEFT), mod("Alt", KeyEvent.KEYCODE_ALT_LEFT),
            mod("Win", KeyEvent.KEYCODE_META_LEFT), mod("⇧", KeyEvent.KEYCODE_SHIFT_LEFT),
            k("Entf", KeyEvent.KEYCODE_FORWARD_DEL),
            k("←", KeyEvent.KEYCODE_DPAD_LEFT), k("↑", KeyEvent.KEYCODE_DPAD_UP),
            k("↓", KeyEvent.KEYCODE_DPAD_DOWN), k("→", KeyEvent.KEYCODE_DPAD_RIGHT),
        ),
    )

    val mouseButtons: List<List<Key>> = listOf(
        listOf(
            Key("Links", 0, weight = 2f, kind = Key.Kind.MOUSE),
            Key("Mitte", 2, weight = 1f, kind = Key.Kind.MOUSE),
            Key("Rechts", 1, weight = 2f, kind = Key.Kind.MOUSE),
        ),
    )
}
