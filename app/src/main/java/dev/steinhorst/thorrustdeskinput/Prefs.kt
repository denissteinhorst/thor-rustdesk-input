// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.content.Context
import android.content.SharedPreferences

/** User settings from the drawer, cached in memory and persisted on change. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var pointerSpeed: Float = sp.getFloat("pointerSpeed", 1f)
        set(v) { field = v; sp.edit().putFloat("pointerSpeed", v).apply() }
    var scrollSpeed: Float = sp.getFloat("scrollSpeed", 1f)
        set(v) { field = v; sp.edit().putFloat("scrollSpeed", v).apply() }
    var naturalScroll: Boolean = sp.getBoolean("naturalScroll", true)
        set(v) { field = v; sp.edit().putBoolean("naturalScroll", v).apply() }
    var tapToClick: Boolean = sp.getBoolean("tapToClick", true)
        set(v) { field = v; sp.edit().putBoolean("tapToClick", v).apply() }
    var pinchZoom: Boolean = sp.getBoolean("pinchZoom", true)
        set(v) { field = v; sp.edit().putBoolean("pinchZoom", v).apply() }
    /** false (default): 2 fingers scroll, 3 fingers move the picture. true: the other way round. */
    var canvasPan: Boolean = sp.getBoolean("twoFingerCanvas", false)
        set(v) { field = v; sp.edit().putBoolean("twoFingerCanvas", v).apply() }
    /** Extra row (Esc, Tab, Strg, Alt, Win, arrows) above the Android keyboard. */
    var specialKeys: Boolean = sp.getBoolean("specialKeys", false)
        set(v) { field = v; sp.edit().putBoolean("specialKeys", v).apply() }
    var layout: KeyMap.Layout = KeyMap.Layout.fromId(sp.getString("layout", null))
        set(v) { field = v; sp.edit().putString("layout", v.id).apply() }
}
