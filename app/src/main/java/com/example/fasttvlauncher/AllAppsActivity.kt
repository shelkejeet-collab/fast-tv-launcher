package com.example.fasttvlauncher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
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

    private val prefs by lazy { getSharedPreferences("fast_tv_launcher_prefs", Context.MODE_PRIVATE) }

    private lateinit var grid: GridLayout
    private lateinit var tvClock: TextView
    private lateinit var tvWeather: TextView
    private lateinit var tvHint: TextView
    private lateinit var ivNetIcon: ImageView
    private lateinit var btnVpn: FrameLayout

    private lateinit var optionsOverlay: FrameLayout
    private lateinit var optionsPanel: LinearLayout
    private lateinit var ivOptIcon: ImageView
    private lateinit var tvOptName: TextView
    private lateinit var tvOptVer: TextView
    private lateinit var btnOptOpen: TextView
    private lateinit var btnOptMove: TextView
    private lateinit var btnOptHide: TextView
    private lateinit var btnOptInfo: TextView
    private lateinit var btnOptUninstall: TextView

    private var allApps: MutableList<InstalledApp> = mutableListOf()
    private var visibleApps: MutableList<InstalledApp> = mutableListOf()
    private var queryText = ""
    private var selectedApp: InstalledApp? = null
    private var movingPkg: String? = null
    private var focusPkgAfterRender: String? = null
    private val cols = 6

    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            tvClock.text = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now)
            tvClock.visibility = if (Prefs.getShowClock(this@AllAppsActivity)) View.VISIBLE else View.GONE
            tvWeather.visibility = if (Prefs.getShowWeather(this@AllAppsActivity)) View.VISIBLE else View.GONE
            updateNetworkIcons()
            handler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        loadAppsAndRender()
        WeatherNewsHelper.fetchWeather { w -> runOnUiThread { tvWeather.text = w } }
    }

    override fun onResume() {
        super.onResume()
        OverlayWidgetService.setLauncherVisible(this, true)
        loadAppsAndRender()
        handler.post(clockTick)
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        OverlayWidgetService.setLauncherVisible(this, false)
        super.onPause()
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#1E3A5F"),
                    Color.parseColor("#162A47"),
                    Color.parseColor("#0F1E36")
                )
            )
        }

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(12))
        }

        // === TOP BAR (White Vector Icons matching Home screen) ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        // Dynamic Ethernet / Wi-Fi icon
        val netPair = makeVectorIconButtonWithImage(drawWifiIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_WIFI_SETTINGS)
        }
        ivNetIcon = netPair.second
        topBar.addView(netPair.first)

        // Auto-hide VPN Shield icon
        btnVpn = makeVectorIconButton(drawVpnIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_VPN_SETTINGS)
        }
        btnVpn.visibility = View.GONE
        topBar.addView(btnVpn)

        // Bluetooth icon
        topBar.addView(makeVectorIconButton(drawBluetoothIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS)
        })

        // Live TV icon -> TV / Input Dialog (shows CRICFy TV & custom IPTV apps + HDMI)
        topBar.addView(makeVectorIconButton(drawTvIcon()) {
            AppUtils.showTvInputDialog(this)
        })

        // Settings gear icon -> Quick Settings popup
        topBar.addView(makeVectorIconButton(drawGearIcon()) {
            showQuickSettingsPopup()
        })

        // Refresh icon
        topBar.addView(makeVectorIconButton(drawRefreshIcon()) {
            loadAppsAndRender()
            WeatherNewsHelper.fetchWeather { w -> runOnUiThread { tvWeather.text = w } }
            Toast.makeText(this, "Apps refreshed", Toast.LENGTH_SHORT).show()
        })

        val spacerTop = View(this)
        topBar.addView(spacerTop, LinearLayout.LayoutParams(0, 1, 1f))

        tvClock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(10), 0)
        }
        tvWeather = TextView(this).apply {
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 13f
            text = "Shevgaon"
        }
        topBar.addView(tvClock)
        topBar.addView(tvWeather)
        outer.addView(topBar)

        // === SUB-HEADER: <- Home | All Apps | Search apps... ===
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
            setPadding(dp(12), 0, dp(18), 0)
        }
        header.addView(title)

        val etSearch = EditText(this).apply {
            hint = "Search apps..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setSingleLine(true)
            background = roundBg("#CC0B1424", "#475569", 10f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    queryText = s?.toString().orEmpty()
                    renderGrid()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        header.addView(etSearch, LinearLayout.LayoutParams(dp(260), LinearLayout.LayoutParams.WRAP_CONTENT))
        outer.addView(header)

        // === 6-COLUMN APP GRID ===
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        grid = GridLayout(this).apply {
            columnCount = cols
            useDefaultMargins = false
        }
        scroll.addView(grid)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        tvHint = TextView(this).apply {
            text = "Long-press OK on any app for Move / Hide / App Info / Uninstall  •  BACK to Home"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        outer.addView(tvHint)
        root.addView(outer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // === ATV LAUNCHER-STYLE RIGHT OPTIONS PANEL (High-Contrast Dark Blue) ===
        optionsOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#88000000"))
            visibility = View.GONE
            isClickable = true
            setOnClickListener { closeOptionsPanel() }
        }
        optionsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#F50B1424", "#334155", 14f)
            setPadding(dp(20), dp(22), dp(20), dp(20))
            isClickable = true
        }

        val appHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        ivOptIcon = ImageView(this)
        appHeader.addView(ivOptIcon, LinearLayout.LayoutParams(dp(44), dp(44)))

        val nameWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        tvOptName = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        tvOptVer = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
        }
        nameWrap.addView(tvOptName)
        nameWrap.addView(tvOptVer)
        appHeader.addView(nameWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        optionsPanel.addView(appHeader)

        val divider = View(this).apply { setBackgroundColor(Color.parseColor("#334155")) }
        optionsPanel.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
            bottomMargin = dp(12)
        })

        btnOptOpen = makePanelButton("Open") {
            val app = selectedApp
            closeOptionsPanel()
            if (app != null) AppUtils.launchPackage(this, app.packageName)
        }
        btnOptMove = makePanelButton("Move") {
            val app = selectedApp
            closeOptionsPanel()
            if (app != null) startMoveMode(app.packageName)
        }
        btnOptHide = makePanelButton("Hide") {
            val app = selectedApp
            closeOptionsPanel()
            if (app != null) {
                val hidden = getHiddenApps().toMutableSet()
                hidden.add(app.packageName)
                setHiddenApps(hidden)
                Toast.makeText(this, "${app.label} hidden (restore in Settings)", Toast.LENGTH_SHORT).show()
                loadAppsAndRender()
            }
        }
        btnOptInfo = makePanelButton("App Info") {
            val app = selectedApp
            closeOptionsPanel()
            if (app != null) {
                try {
                    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${app.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(i)
                } catch (_: Exception) {
                    Toast.makeText(this, "App Info उघडता आले नाही", Toast.LENGTH_SHORT).show()
                }
            }
        }
        btnOptUninstall = makePanelButton("Uninstall", isDanger = true) {
            val app = selectedApp
            closeOptionsPanel()
            if (app != null) {
                try {
                    val i = Intent(Intent.ACTION_DELETE).apply {
                        data = Uri.parse("package:${app.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(i)
                } catch (_: Exception) {
                    Toast.makeText(this, "Uninstall dialog उघडता आला नाही", Toast.LENGTH_SHORT).show()
                }
            }
        }

        optionsPanel.addView(btnOptOpen)
        optionsPanel.addView(btnOptMove)
        optionsPanel.addView(btnOptHide)
        optionsPanel.addView(btnOptInfo)
        optionsPanel.addView(btnOptUninstall)
val btnOptHidden = makePanelButton("Hidden Apps (✓)") {
            closeOptionsPanel()
            showHiddenAppsChecklist()
        }
        optionsPanel.addView(btnOptHidden)
        val panelLp = FrameLayout.LayoutParams(dp(300), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = dp(32)
        }
        optionsOverlay.addView(optionsPanel, panelLp)
        root.addView(optionsOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        return root
    }

    private fun getHiddenApps(): Set<String> =
        prefs.getStringSet("hidden_apps", emptySet())?.toSet() ?: emptySet()

    private fun setHiddenApps(set: Set<String>) {
        prefs.edit().putStringSet("hidden_apps", HashSet(set)).commit()
    }

    private fun showHiddenAppsChecklist() {
        val allInstalled = AppUtils.getInstalledLaunchableApps(this)
            .sortedBy { it.label.lowercase() }
        val hidden = getHiddenApps().toMutableSet()
        val labels = allInstalled.map { it.label }.toTypedArray()
        val checked = BooleanArray(allInstalled.size) { i ->
            hidden.contains(allInstalled[i].packageName)
        }
        val d = AlertDialog.Builder(this)
            .setTitle("Hidden Apps (✓ = लपवलेले)")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val pkg = allInstalled[which].packageName
                if (isChecked) hidden.add(pkg) else hidden.remove(pkg)
                setHiddenApps(hidden)
            }
            .setPositiveButton("Done") { _, _ ->
                loadAppsAndRender()
            }
            .setOnCancelListener {
                loadAppsAndRender()
            }
            .create()
        d.show()
        d.window?.setGravity(Gravity.END or Gravity.CENTER_VERTICAL)
        d.window?.setLayout(dp(360), dp(520))
    }

    private fun getAppOrder(): List<String> =
        prefs.getString("all_apps_custom_order", "")?.split("||")?.filter { it.isNotBlank() } ?: emptyList()

    private fun setAppOrder(order: List<String>) {
        prefs.edit().putString("all_apps_custom_order", order.joinToString("||")).apply()
    }

    private fun loadAppsAndRender() {
        val raw = AppUtils.getInstalledLaunchableApps(this)
        val hidden = getHiddenApps()
        val order = getAppOrder()
        val orderMap = order.withIndex().associate { it.value to it.index }

        allApps = raw
            .filter { !hidden.contains(it.packageName) }
            .sortedWith(compareBy<InstalledApp>({ orderMap[it.packageName] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
            .toMutableList()

        renderGrid()
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val pm = packageManager
        visibleApps = allApps
            .filter { queryText.isBlank() || it.label.contains(queryText, ignoreCase = true) }
            .toMutableList()

        var viewToFocus: View? = null

        visibleApps.forEachIndexed { idx, app ->
            val isMovingThis = app.packageName == movingPkg
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeCardSelector(isMovingThis)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    if (movingPkg != null) {
                        if (movingPkg == app.packageName) {
                            finishMoveMode()
                        } else {
                            movingPkg = null
                            finishMoveMode()
                        }
                    } else {
                        AppUtils.launchPackage(this@AllAppsActivity, app.packageName)
                    }
                }
                setOnLongClickListener {
                    if (movingPkg == null) {
                        openOptionsPanel(app)
                    }
                    true
                }
                setOnKeyListener { _, keyCode, event ->
                    if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                    if (keyCode == KeyEvent.KEYCODE_MENU) {
                        if (movingPkg == null) openOptionsPanel(app)
                        return@setOnKeyListener true
                    }
                    if (movingPkg != null && movingPkg == app.packageName) {
                        when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                moveAppBy(app.packageName, -1)
                                return@setOnKeyListener true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                moveAppBy(app.packageName, +1)
                                return@setOnKeyListener true
                            }
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                moveAppBy(app.packageName, -cols)
                                return@setOnKeyListener true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                moveAppBy(app.packageName, +cols)
                                return@setOnKeyListener true
                            }
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                                finishMoveMode()
                                return@setOnKeyListener true
                            }
                        }
                    }
                    false
                }
            }

            val iv = ImageView(this).apply {
                try {
                    setImageDrawable(pm.getApplicationIcon(app.packageName))
                } catch (_: Exception) {
                }
            }
            val tv = TextView(this).apply {
                text = if (isMovingThis) "✥ ${app.label}" else app.label
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = if (isMovingThis) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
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

            if (app.packageName == focusPkgAfterRender || (focusPkgAfterRender == null && idx == 0 && isMovingThis)) {
                viewToFocus = card
            }
        }

        if (viewToFocus != null) {
            val v = viewToFocus
            grid.post { v?.requestFocus() }
        }
    }

    private fun startMoveMode(pkg: String) {
        if (queryText.isNotBlank()) {
            Toast.makeText(this, "Move करताना Search रिकामा करा", Toast.LENGTH_SHORT).show()
            return
        }
        movingPkg = pkg
        focusPkgAfterRender = pkg
        tvHint.text = "MOVE MODE: Use ↑ ↓ ← → D-pad to move app  •  Press OK or BACK to save"
        tvHint.setTextColor(Color.parseColor("#60A5FA"))
        renderGrid()
    }

    private fun moveAppBy(pkg: String, delta: Int) {
        val from = allApps.indexOfFirst { it.packageName == pkg }
        if (from < 0) return
        val n = allApps.size
        if (n <= 1) return

        // 360-degree wrap-around in all 4 directions
        var to = from + delta
        if (to < 0) to = (n - 1)
        if (to >= n) to = 0

        val item = allApps.removeAt(from)
        allApps.add(to, item)
        focusPkgAfterRender = pkg
        renderGrid()
    }

    private fun finishMoveMode() {
        val pkg = movingPkg
        movingPkg = null
        setAppOrder(allApps.map { it.packageName })
        focusPkgAfterRender = pkg
        tvHint.text = "Long-press OK on any app for Move / Hide / App Info / Uninstall  •  BACK to Home"
        tvHint.setTextColor(Color.parseColor("#CBD5E1"))
        Toast.makeText(this, "App position saved", Toast.LENGTH_SHORT).show()
        renderGrid()
    }

    private fun openOptionsPanel(app: InstalledApp) {
        selectedApp = app
        try {
            ivOptIcon.setImageDrawable(packageManager.getApplicationIcon(app.packageName))
        } catch (_: Exception) {
        }
        tvOptName.text = app.label
        val ver = try {
            packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
        tvOptVer.text = if (ver.isNotBlank()) "v$ver" else app.packageName
        optionsOverlay.visibility = View.VISIBLE
        btnOptOpen.requestFocus()
    }

    private fun closeOptionsPanel() {
        val prevPkg = selectedApp?.packageName
        optionsOverlay.visibility = View.GONE
        if (prevPkg != null) {
            focusPkgAfterRender = prevPkg
            renderGrid()
        }
    }

    override fun onBackPressed() {
        when {
            optionsOverlay.visibility == View.VISIBLE -> closeOptionsPanel()
            movingPkg != null -> finishMoveMode()
            else -> super.onBackPressed()
        }
    }

    private fun showQuickSettingsPopup() {
        val items = arrayOf("Launcher Settings", "Android System Settings")
        val d = AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(items) { _, which ->
                if (which == 0) {
                    startActivity(Intent(this, SettingsActivity::class.java))
                } else {
                    AppUtils.openSystemSettings(this, Settings.ACTION_SETTINGS)
                }
            }
            .setNegativeButton("Close", null)
            .create()
        d.show()
        d.window?.setLayout(dp(380), WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun updateNetworkIcons() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            val caps = if (net != null) cm.getNetworkCapabilities(net) else null
            val hasEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            val hasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

            ivNetIcon.setImageBitmap(if (hasEthernet) drawEthernetIcon() else drawWifiIcon())
            btnVpn.visibility = if (hasVpn) View.VISIBLE else View.GONE
        } catch (_: Exception) {
            btnVpn.visibility = View.GONE
        }
    }

    private fun makeCardSelector(isMoving: Boolean): StateListDrawable {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor(if (isMoving) "#1D4ED8" else "#1E293B"))
            setStroke(dp(2), Color.parseColor(if (isMoving) "#93C5FD" else "#3B82F6"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor(if (isMoving) "#1E40AF" else "#C20B1424"))
            setStroke(dp(1), Color.parseColor(if (isMoving) "#60A5FA" else "#26FFFFFF"))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun makePanelButton(label: String, isDanger: Boolean = false, onClick: () -> Unit): TextView {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(Color.parseColor(if (isDanger) "#DC2626" else "#2563EB"))
            setStroke(dp(2), Color.parseColor(if (isDanger) "#FCA5A5" else "#93C5FD"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(Color.parseColor("#1E293B"))
            setStroke(dp(1), Color.parseColor("#334155"))
        }
        val sel = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            background = sel
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
    }

    private fun makePill(text: String, onClick: () -> Unit): TextView {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#2563EB"))
            setStroke(dp(2), Color.parseColor("#93C5FD"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#C20B1424"))
            setStroke(dp(1), Color.parseColor("#475569"))
        }
        val sel = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = sel
            setPadding(dp(14), dp(7), dp(14), dp(7))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
        }
    }

    private fun roundBg(fillHex: String, strokeHex: String, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
        }

    // === WHITE VECTOR ICON DRAWING HELPERS (NO XML NEEDED) ===
    private fun makeVectorIconButton(bmp: Bitmap, onClick: () -> Unit): FrameLayout =
        makeVectorIconButtonWithImage(bmp, onClick).first

    private fun makeVectorIconButtonWithImage(bmp: Bitmap, onClick: () -> Unit): Pair<FrameLayout, ImageView> {
        val wrap = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#2563EB"))
                    setStroke(dp(2), Color.parseColor("#93C5FD"))
                })
                addState(intArrayOf(), GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#990B1424"))
                    setStroke(dp(1), Color.parseColor("#33FFFFFF"))
                })
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginEnd = dp(8)
            }
        }
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        wrap.addView(iv, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        return wrap to iv
    }

    private fun newIconCanvas(): Pair<Bitmap, Canvas> {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        return bmp to Canvas(bmp)
    }

    private fun whiteStroke(width: Float = 5f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun whiteFill() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private fun drawWifiIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = whiteStroke(5f)
        c.drawArc(RectF(8f, 14f, 56f, 62f), 225f, 90f, false, p)
        c.drawArc(RectF(18f, 24f, 46f, 52f), 225f, 90f, false, p)
        c.drawCircle(32f, 46f, 4f, whiteFill())
        return bmp
    }

    private fun drawEthernetIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = whiteStroke(4.5f)
        c.drawRoundRect(RectF(12f, 14f, 52f, 46f), 6f, 6f, p)
        c.drawLine(22f, 14f, 22f, 26f, p)
        c.drawLine(32f, 14f, 32f, 26f, p)
        c.drawLine(42f, 14f, 42f, 26f, p)
        c.drawLine(26f, 46f, 26f, 54f, p)
        c.drawLine(38f, 46f, 38f, 54f, p)
        return bmp
    }

    private fun drawVpnIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val path = Path().apply {
            moveTo(32f, 8f)
            lineTo(52f, 16f)
            lineTo(52f, 33f)
            quadTo(52f, 49f, 32f, 57f)
            quadTo(12f, 49f, 12f, 33f)
            lineTo(12f, 16f)
            close()
        }
        c.drawPath(path, whiteStroke(4.5f))
        c.drawCircle(32f, 30f, 5f, whiteFill())
        c.drawLine(32f, 35f, 32f, 44f, whiteStroke(4.5f))
        return bmp
    }

    private fun drawBluetoothIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val path = Path().apply {
            moveTo(19f, 21f)
            lineTo(44f, 43f)
            lineTo(32f, 54f)
            lineTo(32f, 10f)
            lineTo(44f, 21f)
            lineTo(19f, 43f)
        }
        c.drawPath(path, whiteStroke(4.8f))
        return bmp
    }

    private fun drawTvIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = whiteStroke(4.5f)
        c.drawRoundRect(RectF(8f, 14f, 56f, 46f), 6f, 6f, p)
        c.drawLine(22f, 54f, 42f, 54f, p)
        c.drawLine(32f, 46f, 32f, 54f, p)
        return bmp
    }

    private fun drawGearIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = whiteStroke(4.8f)
        c.drawCircle(32f, 32f, 14f, p)
        c.drawCircle(32f, 32f, 5.5f, p)
        for (deg in 0 until 360 step 45) {
            val rad = Math.toRadians(deg.toDouble())
            val sx = 32f + (Math.cos(rad) * 16f).toFloat()
            val sy = 32f + (Math.sin(rad) * 16f).toFloat()
            val ex = 32f + (Math.cos(rad) * 24f).toFloat()
            val ey = 32f + (Math.sin(rad) * 24f).toFloat()
            c.drawLine(sx, sy, ex, ey, p)
        }
        return bmp
    }

    private fun drawRefreshIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = whiteStroke(4.8f)
        c.drawArc(RectF(12f, 12f, 52f, 52f), 40f, 290f, false, p)
        val arrow = Path().apply {
            moveTo(46f, 11f)
            lineTo(50f, 24f)
            lineTo(37f, 23f)
        }
        c.drawPath(arrow, p)
        return bmp
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
