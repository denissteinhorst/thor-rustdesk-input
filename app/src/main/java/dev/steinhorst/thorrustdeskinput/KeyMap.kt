// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.view.KeyEvent

/**
 * Turns characters from the Android keyboard into key presses for the keyboard layout set on the
 * remote computer. Each key is sent as the *position* that layout has it (Android keycode and scan
 * code of that position, as a USB keyboard would report it), so the remote computer's own layout
 * produces the right character.
 */
object KeyMap {
    /** Layouts we can map to; offered in the drawer when Android has a matching system language. */
    enum class Layout(val id: String, val language: String, val label: String) {
        DE("de", "de", "Deutsch (QWERTZ)"),
        EN_US("en", "en", "English US (QWERTY)");

        companion object {
            fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: DE
        }
    }

    data class Stroke(val keycode: Int, val shift: Boolean = false, val altGr: Boolean = false, val dead: Boolean = false)

    /** Android keycode -> Linux scan code (Generic.kl positions). */
    private val scans = HashMap<Int, Int>()

    /** Android keycode for the ISO "<>|" key; reported like a USB keyboard does (102ND -> BACKSLASH). */
    private const val KEYCODE_ISO = 10_086

    private class Builder(val scans: HashMap<Int, Int>) {
        val chars = HashMap<Char, Stroke>()
        fun pos(keycode: Int, scan: Int, normal: Char?, shifted: Char? = null, altGr: Char? = null, dead: Boolean = false) {
            scans[keycode] = scan
            normal?.let { chars[it] = Stroke(keycode, dead = dead) }
            shifted?.let { chars[it] = Stroke(keycode, shift = true, dead = dead) }
            altGr?.let { chars[it] = Stroke(keycode, altGr = true) }
        }
        fun common() {
            pos(KeyEvent.KEYCODE_SPACE, 57, ' ')
            pos(KeyEvent.KEYCODE_ENTER, 28, '\n')
            pos(KeyEvent.KEYCODE_TAB, 15, '\t')
            chars['\r'] = Stroke(KeyEvent.KEYCODE_ENTER)
        }
    }

    private val usScan = HashMap<Char, Int>().apply {
        "qwertyuiop".forEachIndexed { i, c -> this[c] = 16 + i }
        "asdfghjkl".forEachIndexed { i, c -> this[c] = 30 + i }
        "zxcvbnm".forEachIndexed { i, c -> this[c] = 44 + i }
    }

    private fun digitKeycode(d: Char) = if (d == '0') KeyEvent.KEYCODE_0 else KeyEvent.KEYCODE_1 + (d - '1')

    private val german: Map<Char, Stroke> = Builder(scans).apply {
        val shifted = "!\"§$%&/()="
        val altGr = mapOf('2' to '²', '3' to '³', '7' to '{', '8' to '[', '9' to ']', '0' to '}')
        "1234567890".forEachIndexed { i, d -> pos(digitKeycode(d), 2 + i, d, shifted[i], altGr[d]) }
        val letterAltGr = mapOf('q' to '@', 'e' to '€', 'm' to 'µ')
        for (g in 'a'..'z') {
            val us = when (g) { 'z' -> 'y'; 'y' -> 'z'; else -> g }
            pos(KeyEvent.KEYCODE_A + (us - 'a'), usScan.getValue(us), g, g.uppercaseChar(), letterAltGr[g])
        }
        pos(KeyEvent.KEYCODE_GRAVE, 41, '^', '°', dead = true)
        pos(KeyEvent.KEYCODE_MINUS, 12, 'ß', '?', '\\')
        pos(KeyEvent.KEYCODE_EQUALS, 13, '´', '`', dead = true)
        pos(KeyEvent.KEYCODE_LEFT_BRACKET, 26, 'ü', 'Ü')
        pos(KeyEvent.KEYCODE_RIGHT_BRACKET, 27, '+', '*', '~')
        pos(KeyEvent.KEYCODE_SEMICOLON, 39, 'ö', 'Ö')
        pos(KeyEvent.KEYCODE_APOSTROPHE, 40, 'ä', 'Ä')
        pos(KeyEvent.KEYCODE_BACKSLASH, 43, '#', '\'')
        pos(KeyEvent.KEYCODE_COMMA, 51, ',', ';')
        pos(KeyEvent.KEYCODE_PERIOD, 52, '.', ':')
        pos(KeyEvent.KEYCODE_SLASH, 53, '-', '_')
        pos(KEYCODE_ISO, 86, '<', '>', '|')
        common()
    }.chars

