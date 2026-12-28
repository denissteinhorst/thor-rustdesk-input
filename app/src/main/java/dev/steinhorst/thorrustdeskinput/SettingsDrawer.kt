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
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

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

        content.addView(label("App-Updates"))
        addUpdateControls(ctx, content, onUpdateAvailable)

        fun button(title: String, onClick: () -> Unit) = Button(ctx).apply {
            text = title
            setOnClickListener { onClick() }
        }

        fun showPage(page: View) {
            scroll.removeAllViews()
            scroll.addView(page)
            scroll.scrollTo(0, 0)
        }

        val about = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        about.addView(button("Zurück zu den Einstellungen") { showPage(content) })
        about.addView(label(
            "Thor RustDesk Input\nCopyright © 2026 Denis Steinhorst und Mitwirkende\n" +
                "GNU General Public License v3.0 oder neuer. Ohne Gewährleistung.\n\n" +
                "Based on Thor RustDesk Input by Denis Steinhorst\n" +
                "Based on Thor Back Button Hero by Denis Steinhorst",
        ))
        about.addView(button("Quellcode") { openUrl(ctx, UpdateChecker.REPOSITORY) })
        about.addView(button("Thor Back Button Hero") {
            openUrl(ctx, "https://github.com/denissteinhorst/thor-back-button-hero")
        })
        mapOf(
            "GNU GPL v3" to "LICENSE",
            "Zusätzliche Lizenzbedingungen" to "ADDITIONAL_TERMS",
            "Hinweise zu Drittanbietern" to "THIRD_PARTY_NOTICES",
            "Apache License 2.0" to "Apache-2.0.txt",
            "Lizenzbedingungen von Thor Back Button Hero" to "Thor-Back-Button-Hero-Additional-Terms.txt",
        ).forEach { (title, asset) ->
            about.addView(button(title) {
                val detail = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                detail.addView(button("Zurück zur Lizenzübersicht") { showPage(about) })
                detail.addView(label(ctx.assets.open("legal/$asset").bufferedReader().use { it.readText() }).apply {
                    setTextIsSelectable(true)
                })
                showPage(detail)
            })
        }
        content.addView(button("Über die App und Lizenz") { showPage(about) })
        return panel
    }
    private fun addUpdateControls(ctx: Context, content: LinearLayout, onUpdateAvailable: (Boolean) -> Unit) {
        val installed = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        val debug = ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val main = Handler(Looper.getMainLooper())
        val status = TextView(ctx).apply {
            text = "Installierte Version: $installed"
            setTextColor(Theme.TEXT_DIM)
        }
        val check = Button(ctx).apply { text = "Nach Updates suchen" }
        val install = Button(ctx).apply {
            text = "Update installieren"
            visibility = View.GONE
        }
        var available: UpdateChecker.Release? = null

        fun checkForUpdate(manual: Boolean) {
            check.isEnabled = false
            install.isEnabled = false
            if (manual) status.text = "Suche nach Updates …"
            Thread({
                val result = UpdateChecker.check(installed)
                main.post {
                    available = (result as? UpdateChecker.Result.Available)?.release
                    onUpdateAvailable(available != null)
                    check.isEnabled = true
                    install.isEnabled = true
                    install.visibility = if (available == null) View.GONE else View.VISIBLE
                    install.text = if (debug) "Release öffnen" else "Update installieren"
                    status.text = when (result) {
                        is UpdateChecker.Result.Available -> "$installed installiert. ${result.release.tag} ist verfügbar."
                        is UpdateChecker.Result.Failed -> if (manual) result.message else "Installierte Version: $installed"
                        UpdateChecker.Result.Current -> "Version $installed ist aktuell."
                    }
                }
            }, "CheckUpdates").start()
        }

        check.setOnClickListener { checkForUpdate(manual = true) }
        install.setOnClickListener {
            val release = available ?: return@setOnClickListener
            if (debug) {
                openUrl(ctx, "${UpdateChecker.REPOSITORY}/releases/tag/${release.tag}")
            } else if (!ctx.packageManager.canRequestPackageInstalls()) {
                status.text = "Erlaube diese Quelle in Android und tippe danach erneut auf „Update installieren“."
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure { status.text = "Androids Installationsfreigabe lässt sich nicht öffnen." }
            } else {
                check.isEnabled = false
                install.isEnabled = false
                status.text = "${release.tag} wird heruntergeladen …"
                Thread({
                    val message = UpdateInstaller.install(ctx.applicationContext, release)
                    main.post {
                        status.text = message
                        check.isEnabled = true
                        install.isEnabled = true
                    }
                }, "InstallUpdate").start()
            }
        }
        content.addView(status)
        content.addView(check)
        content.addView(install)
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
