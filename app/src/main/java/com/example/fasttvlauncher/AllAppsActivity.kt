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
import android.view.KeyEvent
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
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AllAppsActivity : AppCompatActivity() {

    private val cols = 6
    private lateinit var grid: GridLayout
    private lateinit var tvClock: TextView
    private lateinit var tvWeather: TextView
    private lateinit var tvFooter: TextView
    private var allApps: List<InstalledApp> = emptyList()
    private var queryText = ""
    private var movingPkg: String? = null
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val pkg = movingPkg
        if (pkg != null && event.action == KeyEvent.ACTION_DOWN) {
            val list = orderedVisibleApps().map { it.packageName }.toMutableList()
            val idx = list.indexOf(pkg)
            if (idx >= 0) {
                val target = when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> (idx - 1).coerceAtLeast(0)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> (idx + 1).coerceAtMost(list.lastIndex)
                    KeyEvent.KEYCODE_DPAD_UP -> (idx - cols).coerceAtLeast(0)
                    KeyEvent.KEYCODE_DPAD_DOWN -> (idx + cols).coerceAtMost(list.lastIndex)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                        movingPkg = null
                        tvFooter.text = "OK लाँग-प्रेस करा: Move / Hide / App Info / Uninstall  •  BACK: Home"
                        renderGrid()
                        Toast.makeText(this, "नवीन जागा सेव्ह झाली", Toast.LENGTH_SHORT).show()
                        return true
                    }
                    else -> return super.dispatchKeyEvent(event)
                }
                if (target != idx) {
                    list.removeAt(idx)
                    list.add(target, pkg)
                    Prefs.setAppOrder(this, list)
                    renderGrid()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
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

        // Clean header: ← Home | All Apps | Search apps... (no Z-A / Hidden clutter!)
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
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val etSearch = EditText(this).apply {
            hint = "Search apps..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setSingleLine(true)
            setBackgroundResource(R.drawable.bg_app_card)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    queryText = s?.toString().orEmpty()
                    renderGrid()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        header.addView(etSearch, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
        outer.addView(header)

        val scroll = ScrollView(this)
        grid = GridLayout(this).apply {
            columnCount = cols
            useDefaultMargins = false
        }
        scroll.addView(grid)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        tvFooter = TextView(this).apply {
            text = "OK लाँग-प्रेस करा: Move / Hide / App Info / Uninstall  •  BACK: Home"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        outer.addView(tvFooter)
        return outer
    }

    private fun orderedVisibleApps(): List<InstalledApp> {
        val hidden = Prefs.getHiddenPackages(this)
        val visible = allApps.filter { !hidden.contains(it.packageName) }
        val customOrder = Prefs.getAppOrder(this)
        return if (customOrder.isEmpty()) {
            visible.sortedBy { it.label.lowercase() }
        } else {
            visible.sortedWith(compareBy<InstalledApp>(
                { val idx = customOrder.indexOf(it.packageName); if (idx >= 0) idx else Int.MAX_VALUE },
                { it.label.lowercase() }
            ))
        }
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val pm = packageManager
        val filtered = orderedVisibleApps()
            .filter { queryText.isBlank() || it.label.contains(queryText, ignoreCase = true) }

        var viewToFocus: View? = null
        filtered.forEach { app ->
            val isMoving = (app.packageName == movingPkg)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (isMoving) {
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#0284C7"))
                        setStroke(dp(3), Color.parseColor("#FACC15"))
                        cornerRadius = dp(12).toFloat()
                    }
                } else {
                    resources.getDrawable(R.drawable.bg_app_card, theme)
                }
                setPadding(dp(10), dp(12), dp(10), dp(12))
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    if (movingPkg == null) {
                        AppUtils.launchPackage(this@AllAppsActivity, app.packageName)
                    }
                }
                setOnLongClickListener {
                    if (movingPkg == null) showAtvStyleMenu(app)
                    true
                }
            }
            if (isMoving) viewToFocus = card

            val iv = ImageView(this).apply {
                try { setImageDrawable(pm.getApplicationIcon(app.packageName)) } catch (_: Exception) {}
            }
            val tv = TextView(this).apply {
                text = (if (isMoving) "✥ " else "") + app.label
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = if (isMoving) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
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
        viewToFocus?.post { viewToFocus?.requestFocus() }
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

        val btnMove = makeMenuItem("✥   Move (↑ ↓ ← →)") {
            dialog.dismiss()
            if (queryText.isNotEmpty()) {
                queryText = ""
            }
            movingPkg = app.packageName
            tvFooter.text = "MOVE MODE: रिमोटने ↑ ↓ ← → सरकवा आणि OK दाबून सेव्ह करा!"
            renderGrid()
        }
        panel.addView(btnMove)

        panel.addView(makeMenuItem("Hide") {
            Prefs.hidePackage(this, app.packageName)
            Toast.makeText(this, "${app.label} लपवले (Settings मध्ये Unhide करा)", Toast.LENGTH_SHORT).show()
            renderGrid()
            dialog.dismiss()
        })

        panel.addView(makeMenuItem("ℹ   App Info") {
            dialog.dismiss()
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${app.packageName}")
                })
            } catch (_: Exception) {}
        })

        panel.addView(makeMenuItem("✕   Uninstall") {
            dialog.dismiss()
            try {
                startActivity(Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.parse("package:${app.packageName}")
                })
            } catch (_: Exception) {}
        })

        dialog.setContentView(panel)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.END)
            setLayout(dp(270), WindowManager.LayoutParams.MATCH_PARENT)
            setDimAmount(0.45f)
        }
        dialog.show()
        btnMove.requestFocus()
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
