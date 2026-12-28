// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Launcher entry: starts the overlay service (which places itself on the bottom screen) and exits. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startForegroundService(Intent(this, InputService::class.java))
        finish()
    }
}
