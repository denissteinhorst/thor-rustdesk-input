// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
package dev.steinhorst.thorrustdeskinput

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Bottom drawer with pointer/scroll speed, gesture switches and the remote keyboard layout. */
object SettingsDrawer {
    private const val MIN = 0.25f
    private const val STEP = 0.05f
    private const val STEPS = 35 // 0.25 .. 2.0

    fun build(
        base: Context,
        prefs: Prefs,
        onClose: () -> Unit,
        onUpdateAvailable: (Boolean) -> Unit,
        onStatusView: (TextView) -> Unit,
    ): View {
        val ctx = ContextThemeWrapper(base, android.R.style.Theme_DeviceDefault)
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(16f))
            background = GradientDrawable().apply {
                setColor(Theme.SURFACE); setStroke(dp(1f), Theme.BORDER)
                cornerRadii = floatArrayOf(dp(18f).toFloat(), dp(18f).toFloat(), dp(18f).toFloat(), dp(18f).toFloat(), 0f, 0f, 0f, 0f)
            }
            elevation = dp(12f).toFloat()
            isClickable = true // keep touches from reaching the touchpad underneath
        }

        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(ctx).apply {
            text = "Einstellungen"; textSize = 18f; setTextColor(Theme.TEXT)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(ctx).apply {
            text = "Fertig"; textSize = 16f; setTextColor(Theme.TEXT); gravity = Gravity.CENTER
            setPadding(dp(18f), dp(8f), dp(18f), dp(8f))
            background = GradientDrawable().apply { cornerRadius = dp(10f).toFloat(); setColor(Theme.BUTTON); setStroke(dp(1f), Theme.BORDER) }
            setOnClickListener { onClose() }
        })
        panel.addView(header)

        val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(ctx).apply { addView(content) }
        panel.addView(scroll, LinearLayout.LayoutParams(-1, (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()))

        fun label(t: String) = TextView(ctx).apply {
            text = t; textSize = 14f; setTextColor(Theme.TEXT_DIM); setPadding(0, dp(14f), 0, dp(4f))
        }

        fun slider(title: String, get: () -> Float, set: (Float) -> Unit) {
            val l = label("")
            fun show(v: Float) { l.text = "$title: ${"%.2f".format(Locale.GERMANY, v)}×" }
            show(get())
            content.addView(l)
            content.addView(SeekBar(ctx).apply {
                max = STEPS
                progressTintList = Theme.solidLight; thumbTintList = Theme.solidLight
                progressBackgroundTintList = Theme.solidTrack
                progress = ((get() - MIN) / STEP).toInt().coerceIn(0, STEPS)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        val v = MIN + p * STEP
                        set(v); show(v)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            }, LinearLayout.LayoutParams(-1, dp(40f)))
        }

        fun switch(title: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            content.addView(Switch(ctx).apply {
                text = title; textSize = 15f; setTextColor(Theme.TEXT)
                thumbTintList = Theme.toggleThumb; trackTintList = Theme.toggleTrack
                isChecked = get()
                setPadding(0, dp(6f), 0, dp(6f))
                setOnCheckedChangeListener { _, c -> set(c) }
            }, LinearLayout.LayoutParams(-1, dp(48f)))
        }

        slider("Zeigergeschwindigkeit", { prefs.pointerSpeed }) { prefs.pointerSpeed = it }
        slider("Scrollgeschwindigkeit", { prefs.scrollSpeed }) { prefs.scrollSpeed = it }

        content.addView(label("Gesten"))
        switch("Tippen = Klick (auch 2/3 Finger)", { prefs.tapToClick }) { prefs.tapToClick = it }
        switch("Natürliches Scrollen", { prefs.naturalScroll }) { prefs.naturalScroll = it }
        switch("2 Finger spreizen = Zoom in RustDesk", { prefs.pinchZoom }) { prefs.pinchZoom = it }
        switch("Tauschen: 2 Finger verschieben das Bild, 3 Finger scrollen", { prefs.canvasPan }) { prefs.canvasPan = it }

        content.addView(label("Tastatur"))
        switch("Sondertasten über der Tastatur (Esc, Tab, Strg, Alt, Win, Pfeile)", { prefs.specialKeys }) { prefs.specialKeys = it }
        content.addView(label("Tastaturlayout am PC (aus den Android-Sprachen)"))
        val group = RadioGroup(ctx)
        val locales = Resources.getSystem().configuration.locales
        val offered = LinkedHashSet<KeyMap.Layout>()
        for (i in 0 until locales.size()) {
            val lang = locales[i].language
            KeyMap.Layout.entries.firstOrNull { it.language == lang }?.let { offered += it }
        }
        offered += prefs.layout
        for (layout in offered) {
            group.addView(RadioButton(ctx).apply {
                id = View.generateViewId()
                text = layout.label; textSize = 15f; setTextColor(Theme.TEXT)
                buttonTintList = Theme.solidLight
                isChecked = layout == prefs.layout
                setOnCheckedChangeListener { _, c -> if (c) prefs.layout = layout }
            }, RadioGroup.LayoutParams(-1, dp(44f)))
        }
        content.addView(group)

        val status = TextView(ctx).apply {
            textSize = 12f; setTextColor(Theme.TEXT_MUTED); setPadding(0, dp(16f), 0, 0)
        }
        content.addView(status)
        onStatusView(status)

        content.addView(label("Updates & Projekt"))
        addProjectRows(ctx, content, onUpdateAvailable)
        return panel
    }

    /** One quiet list, as in Back Button Hero: update, version, repository, licence, bug report. */
    private fun addProjectRows(ctx: Context, content: LinearLayout, onUpdateAvailable: (Boolean) -> Unit) {
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()
        fun row(title: String, color: Int = Theme.TEXT, size: Float = 15f, onClick: (() -> Unit)? = null) =
            TextView(ctx).apply {
                text = title; textSize = size; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(44f)
                if (onClick != null) {
                    val ripple = TypedValue()
                    ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
                    setBackgroundResource(ripple.resourceId)
                    setOnClickListener { onClick() }
                }
                content.addView(this, LinearLayout.LayoutParams(-1, -2))
            }

        val installed = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        val debug = ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val main = Handler(Looper.getMainLooper())
        var available: UpdateChecker.Release? = null
        var busy = false
        var cancelled: AtomicBoolean? = null
        val update = row("Nach Updates suchen") {}
        val version = row("Version $installed", Theme.TEXT_DIM)

        fun showOffer() {
            // A debug build has another signature, so Android would refuse the release APK.
            val release = available
            update.text = when {
                release == null -> "Nach Updates suchen"
                debug -> "${release.tag} auf GitHub öffnen"
                else -> "${release.tag} installieren"
            }
        }

        fun checkForUpdate(manual: Boolean) {
            busy = true
            if (manual) version.text = "Suche nach Updates …"
            Thread({
                val result = UpdateChecker.check(installed)
                main.post {
                    busy = false
                    available = (result as? UpdateChecker.Result.Available)?.release
                    onUpdateAvailable(available != null)
                    showOffer()
                    version.text = when (result) {
                        is UpdateChecker.Result.Available -> "Version $installed"
                        is UpdateChecker.Result.Failed -> if (manual) result.message else "Version $installed"
                        UpdateChecker.Result.Current -> "Version $installed ist aktuell"
                    }
                }
            }, "CheckUpdates").start()
        }

        fun install(release: UpdateChecker.Release) {
            if (!ctx.packageManager.canRequestPackageInstalls()) {
                version.text = "Erlaube diese Quelle in Android und tippe danach erneut auf Installieren."
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure { version.text = "Androids Installationsfreigabe lässt sich nicht öffnen." }
                return
            }
            val stop = AtomicBoolean()
            cancelled = stop
            busy = true
            update.text = "Download abbrechen"
            version.text = "${release.tag} wird heruntergeladen …"
            Thread({
                var shown = -1
                val message = UpdateInstaller.install(ctx.applicationContext, release, stop::get) { percent ->
                    if (percent != shown) {
                        shown = percent
                        main.post { version.text = "${release.tag} wird heruntergeladen … $percent %" }
                    }
                }
                main.post {
                    busy = false
                    cancelled = null
                    showOffer()
                    version.text = message
                }
            }, "InstallUpdate").start()
        }

        update.setOnClickListener {
            val release = available
            when {
                cancelled != null -> cancelled?.set(true)
                busy -> Unit
                release == null -> checkForUpdate(manual = true)
                debug -> openUrl(ctx, "${UpdateChecker.REPOSITORY}/releases/tag/${release.tag}")
                else -> install(release)
            }
        }

        row("GitHub-Repository", Theme.TEXT_DIM) { openUrl(ctx, UpdateChecker.REPOSITORY) }
        row(
            "© 2026 Denis Steinhorst. Thor RustDesk Input ist freie Software unter der GNU GPL, Version 3 oder neuer, " +
                "ohne jede Gewährleistung. Based on Thor RustDesk Input und Thor Back Button Hero by Denis Steinhorst. " +
                "Veränderte Versionen müssen das Original nennen und einen eigenen Namen verwenden.",
            Theme.TEXT_MUTED, 12f,
        )
        row("Lizenz (GPL-3.0-or-later)", Theme.TEXT_DIM) { openUrl(ctx, "${UpdateChecker.REPOSITORY}/blob/main/LICENSE") }
        row("Fehler melden") { openUrl(ctx, "${UpdateChecker.REPOSITORY}/issues/new?template=bug_report.yml") }
        checkForUpdate(manual = false)
    }

    private fun openUrl(ctx: Context, url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            android.widget.Toast.makeText(ctx, "Kein Browser verfügbar.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

}