    private val usEnglish: Map<Char, Stroke> = Builder(scans).apply {
        val shifted = "!@#$%^&*()"
        "1234567890".forEachIndexed { i, d -> pos(digitKeycode(d), 2 + i, d, shifted[i]) }
        for (c in 'a'..'z') pos(KeyEvent.KEYCODE_A + (c - 'a'), usScan.getValue(c), c, c.uppercaseChar())
        pos(KeyEvent.KEYCODE_GRAVE, 41, '`', '~')
        pos(KeyEvent.KEYCODE_MINUS, 12, '-', '_')
        pos(KeyEvent.KEYCODE_EQUALS, 13, '=', '+')
        pos(KeyEvent.KEYCODE_LEFT_BRACKET, 26, '[', '{')
        pos(KeyEvent.KEYCODE_RIGHT_BRACKET, 27, ']', '}')
        pos(KeyEvent.KEYCODE_BACKSLASH, 43, '\\', '|')
        pos(KeyEvent.KEYCODE_SEMICOLON, 39, ';', ':')
        pos(KeyEvent.KEYCODE_APOSTROPHE, 40, '\'', '"')
        pos(KeyEvent.KEYCODE_COMMA, 51, ',', '<')
        pos(KeyEvent.KEYCODE_PERIOD, 52, '.', '>')
        pos(KeyEvent.KEYCODE_SLASH, 53, '/', '?')
        common()
    }.chars

    init {
        scans[KeyEvent.KEYCODE_ESCAPE] = 1
        scans[KeyEvent.KEYCODE_DEL] = 14
        scans[KeyEvent.KEYCODE_FORWARD_DEL] = 111
        scans[KeyEvent.KEYCODE_DPAD_UP] = 103
        scans[KeyEvent.KEYCODE_DPAD_DOWN] = 108
        scans[KeyEvent.KEYCODE_DPAD_LEFT] = 105
        scans[KeyEvent.KEYCODE_DPAD_RIGHT] = 106
        scans[KeyEvent.KEYCODE_MOVE_HOME] = 102
        scans[KeyEvent.KEYCODE_MOVE_END] = 107
        scans[KeyEvent.KEYCODE_PAGE_UP] = 104
        scans[KeyEvent.KEYCODE_PAGE_DOWN] = 109
        scans[KeyEvent.KEYCODE_INSERT] = 110
        scans[KeyEvent.KEYCODE_SHIFT_LEFT] = 42
        scans[KeyEvent.KEYCODE_CTRL_LEFT] = 29
        scans[KeyEvent.KEYCODE_ALT_LEFT] = 56
        scans[KeyEvent.KEYCODE_ALT_RIGHT] = 100
        scans[KeyEvent.KEYCODE_META_LEFT] = 125
        scans[KeyEvent.KEYCODE_NUMPAD_ENTER] = 96
        val fScans = intArrayOf(59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 87, 88)
        for (i in 0 until 12) scans[KeyEvent.KEYCODE_F1 + i] = fScans[i]
    }

    fun forChar(c: Char, layout: Layout): Stroke? = when (layout) {
        Layout.DE -> german[c]
        Layout.EN_US -> usEnglish[c]
    }

    fun scanOf(keycode: Int): Int = scans[keycode] ?: 0

    /** Keycode actually sent for [keycode] (maps the internal ISO-key id to a real keycode). */
    fun wireKeycode(keycode: Int): Int = if (keycode == KEYCODE_ISO) KeyEvent.KEYCODE_BACKSLASH else keycode

    fun metaOf(modifier: Int): Int = when (modifier) {
        KeyEvent.KEYCODE_SHIFT_LEFT -> KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        KeyEvent.KEYCODE_CTRL_LEFT -> KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        KeyEvent.KEYCODE_ALT_LEFT -> KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        KeyEvent.KEYCODE_ALT_RIGHT -> KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON
        KeyEvent.KEYCODE_META_LEFT -> KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        else -> 0
    }
}
