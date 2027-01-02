package com.example.fasttvlauncher

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    companion object {
        const val ACTION_PLUGIN = "com.example.fasttvlauncher.ACTION_PLUGIN"
    }

    private lateinit var panelTitle: TextView
    private lateinit var panelSubtitle: TextView
    private lateinit var contentBox: LinearLayout
    private var currentScreen = "MAIN"

    private val pickM3u = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            Prefs.setM3uLocalUri(this, uri.toString())
            Toast.makeText(this, "Local M3U saved (Built-in is safe)", Toast.LENGTH_SHORT).show()
            showIptvMenu()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildDrawerUi())
        showMainMenu()
    }

    private fun buildDrawerUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#B30A1324"))
            setOnClickListener { handleBack() }
        }

        val drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F0132238"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
            setPadding(dp(20), dp(20), dp(20), dp(18))
            isClickable = true
        }

        panelTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        panelSubtitle = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(0, dp(2), 0, dp(12))
        }
        drawer.addView(panelTitle)
        drawer.addView(panelSubtitle)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        contentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(contentBox)
        drawer.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val hint = TextView(this).apply {
            text = "OK: Select   •   BACK: Back"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        drawer.addView(hint)

        val lp = FrameLayout.LayoutParams(dp(420), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END).apply {
            setMargins(dp(16), dp(18), dp(20), dp(18))
        }
        root.addView(drawer, lp)
        return root
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
            handleBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleBack() {
        if (currentScreen != "MAIN") {
            showMainMenu()
        } else {
            finish()
        }
    }

    private fun resetPanel(screen: String, title: String, subtitle: String) {
        currentScreen = screen
        panelTitle.text = title
        panelSubtitle.text = subtitle
        contentBox.removeAllViews()
    }

    private fun focusFirst() {
        contentBox.post {
            for (i in 0 until contentBox.childCount) {
                val child = contentBox.getChildAt(i)
                if (child.isFocusable) {
                    child.requestFocus()
                    break
                }
            }
        }
    }

    // === MAIN MENU ===
    private fun showMainMenu() {
        resetPanel("MAIN", "Fast TV Launcher", "Settings • Press OK to select sub-menu")

        contentBox.addView(sectionLabel("HOME SCREEN"))
        contentBox.addView(makeMenuCard("◷  Top Bar & Display", "Time, Date, Weather & Boot settings") { showDisplayMenu() })
        contentBox.addView(makeMenuCard("📺  Live TV / IPTV", "Built-in + Custom / Local M3U list") { showIptvMenu() })
        contentBox.addView(makeMenuCard("✦  Best Wishes & Panchang", "Date-wise wishes & Panchang popup") { showWishesMenu() })
        contentBox.addView(makeMenuCard("◉  Hidden Apps (✓)", "Show or hide hidden apps") { showHiddenAppsMenu() })

        contentBox.addView(sectionLabel("ADD-ONS & SYSTEM"))
        contentBox.addView(makeMenuCard("⊞  Plugins / Add-ons", "Future add-on apps appear here") { showPluginsMenu() })
        contentBox.addView(makeMenuCard("⚙  System", "Default Launcher & Android Settings") { showSystemMenu() })
        contentBox.addView(makeMenuCard("🌐  ${AppLang.t(this, "app_language")}", AppLang.label(AppLang.get(this))) { showLanguageDialog() })
        contentBox.addView(makeMenuCard("🎮  ${AppLang.t(this, "remote_mapping")}", "HOME + 4 Hotkeys") { showRemoteMappingDialog() })
        contentBox.addView(makeMenuCard("☁  ${AppLang.t(this, "weather")} / Overlay", "Time, Date, City, Weather") { showDisplayTogglesDialog() })
        focusFirst()
    }

    // === SUB-MENU 1: DISPLAY ===
    private fun showDisplayMenu() {
        resetPanel("DISPLAY", "Top Bar & Display", "Toggle each option on or off")
        contentBox.addView(makeBackCard())
        contentBox.addView(makeToggleCard("Time", Prefs.getShowClock(this)) { next ->
            Prefs.setShowClock(this, next); showDisplayMenu()
        })
        contentBox.addView(makeToggleCard("Date", Prefs.getShowDate(this)) { next ->
            Prefs.setShowDate(this, next); showDisplayMenu()
        })
        contentBox.addView(makeToggleCard("Weather", Prefs.getShowWeather(this)) { next ->
            Prefs.setShowWeather(this, next); showDisplayMenu()
        })
        contentBox.addView(makeToggleCard("Auto-start on TV Boot", Prefs.getAutoStartOnBoot(this)) { next ->
            Prefs.setAutoStartOnBoot(this, next); showDisplayMenu()
        })
        focusFirst()
    }

    // === SUB-MENU 2: DUAL IPTV ===
    private fun showIptvMenu() {
        resetPanel("IPTV", "Live TV / IPTV", "Add Custom list while keeping Built-in safe")
        contentBox.addView(makeBackCard())

        val localUri = Prefs.getM3uLocalUri(this)
        val customUrl = Prefs.getCustomM3uUrl(this)
        val statusText = when {
            localUri.isNotEmpty() -> "Built-in + Local .M3U File (★ Custom)"
            customUrl.isNotEmpty() -> "Built-in + Custom URL (★ Custom)"
            else -> "Only Built-in list is active"
        }
        contentBox.addView(infoNote(statusText))

        contentBox.addView(makeMenuCard("＋  Set Custom M3U URL", "Add a new URL alongside Built-in") { promptCustomM3uUrl() })
        contentBox.addView(makeMenuCard("📁  Pick Local .M3U File", "Select file from TV/Drive (keeps Built-in)") {
            pickM3u.launch(arrayOf("*/*"))
        })
        if (localUri.isNotEmpty() || customUrl.isNotEmpty()) {
            contentBox.addView(makeMenuCard("✕  Clear Custom Playlist", "Remove Custom and keep Built-in") {
                Prefs.clearCustomM3u(this)
                Toast.makeText(this, "Custom playlist cleared", Toast.LENGTH_SHORT).show()
                showIptvMenu()
            })
        }

        val modeName = when (Prefs.getVideoResizeMode(this)) {
            Prefs.MODE_FIT -> "FIT (Original)"
            Prefs.MODE_ZOOM -> "ZOOM"
            else -> "FILL (Full Screen)"
        }
        contentBox.addView(makeMenuCard("↔  SD Screen Mode: $modeName", "Press OK to switch") {
            Prefs.setVideoResizeMode(this, (Prefs.getVideoResizeMode(this) + 1) % 3)
            showIptvMenu()
        })
        contentBox.addView(makeMenuCard("↺  Reset Built-in URL", "Default GitHub my_channels.m3u") {
            Prefs.setM3uUrl(this, Prefs.DEFAULT_M3U_URL)
            Toast.makeText(this, "Built-in URL reset", Toast.LENGTH_SHORT).show()
            showIptvMenu()
        })
        focusFirst()
    }

    // === SUB-MENU 3: BEST WISHES & PANCHANG ===
    private fun showWishesMenu() {
        resetPanel("WISHES", "Best Wishes & Panchang", "Daily wishes card on the Hero Banner")
        contentBox.addView(makeBackCard())
        contentBox.addView(makeToggleCard("Show Today's Wishes Card", Prefs.getWishesEnabled(this)) { next ->
            Prefs.setWishesEnabled(this, next); showWishesMenu()
        })
        contentBox.addView(makeMenuCard("✎  Edit wishes.json URL", Prefs.getWishesUrl(this)) { promptWishesUrl() })
        contentBox.addView(makeMenuCard("↺  Reset Default wishes.json", "Default GitHub wishes.json") {
            Prefs.setWishesUrl(this, Prefs.DEFAULT_WISHES_URL)
            Toast.makeText(this, "Default wishes.json reset", Toast.LENGTH_SHORT).show()
            showWishesMenu()
        })
        focusFirst()
    }

    // === SUB-MENU 4: HIDDEN APPS (ATV CHECKLIST) ===
    private fun showHiddenAppsMenu() {
        resetPanel("HIDDEN", "Hidden Apps", "✓ Checked = Hidden   •   Unchecked = Visible")
        contentBox.addView(makeBackCard())

        val apps = AppUtils.getInstalledLaunchableApps(this).sortedBy { it.label.lowercase() }
        val hidden = Prefs.getHiddenSetV28(this).toMutableSet()

        apps.forEach { app ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeCardSelector(false)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isFocusable = true
                isClickable = true
            }
            val icon = ImageView(this).apply {
                setImageDrawable(try { packageManager.getApplicationIcon(app.packageName) } catch (_: Exception) { null })
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val title = TextView(this).apply {
                text = app.label
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(dp(12), 0, dp(8), 0)
            }
            val cb = CheckBox(this).apply {
                isChecked = hidden.contains(app.packageName)
                isFocusable = false
                isClickable = false
            }
            row.setOnClickListener {
                val next = !cb.isChecked
                cb.isChecked = next
                if (next) hidden.add(app.packageName) else hidden.remove(app.packageName)
                Prefs.setAppHiddenV28(this, app.packageName, next)
            }
            row.addView(icon, LinearLayout.LayoutParams(dp(28), dp(28)))
            row.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(cb)
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
            contentBox.addView(row)
        }
        focusFirst()
    }

    // === SUB-MENU 5: PLUGINS / ADD-ONS AUTO-DISCOVERY ===
    private fun showPluginsMenu() {
        resetPanel("PLUGINS", "Plugins / Add-ons", "Installed Add-on apps appear here automatically")
        contentBox.addView(makeBackCard())

        val intent = Intent(ACTION_PLUGIN)
        val found = try {
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        } catch (_: Exception) {
            emptyList()
        }

        if (found.isEmpty()) {
            contentBox.addView(
                infoNote("No Add-ons installed yet.\nFuture Add-on APKs will appear here automatically.")
            )
        } else {
            found.forEach { info ->
                val label = info.loadLabel(packageManager).toString()
                val pkg = info.activityInfo.packageName
                val cls = info.activityInfo.name
                contentBox.addView(makeMenuCard("⊞  $label", pkg) {
                    try {
                        startActivity(Intent(ACTION_PLUGIN).setClassName(pkg, cls))
                    } catch (_: Exception) {
                        Toast.makeText(this, "Could not open $label", Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
        focusFirst()
    }

    // === SUB-MENU 6: SYSTEM ===
    private fun showSystemMenu() {
        resetPanel("SYSTEM", "System", "Launcher & TV settings")
        contentBox.addView(makeBackCard())
        contentBox.addView(makeMenuCard("⌂  Set as Default Launcher", "Open this launcher when HOME is pressed") {
            AppUtils.openSystemSettings(this, Settings.ACTION_HOME_SETTINGS)
        })
        contentBox.addView(makeMenuCard("⚙  Android System Settings", "Open TV's built-in settings") {
            AppUtils.openSystemSettings(this, Settings.ACTION_SETTINGS)
        })
        contentBox.addView(makeMenuCard("ⓘ  App Info", "Fast TV Launcher storage & permissions") {
            try {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                )
            } catch (_: Exception) {
            }
        })
        focusFirst()
    }

    // === DIALOGS ===
    private fun promptCustomM3uUrl() {
        val et = EditText(this).apply {
            setText(Prefs.getCustomM3uUrl(this@SettingsActivity))
            hint = "http:// or https:// .m3u / .m3u8 link"
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Add Custom M3U URL")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val url = et.text.toString().trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    Prefs.setCustomM3uUrl(this, url)
                    Toast.makeText(this, "Custom URL saved (Built-in kept)", Toast.LENGTH_SHORT).show()
                    showIptvMenu()
                } else {
                    Toast.makeText(this, "Please enter a valid http/https link", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptWishesUrl() {
        val et = EditText(this).apply {
            setText(Prefs.getWishesUrl(this@SettingsActivity))
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("wishes.json URL")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val url = et.text.toString().trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    Prefs.setWishesUrl(this, url)
                    Toast.makeText(this, "wishes.json URL saved", Toast.LENGTH_SHORT).show()
                    showWishesMenu()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // === UI HELPERS ===
    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#60A5FA"))
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(4), dp(10), 0, dp(6))
    }

    private fun infoNote(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#CBD5E1"))
        textSize = 12f
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = dp(10).toFloat()
        }
        setPadding(dp(12), dp(10), dp(12), dp(10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) }
    }

    private fun makeBackCard(): View = makeMenuCard("←  Back", "Go to main settings menu", isAccent = true) {
        showMainMenu()
    }

    private fun makeToggleCard(title: String, enabled: Boolean, onToggle: (Boolean) -> Unit): View {
        val state = if (enabled) "ON" else "OFF"
        return makeMenuCard(title, "Status: $state") {
            onToggle(!enabled)
        }
    }

    private fun makeMenuCard(
        title: String,
        subtitle: String,
        isAccent: Boolean = false,
        onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardSelector(isAccent)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
        }
        card.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        })
        if (subtitle.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = subtitle
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 11f
                maxLines = 1
                setPadding(0, dp(2), 0, 0)
            })
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) }
        return card
    }

    private fun makeCardSelector(isAccent: Boolean): StateListDrawable {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor("#2563EB"))
            setStroke(dp(2), Color.parseColor("#BFDBFE"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor(if (isAccent) "#1D3557" else "#1E293B"))
            setStroke(dp(1), Color.parseColor(if (isAccent) "#3B82F6" else "#334155"))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // --- v2.9: App Language, Remote Mapping & Home/Overlay Display Toggles ---
    private fun makeV29Card(): android.widget.LinearLayout = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        setPadding(dp(20), dp(16), dp(20), dp(16))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#F20E1F3A"))
            setStroke(dp(2), Color.parseColor("#38BDF8"))
            cornerRadius = dp(16).toFloat()
        }
    }

    private fun makeV29Row(label: String, onClick: () -> Unit): android.widget.TextView =
        android.widget.TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(10), dp(14), dp(10))
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2238BDF8"))
                setStroke(dp(1), Color.parseColor("#3338BDF8"))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            setOnFocusChangeListener { v, has ->
                v.background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (has) "#0284C7" else "#2238BDF8"))
                    setStroke(dp(if (has) 2 else 1), Color.parseColor(if (has) "#7DD3FC" else "#3338BDF8"))
                    cornerRadius = dp(10).toFloat()
                }
            }
            setOnClickListener { onClick() }
        }

    private fun showLanguageDialog() {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))

        val card = makeV29Card()
        card.addView(android.widget.TextView(this).apply {
            text = "🌐  ${AppLang.t(this@SettingsActivity, "app_language")}"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(6))
        })
        val cur = AppLang.get(this)
        listOf(AppLang.MR to "मराठी", AppLang.HI to "हिन्दी", AppLang.EN to "English").forEach { (code, name) ->
            val mark = if (cur == code) "✓  " else "    "
            card.addView(makeV29Row("$mark$name") {
                AppLang.set(this, code)
                android.widget.Toast.makeText(this, AppLang.t(this, "language_saved"), android.widget.Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                recreate()
            })
        }
        dialog.setContentView(card)
        dialog.show()
    }

    private fun showDisplayTogglesDialog() {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))

        val card = makeV29Card()
        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(440), dp(420))
        }
        val body = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        scroll.addView(body)
        card.addView(scroll)

        fun render() {
            body.removeAllViews()
            fun onOff(v: Boolean) = if (v) "✓ ${AppLang.t(this, "on")}" else "☐ ${AppLang.t(this, "off")}"
            fun section(t: String) = android.widget.TextView(this).apply {
                text = t
                setTextColor(Color.parseColor("#7DD3FC"))
                textSize = 13f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(0, dp(10), 0, dp(2))
            }

            body.addView(section(AppLang.t(this, "home_display")))
            body.addView(makeV29Row("${AppLang.t(this, "show_time")}:  ${onOff(Prefs.isHomeShowTime(this))}") {
                Prefs.setHomeShowTime(this, !Prefs.isHomeShowTime(this)); render()
            })
            body.addView(makeV29Row("${AppLang.t(this, "show_date")}:  ${onOff(Prefs.isHomeShowDate(this))}") {
                Prefs.setHomeShowDate(this, !Prefs.isHomeShowDate(this)); render()
            })
            body.addView(makeV29Row("${AppLang.t(this, "show_city")}:  ${onOff(Prefs.isHomeShowCity(this))}") {
                Prefs.setHomeShowCity(this, !Prefs.isHomeShowCity(this)); render()
            })
            body.addView(makeV29Row("${AppLang.t(this, "show_weather")}:  ${onOff(Prefs.isHomeShowWeather(this))}") {
                Prefs.setHomeShowWeather(this, !Prefs.isHomeShowWeather(this)); render()
            })

            body.addView(section(AppLang.t(this, "overlay_display")))
            body.addView(makeV29Row("${AppLang.t(this, "show_time")}:  ${onOff(Prefs.isOverlayShowTime(this))}") {
                Prefs.setOverlayShowTime(this, !Prefs.isOverlayShowTime(this)); OverlayWidgetService.startOrUpdate(this); render()
            })
            body.addView(makeV29Row("${AppLang.t(this, "show_date")}:  ${onOff(Prefs.isOverlayShowDate(this))}") {
                Prefs.setOverlayShowDate(this, !Prefs.isOverlayShowDate(this)); OverlayWidgetService.startOrUpdate(this); render()
            })
            body.addView(makeV29Row("${AppLang.t(this, "show_city")}:  ${onOff(Prefs.isOverlayShowCity(this))}") {
                Prefs.setOverlayShowCity(this, !Prefs.isOverlayShowCity(this)); OverlayWidgetService.startOrUpdate(this); render()
            })
            body.addView(makeV29Row("${AppLang.t(this, "show_weather")}:  ${onOff(Prefs.isOverlayShowWeather(this))}") {
                Prefs.setOverlayShowWeather(this, !Prefs.isOverlayShowWeather(this)); OverlayWidgetService.startOrUpdate(this); render()
            })

            body.addView(section(AppLang.t(this, "weather")))
            body.addView(makeV29Row("${AppLang.t(this, "hide_city_name")}:  ${onOff(Prefs.isHideCityName(this))}") {
                Prefs.setHideCityName(this, !Prefs.isHideCityName(this)); OverlayWidgetService.startOrUpdate(this); render()
            })
            body.addView(makeV29Row(AppLang.t(this, "close")) { dialog.dismiss() })
        }
        render()
        dialog.setContentView(card)
        dialog.show()
    }

    private fun showRemoteMappingDialog() {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))

        val card = makeV29Card()
        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(460), dp(420))
        }
        val body = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        scroll.addView(body)
        card.addView(scroll)

        fun render() {
            body.removeAllViews()
            body.addView(android.widget.TextView(this).apply {
                text = "🎮  ${AppLang.t(this@SettingsActivity, "remote_mapping")}"
                setTextColor(Color.WHITE)
                textSize = 17f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, dp(6))
            })
            body.addView(makeV29Row("⚙  ${AppLang.t(this, "enable_accessibility")}") {
                try { startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
            })
            val homeOn = Prefs.isRemoteHomeOverride(this)
            body.addView(makeV29Row("${AppLang.t(this, "home_button_override")}:  ${if (homeOn) "✓ ON" else "☐ OFF"}") {
                Prefs.setRemoteHomeOverride(this, !homeOn)
                render()
            })

            for (slot in 1..4) {
                val kc = Prefs.getHotkeyKeyCode(this, slot)
                val pkg = Prefs.getHotkeyPkg(this, slot)
                val appLabel = when (pkg) {
                    "" -> "—"
                    packageName -> "Fast TV Launcher"
                    "__LIVE_TV__" -> AppLang.t(this, "live_tv")
                    else -> try {
                        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                    } catch (_: Exception) { pkg }
                }
                body.addView(makeV29Row("${AppLang.t(this, "hotkey_slot")} $slot  (KC:$kc)  →  $appLabel") {
                    showHotkeySlotDialog(slot) { render() }
                })
            }
            body.addView(makeV29Row(AppLang.t(this, "close")) { dialog.dismiss() })
        }
        render()
        dialog.setContentView(card)
        dialog.show()
    }

    private fun showHotkeySlotDialog(slot: Int, onDone: () -> Unit) {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))

        val card = makeV29Card()
        card.addView(android.widget.TextView(this).apply {
            text = "${AppLang.t(this@SettingsActivity, "hotkey_slot")} $slot"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(makeV29Row("🔘  ${AppLang.t(this, "learn_key")}") {
            Prefs.setLearningSlot(this, slot)
            android.widget.Toast.makeText(this, AppLang.t(this, "press_remote_key"), android.widget.Toast.LENGTH_LONG).show()
            dialog.dismiss()
        })
        card.addView(makeV29Row("📱  ${AppLang.t(this, "select_app")}") {
            dialog.dismiss()
            val apps = mutableListOf(
                "Fast TV Launcher" to packageName,
                AppLang.t(this, "live_tv") to "__LIVE_TV__"
            )
            val pm = packageManager
            val qIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            val tvIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER)
            val foundMap = LinkedHashMap<String, String>()
            (pm.queryIntentActivities(tvIntent, 0) + pm.queryIntentActivities(qIntent, 0)).forEach { ri ->
                val pkg = ri.activityInfo.packageName
                if (pkg != packageName && !foundMap.containsKey(pkg)) {
                    foundMap[pkg] = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
                }
            }
            foundMap.entries.sortedBy { it.value.lowercase() }.forEach { (pkg, lbl) -> apps.add(lbl to pkg) }
            val labels = apps.map { it.first }.toTypedArray()
            android.app.AlertDialog.Builder(this)
                .setTitle(AppLang.t(this, "select_app"))
                .setItems(labels) { _, which ->
                    Prefs.setHotkeyPkg(this, slot, apps[which].second)
                    onDone()
                }
                .setNegativeButton(AppLang.t(this, "cancel"), null)
                .show()
        })
        card.addView(makeV29Row("🗑  ${AppLang.t(this, "clear_mapping")}") {
            Prefs.clearHotkey(this, slot)
            dialog.dismiss()
            onDone()
        })
        dialog.setContentView(card)
        dialog.show()
    }
}
