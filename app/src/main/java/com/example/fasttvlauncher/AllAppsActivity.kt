package com.example.fasttvlauncher

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AllAppsActivity : AppCompatActivity() {

    private lateinit var grid: GridLayout
    private lateinit var tvClock: TextView
    private lateinit var tvWeather: TextView
    private var allApps: List<InstalledApp> = emptyList()
    private var sortMode = 0 // 0 = Custom Order, 1 = A-Z, 2 = Z-A
    private var queryText = ""
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            tvClock.text = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now)
            handler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        allApps = AppUtils.getInstalledLaunchableApps(this)
        setContentView(buildUi())
        renderGrid()
        WeatherNewsHelper.fetchWeather { w -> runOnUiThread { tvWeather.text = w } }
    }

    override fun onResume() {
        super.onResume()
        allApps = AppUtils.getInstalledLaunchableApps(this)
        renderGrid()
        OverlayWidgetService.setLauncherVisible(this, true)
        handler.post(clockTick)
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        OverlayWidgetService.setLauncherVisible(this, false)
        super.onPause()
    }

    private fun buildUi(): View {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A1320"))
            setPadding(dp(24), dp(18), dp(24), dp(14))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        topBar.addView(makePill("📶") { AppUtils.openSystemSettings(this, Settings.ACTION_WIFI_SETTINGS) })
        topBar.addView(makePill("ᛒ") { AppUtils.openSystemSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS) })
        topBar.addView(makePill("⚙") { startActivity(Intent(this, SettingsActivity::class.java)) })
        topBar.addView(makePill("📺 TV / Input") { AppUtils.showTvInputDialog(this) })
        topBar.addView(makePill("↻") {
            allApps = AppUtils.getInstalledLaunchableApps(this)
            renderGrid()
        })

        val centerSpacer = LinearLayout(this).apply { gravity = Gravity.CENTER }
        centerSpacer.addView(makePill("♪ SmartTube / Media") { AppUtils.launchSmartTubeOrYouTube(this) })
        topBar.addView(centerSpacer, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        tvClock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(10), 0)
        }
        tvWeather = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            text = "⛅ Shevgaon"
        }
        topBar.addView(tvClock)
        topBar.addView(tvWeather)
        outer.addView(topBar)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        header.addView(makePill("← Home") { finish() })
        val title = TextView(this).apply {
            text = "All Apps"
            setTextColor(Color.WHITE)
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), 0, dp(16), 0)
        }
        header.addView(title)

        val etSearch = EditText(this).apply {
            hint = "Search apps..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setSingleLine(true)
            setBackgroundResource(R.drawable.bg_app_card)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    queryText = s?.toString().orEmpty()
                    renderGrid()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        header.addView(etSearch, LinearLayout.LayoutParams(dp(200), LinearLayout.LayoutParams.WRAP_CONTENT))

        header.addView(View(this), LinearLayout.LayoutParams(dp(10), 1))
        val sortBtn = makePill("⇅ Order") {}
        sortBtn.setOnClickListener {
            sortMode = (sortMode + 1) % 3
            sortBtn.text = when (sortMode) {
                1 -> "⇅ A–Z"
                2 -> "⇅ Z–A"
                else -> "⇅ Order"
            }
            renderGrid()
        }
        header.addView(sortBtn)
        header.addView(makePill("👁 Hidden") { showHiddenDialog() })
        outer.addView(header)

        val scroll = ScrollView(this)
        grid = GridLayout(this).apply {
            columnCount = 6
            useDefaultMargins = false
        }
        scroll.addView(grid)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val footer = TextView(this).apply {
            text = "OK लाँग-प्रेस करा: Move / Hide / App Info / Uninstall  •  BACK: Home"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        outer.addView(footer)
        return outer
    }

    private fun orderedVisibleApps(): List<InstalledApp> {
        val hidden = Prefs.getHiddenPackages(this)
        val visible = allApps.filter { !hidden.contains(it.packageName) }
        val customOrder = Prefs.getAppOrder(this)
        val ordered = if (customOrder.isEmpty()) {
            visible.sortedBy { it.label.lowercase() }
        } else {
            visible.sortedWith(compareBy<InstalledApp>(
                { val idx = customOrder.indexOf(it.packageName); if (idx >= 0) idx else Int.MAX_VALUE },
                { it.label.lowercase() }
            ))
        }
        return when (sortMode) {
            1 -> ordered.sortedBy { it.label.lowercase() }
            2 -> ordered.sortedByDescending { it.label.lowercase() }
            else -> ordered
        }
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val pm = packageManager
        val filtered = orderedVisibleApps()
            .filter { queryText.isBlank() || it.label.contains(queryText, ignoreCase = true) }

        filtered.forEach { app ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_app_card)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                isFocusable = true
                isClickable = true
                setOnClickListener { AppUtils.launchPackage(this@AllAppsActivity, app.packageName) }
                setOnLongClickListener {
                    showAtvStyleMenu(app)
                    true
                }
            }
            val iv = ImageView(this).apply {
                try {
                    setImageDrawable(pm.getApplicationIcon(app.packageName))
                } catch (_: Exception) {
                }
            }
            val tv = TextView(this).apply {
                text = app.label
                setTextColor(Color.WHITE)
                textSize = 12f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(8), 0, 0, 0)
            }
            card.addView(iv, LinearLayout.LayoutParams(dp(34), dp(34)))
            card.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val glp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(66)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            }
            grid.addView(card, glp)
        }
    }

    // === ATV LAUNCHER STYLE RIGHT-SIDE OPTIONS PANEL ===
    private fun showAtvStyleMenu(app: InstalledApp) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#F018273B"),
                    Color.parseColor("#F50D1726")
                )
            ).apply {
                setStroke(dp(1), Color.parseColor("#334155"))
            }
        }

        // App Header (Icon + Name + Version)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        val ivIcon = ImageView(this).apply {
            try { setImageDrawable(packageManager.getApplicationIcon(app.packageName)) } catch (_: Exception) {}
        }
        val verName = try {
            val pi = packageManager.getPackageInfo(app.packageName, 0)
            "v${pi.versionName ?: "1.0"}"
        } catch (_: Exception) {
            ""
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titleCol.addView(TextView(this).apply {
            text = app.label
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (verName.isNotEmpty()) {
            titleCol.addView(TextView(this).apply {
                text = verName
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
            })
        }
        header.addView(ivIcon, LinearLayout.LayoutParams(dp(44), dp(44)))
        header.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(header)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#334155"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(10)
            }
        }
        panel.addView(divider)

        val list = orderedVisibleApps().map { it.packageName }.toMutableList()
        val idx = list.indexOf(app.packageName)

        val btnMoveLeft = makeMenuItem("←   Move Left") {
            if (idx > 0) {
                list.removeAt(idx)
                list.add(idx - 1, app.packageName)
                Prefs.setAppOrder(this, list)
                sortMode = 0
                renderGrid()
            }
            dialog.dismiss()
        }
        panel.addView(btnMoveLeft)

        panel.addView(makeMenuItem("→   Move Right") {
            if (idx >= 0 && idx < list.lastIndex) {
                list.removeAt(idx)
                list.add(idx + 1, app.packageName)
                Prefs.setAppOrder(this, list)
                sortMode = 0
                renderGrid()
            }
            dialog.dismiss()
        })

        panel.addView(makeMenuItem("★   Move to Home Top") {
            if (idx >= 0) {
                list.removeAt(idx)
                list.add(0, app.packageName)
                Prefs.setAppOrder(this, list)
                sortMode = 0
                renderGrid()
                Toast.makeText(this, "${app.label} होमवर पहिले ठेवले", Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        })

        panel.addView(makeMenuItem("Hide") {
            Prefs.hidePackage(this, app.packageName)
            Toast.makeText(this, "${app.label} लपवले (Hidden मधून परत आणा)", Toast.LENGTH_SHORT).show()
            renderGrid()
            dialog.dismiss()
        })

        panel.addView(makeMenuItem("ℹ   App Info") {
            dialog.dismiss()
            try {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${app.packageName}")
                }
                startActivity(i)
            } catch (_: Exception) {
            }
        })

        panel.addView(makeMenuItem("✕   Uninstall") {
            dialog.dismiss()
            try {
                val i = Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.parse("package:${app.packageName}")
                }
                startActivity(i)
            } catch (_: Exception) {
            }
        })

        val spacer = View(this)
        panel.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        panel.addView(makeMenuItem("Hidden Apps") {
            dialog.dismiss()
            showHiddenDialog()
        })

        dialog.setContentView(panel)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.END)
            setLayout(dp(270), WindowManager.LayoutParams.MATCH_PARENT)
            setDimAmount(0.45f)
        }
        dialog.show()
        btnMoveLeft.requestFocus()
    }

    private fun makeMenuItem(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(16), dp(12), dp(16), dp(12))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#38BDF8"))
                    cornerRadius = dp(10).toFloat()
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(10).toFloat()
                }
            )
        }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) }
    }

    private fun showHiddenDialog() {
        val hiddenSet = Prefs.getHiddenPackages(this)
        val hiddenApps = allApps.filter { hiddenSet.contains(it.packageName) }
        if (hiddenApps.isEmpty()) {
            Toast.makeText(this, "एकही ॲप लपवलेले नाही", Toast.LENGTH_SHORT).show()
            return
        }
        val names = hiddenApps.map { "Unhide: ${it.label}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Hidden Apps")
            .setItems(names) { _, idx ->
                Prefs.unhidePackage(this, hiddenApps[idx].packageName)
                Toast.makeText(this, "${hiddenApps[idx].label} परत दाखवले", Toast.LENGTH_SHORT).show()
                renderGrid()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun makePill(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 12f
        setBackgroundResource(R.drawable.bg_pill_focus)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        isFocusable = true
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
