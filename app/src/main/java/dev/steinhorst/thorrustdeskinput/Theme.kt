// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.content.res.ColorStateList

/** Neutral warm dark palette (no accent blue), similar to Claude's dark mode. */
object Theme {
    const val BG = 0xFF262624.toInt()           // panel background
    const val SURFACE = 0xFF1F1E1D.toInt()      // touchpad, drawer
    const val BUTTON = 0xFF30302E.toInt()       // buttons and keys
    const val BUTTON_ALT = 0xFF2A2A28.toInt()   // special keys
    const val ACTIVE = 0xFF4A4945.toInt()       // toggled on / pressed
    const val LOCKED = 0xFF5E5D58.toInt()       // modifier locked
    const val BORDER = 0xFF3D3D3A.toInt()
    const val TEXT = 0xFFFAF9F5.toInt()
    const val TEXT_DIM = 0xFFC2C0B6.toInt()
    const val TEXT_MUTED = 0xFF8A8880.toInt()

    private val checked = intArrayOf(android.R.attr.state_checked)

    /** Thumb/track/radio tints: light grey when on, dark grey when off. */
    val toggleThumb = ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(TEXT, TEXT_MUTED))
    val toggleTrack = ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(ACTIVE, BUTTON))
    val solidLight: ColorStateList = ColorStateList.valueOf(TEXT_DIM)
    val solidTrack: ColorStateList = ColorStateList.valueOf(BORDER)
}
