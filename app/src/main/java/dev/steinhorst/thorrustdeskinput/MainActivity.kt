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
