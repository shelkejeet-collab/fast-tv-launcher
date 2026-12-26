package com.example.fasttvlauncher

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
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
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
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

    private lateinit var grid: GridLayout
    private lateinit var ivNetIcon: ImageView
    private lateinit var ivVpnIcon: ImageView
    private lateinit var tvClock: TextView
    private lateinit var tvWeather: TextView
    private lateinit var tvFooter: TextView

    private var currentList: MutableList<InstalledApp> = mutableListOf()
    private var queryText = ""
    private var movingPkg: String? = null
    private var currentNetMode = -1
    private val handler = Handler(Looper.getMainLooper())
    private val cols = 6

    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            val timeStr = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now)
            val dateStr = SimpleDateFormat("EEE, dd MMM", Locale.ENGLISH).format(now)
            tvClock.text = "$timeStr  |  $dateStr"
            updateNetworkAndVpnIcons()
            handler.postDelayed(this, 4_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        reloadApps()
        WeatherNewsHelper.fetchWeather { w -> runOnUiThread { tvWeather.text = w } }
    }

    override fun onResume() {
        super.onResume()
        OverlayWidgetService.setLauncherVisible(this, true)
        reloadApps()
        updateNetworkAndVpnIcons()
        handler.removeCallbacks(clockTick)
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
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#0B1424"),
                    Color.parseColor("#070D17"),
                    Color.parseColor("#060A12")
                )
            )
            setPadding(dp(24), dp(14), dp(24), dp(12))
        }

        // === TOP BAR: Matching Crisp White Vector Icons ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        val netBtn = makeVectorIconButton(drawWifiIcon(offline = false)) {
            AppUtils.openSystemSettings(this, Settings.ACTION_WIFI_SETTINGS)
        }
        ivNetIcon = netBtn.getChildAt(0) as ImageView
        topBar.addView(netBtn)

        val vpnBtn = makeVectorIconButton(drawVpnShieldIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_VPN_SETTINGS)
        }
        ivVpnIcon = vpnBtn.getChildAt(0) as ImageView
        vpnBtn.visibility = View.GONE
        topBar.addView(vpnBtn)

        topBar.addView(makeVectorIconButton(drawBluetoothIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS)
        })
        topBar.addView(makeVectorIconButton(drawTvIcon()) {
            startActivity(Intent(this, IptvActivity::class.java))
        })
        topBar.addView(makeVectorIconButton(drawGearIcon()) {
            showQuickSettingsPopup()
        })
        topBar.addView(makeVectorIconButton(drawRefreshIcon()) {
            reloadApps()
            updateNetworkAndVpnIcons()
            WeatherNewsHelper.fetchWeather { w -> runOnUiThread { tvWeather.text = w } }
        })

        val spacer = View(this)
        topBar.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))

        tvClock = TextView(this).apply {
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
        }
        tvWeather = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            isSingleLine = true
            text = "⛅ Shevgaon"
            setPadding(dp(14), 0, 0, 0)
        }
        topBar.addView(tvClock)
        topBar.addView(tvWeather)
        outer.addView(topBar)

        // === CLEAN SUB-HEADER (NO Z-A / NO Hidden pills!) ===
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
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#131E30"))
                setStroke(dp(1), Color.parseColor("#2A3D58"))
                cornerRadius = dp(10).toFloat()
            }
            setPadding(dp(12), dp(7), dp(12), dp(7))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    queryText = s?.toString().orEmpty()
                    renderGrid(focusPkg = null)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        header.addView(etSearch, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
        outer.addView(header)

        // === 6-COLUMN APP GRID ===
        val scroll = ScrollView(this)
        grid = GridLayout(this).apply {
            columnCount = cols
            useDefaultMargins = false
        }
        scroll.addView(grid)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        tvFooter = TextView(this).apply {
            text = "OK लाँग-प्रेस करा: Move / Hide / App Info / Uninstall  •  BACK: Home"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        outer.addView(tvFooter)
        return outer
    }

    private fun reloadApps() {
        val hidden = Prefs.getHiddenPackages(this)
        val order = Prefs.getAppOrder(this)
        val all = AppUtils.getInstalledLaunchableApps(this).filterNot { it.packageName in hidden }
        currentList = all.sortedWith(compareBy<InstalledApp> {
            val idx = order.indexOf(it.packageName)
            if (idx >= 0) idx else Int.MAX_VALUE
        }.thenBy { it.label.lowercase() }).toMutableList()
        renderGrid(focusPkg = movingPkg)
    }

    private fun renderGrid(focusPkg: String?) {
        grid.removeAllViews()
        val pm = packageManager
        val display = if (queryText.isBlank()) currentList
        else currentList.filter { it.label.contains(queryText, ignoreCase = true) }

        var viewToFocus: View? = null
        display.forEach { app ->
            val isMoving = app.packageName == movingPkg
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeAppCardDrawable(isMoving)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                isFocusable = true
                isClickable = true
                isLongClickable = true
                setOnClickListener {
                    if (movingPkg != null) {
                        saveAndExitMoveMode()
                    } else {
                        AppUtils.launchPackage(this@AllAppsActivity, app.packageName)
                    }
                }
                setOnLongClickListener {
                    if (movingPkg == null) {
                        showAtvOptionsPanel(app)
                    }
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
                setTextColor(if (isMoving) Color.parseColor("#FEF08A") else Color.WHITE)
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
            if (focusPkg != null && app.packageName == focusPkg) {
                viewToFocus = card
            }
        }
        viewToFocus?.post { viewToFocus?.requestFocus() }
    }

    // === 4-DIRECTION (360°) MOVE MODE ===
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val pkg = movingPkg
        if (pkg != null && event.action == KeyEvent.ACTION_DOWN) {
            val idx = currentList.indexOfFirst { it.packageName == pkg }
            if (idx >= 0) {
                val target = when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (idx > 0) idx - 1 else idx
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (idx < currentList.lastIndex) idx + 1 else idx
                    KeyEvent.KEYCODE_DPAD_UP -> if (idx - cols >= 0) idx - cols else idx
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (idx + cols <= currentList.lastIndex) idx + cols else idx
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_BACK -> {
                        saveAndExitMoveMode()
                        return true
                    }
                    else -> return super.dispatchKeyEvent(event)
                }
                if (target != idx) {
                    val item = currentList.removeAt(idx)
                    currentList.add(target, item)
                    renderGrid(focusPkg = pkg)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun saveAndExitMoveMode() {
        val savedPkg = movingPkg
        movingPkg = null
        Prefs.setAppOrder(this, currentList.map { it.packageName })
        tvFooter.text = "OK लाँग-प्रेस करा: Move / Hide / App Info / Uninstall  •  BACK: Home"
        tvFooter.setTextColor(Color.parseColor("#94A3B8"))
        Toast.makeText(this, "अ‍ॅपची जागा सेव्ह झाली!", Toast.LENGTH_SHORT).show()
        renderGrid(focusPkg = savedPkg)
    }

    // === ATV LAUNCHER-STYLE RIGHT-SIDE OPTIONS PANEL (CRISP CONTRAST!) ===
    private fun showAtvOptionsPanel(app: InstalledApp) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2111D35"))
                setStroke(dp(1), Color.parseColor("#475569"))
                cornerRadius = 0f
            }
        }

        // Header: App icon + Name + Version
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(20))
        }
        val ivIcon = ImageView(this).apply {
            try {
                setImageDrawable(packageManager.getApplicationIcon(app.packageName))
            } catch (_: Exception) {
            }
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        val tvName = TextView(this).apply {
            text = app.label
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val versionName = try {
            packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
        val tvVer = TextView(this).apply {
            text = if (versionName.isNotEmpty()) "v$versionName" else app.packageName
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
            maxLines = 1
        }
        titleCol.addView(tvName)
        titleCol.addView(tvVer)
        hdr.addView(ivIcon, LinearLayout.LayoutParams(dp(44), dp(44)))
        hdr.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(hdr)

        val btnMove = makePanelOption("Move (↑ ↓ ← →)") {
            dialog.dismiss()
            if (queryText.isNotBlank()) {
                Toast.makeText(this, "Move साठी आधी Search रिकामा करा", Toast.LENGTH_SHORT).show()
                return@makePanelOption
            }
            movingPkg = app.packageName
            tvFooter.text = "MOVE MODE: ↑ ↓ ← → दाबून अ‍ॅप हलवा  •  OK किंवा BACK दाबून सेव्ह करा"
            tvFooter.setTextColor(Color.parseColor("#FACC15"))
            renderGrid(focusPkg = app.packageName)
        }
        panel.addView(btnMove)

        panel.addView(makePanelOption("Hide") {
            dialog.dismiss()
            Prefs.hidePackage(this, app.packageName)
            Toast.makeText(this, "${app.label} लपवले (Settings → Manage Hidden Apps)", Toast.LENGTH_SHORT).show()
            reloadApps()
        })

        panel.addView(makePanelOption("App Info") {
            dialog.dismiss()
            try {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        })

        panel.addView(makePanelOption("Uninstall") {
            dialog.dismiss()
            try {
                startActivity(
                    Intent(Intent.ACTION_DELETE)
                        .setData(Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        })

        dialog.setContentView(panel)
        dialog.window?.apply {
            setGravity(Gravity.END or Gravity.CENTER_VERTICAL)
            setLayout(dp(270), WindowManager.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
        btnMove.requestFocus()
    }

    private fun makePanelOption(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#2563EB"))
                    setStroke(dp(2), Color.parseColor("#93C5FD"))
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
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) }
        setOnClickListener { onClick() }
    }

    // === QUICK SETTINGS POPUP (Launcher Settings + Android Settings) ===
    private fun showQuickSettingsPopup() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB16233E"))
                setStroke(dp(1), Color.parseColor("#475569"))
                cornerRadius = dp(16).toFloat()
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val hdrIcon = ImageView(this).apply {
            setImageBitmap(drawGearIcon(Color.parseColor("#38BDF8")))
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) }
        }
        val hdrTitle = TextView(this).apply {
            text = "Quick Settings"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        headerRow.addView(hdrIcon)
        headerRow.addView(hdrTitle)
        box.addView(headerRow)

        val cardsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val launcherCard = makeQuickSettingTile(drawLauncherIcon(), "Launcher\nSettings") {
            dialog.dismiss()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val androidCard = makeQuickSettingTile(drawAndroidIcon(), "Android\nSettings") {
            dialog.dismiss()
            AppUtils.openSystemSettings(this, Settings.ACTION_SETTINGS)
        }
        cardsRow.addView(launcherCard, LinearLayout.LayoutParams(dp(145), dp(115)).apply { marginEnd = dp(12) })
        cardsRow.addView(androidCard, LinearLayout.LayoutParams(dp(145), dp(115)))
        box.addView(cardsRow)

        dialog.setContentView(box)
        dialog.window?.apply {
            setGravity(Gravity.TOP or Gravity.START)
            val lp = attributes
            lp.x = dp(24)
            lp.y = dp(56)
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT
            attributes = lp
        }
        dialog.show()
        launcherCard.requestFocus()
    }

    private fun makeQuickSettingTile(iconBmp: Bitmap, label: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setPadding(dp(12), dp(14), dp(12), dp(12))
            background = StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_focused),
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#2563EB"))
                        setStroke(dp(2), Color.parseColor("#93C5FD"))
                        cornerRadius = dp(14).toFloat()
                    }
                )
                addState(
                    intArrayOf(),
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#334155"))
                        setStroke(dp(1), Color.parseColor("#475569"))
                        cornerRadius = dp(14).toFloat()
                    }
                )
            }
            val iv = ImageView(this@AllAppsActivity).apply {
                setImageBitmap(iconBmp)
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { bottomMargin = dp(10) }
            }
            val tv = TextView(this@AllAppsActivity).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            }
            addView(iv)
            addView(tv)
            setOnClickListener { onClick() }
        }

    // === DYNAMIC NETWORK (RJ45 vs Wi-Fi) & VPN DETECTION ===
    private fun updateNetworkAndVpnIcons() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            var hasEthernet = false
            var hasWifi = false
            var hasVpn = false

            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) hasVpn = true
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) hasEthernet = true
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) hasWifi = true
            }
            cm.activeNetwork?.let { active ->
                cm.getNetworkCapabilities(active)?.let { caps ->
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) hasVpn = true
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) hasEthernet = true
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) hasWifi = true
                }
            }

            val newMode = when {
                hasEthernet -> 2
                hasWifi -> 1
                else -> 0
            }
            if (newMode != currentNetMode) {
                currentNetMode = newMode
                ivNetIcon.setImageBitmap(
                    when (newMode) {
                        2 -> drawEthernetIcon()
                        1 -> drawWifiIcon(offline = false)
                        else -> drawWifiIcon(offline = true)
                    }
                )
            }
            (ivVpnIcon.parent as? View)?.visibility = if (hasVpn) View.VISIBLE else View.GONE
        } catch (_: Exception) {
        }
    }

    // === WHITE VECTOR ICON DRAWING HELPERS ===
    private fun makeVectorIconButton(bmp: Bitmap, onClick: () -> Unit): FrameLayout {
        val wrap = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            background = StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_focused),
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#4438BDF8"))
                        setStroke(dp(1), Color.parseColor("#7DD3FC"))
                        cornerRadius = dp(18).toFloat()
                    }
                )
                addState(intArrayOf(), GradientDrawable().apply { setColor(Color.TRANSPARENT) })
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(6) }
        }
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        wrap.addView(iv, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        return wrap
    }

    private fun newIconCanvas(): Pair<Bitmap, Canvas> {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        return bmp to Canvas(bmp)
    }

    private fun strokePaint(color: Int = Color.WHITE, width: Float = 4.6f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun fillPaint(color: Int = Color.WHITE) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }

    private fun drawWifiIcon(offline: Boolean): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(if (offline) Color.parseColor("#94A3B8") else Color.WHITE, 4.8f)
        c.drawArc(RectF(6f, 14f, 58f, 66f), 225f, 90f, false, p)
        c.drawArc(RectF(15f, 24f, 49f, 58f), 225f, 90f, false, p)
        c.drawArc(RectF(23f, 34f, 41f, 52f), 225f, 90f, false, p)
        c.drawCircle(32f, 48f, 3.8f, fillPaint(if (offline) Color.parseColor("#94A3B8") else Color.WHITE))
        if (offline) c.drawLine(12f, 12f, 52f, 52f, strokePaint(Color.parseColor("#EF4444"), 4.6f))
        return bmp
    }

    private fun drawEthernetIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.2f)
        val path = Path().apply {
            moveTo(14f, 12f); lineTo(50f, 12f); lineTo(50f, 42f); lineTo(41f, 42f)
            lineTo(41f, 50f); lineTo(23f, 50f); lineTo(23f, 42f); lineTo(14f, 42f); close()
        }
        c.drawPath(path, p)
        c.drawLine(23f, 18f, 23f, 28f, strokePaint(Color.WHITE, 3.2f))
        c.drawLine(29f, 18f, 29f, 28f, strokePaint(Color.WHITE, 3.2f))
        c.drawLine(35f, 18f, 35f, 28f, strokePaint(Color.WHITE, 3.2f))
        c.drawLine(41f, 18f, 41f, 28f, strokePaint(Color.WHITE, 3.2f))
        return bmp
    }

    private fun drawVpnShieldIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.4f)
        val path = Path().apply {
            moveTo(32f, 8f); lineTo(52f, 16f); lineTo(52f, 31f)
            quadTo(52f, 47f, 32f, 56f); quadTo(12f, 47f, 12f, 31f); lineTo(12f, 16f); close()
        }
        c.drawPath(path, p)
        val chk = Path().apply { moveTo(22f, 32f); lineTo(29f, 39f); lineTo(43f, 24f) }
        c.drawPath(chk, strokePaint(Color.parseColor("#38BDF8"), 4.6f))
        return bmp
    }

    private fun drawBluetoothIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.4f)
        val path = Path().apply {
            moveTo(19f, 20f); lineTo(44f, 42f); lineTo(31f, 54f)
            lineTo(31f, 10f); lineTo(44f, 22f); lineTo(19f, 44f)
        }
        c.drawPath(path, p)
        return bmp
    }

    private fun drawTvIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.2f)
        c.drawRoundRect(RectF(8f, 16f, 56f, 46f), 6f, 6f, p)
        c.drawLine(22f, 52f, 42f, 52f, p)
        c.drawLine(32f, 46f, 32f, 52f, p)
        val tri = Path().apply { moveTo(28f, 25f); lineTo(28f, 37f); lineTo(39f, 31f); close() }
        c.drawPath(tri, fillPaint(Color.WHITE))
        return bmp
    }

    private fun drawGearIcon(color: Int = Color.WHITE): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(color, 4.4f)
        c.drawCircle(32f, 32f, 11f, p)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            c.drawLine(
                (32 + Math.cos(angle) * 16).toFloat(),
                (32 + Math.sin(angle) * 16).toFloat(),
                (32 + Math.cos(angle) * 23).toFloat(),
                (32 + Math.sin(angle) * 23).toFloat(),
                strokePaint(color, 6.2f)
            )
        }
        return bmp
    }

    private fun drawRefreshIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.6f)
        c.drawArc(RectF(12f, 12f, 52f, 52f), 25f, 300f, false, p)
        val arrow = Path().apply { moveTo(44f, 10f); lineTo(52f, 22f); lineTo(39f, 22f) }
        c.drawPath(arrow, p)
        return bmp
    }

    private fun drawLauncherIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val path = Path().apply { moveTo(12f, 52f); lineTo(32f, 12f); lineTo(52f, 52f); moveTo(20f, 39f); lineTo(44f, 39f) }
        c.drawPath(path, strokePaint(Color.WHITE, 4.8f))
        return bmp
    }

    private fun drawAndroidIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.2f)
        c.drawArc(RectF(14f, 22f, 50f, 58f), 180f, 180f, false, p)
        c.drawLine(14f, 40f, 50f, 40f, p)
        c.drawLine(22f, 24f, 16f, 14f, p)
        c.drawLine(42f, 24f, 48f, 14f, p)
        c.drawCircle(25f, 32f, 2.5f, fillPaint(Color.WHITE))
        c.drawCircle(39f, 32f, 2.5f, fillPaint(Color.WHITE))
        return bmp
    }

    private fun makeAppCardDrawable(isMoving: Boolean): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor(if (isMoving) "#3F2E05" else "#1A2D4A"))
                setStroke(dp(2), Color.parseColor(if (isMoving) "#FACC15" else "#38BDF8"))
                cornerRadius = dp(12).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable().apply {
                setColor(Color.parseColor(if (isMoving) "#2E2206" else "#131E30"))
                setStroke(dp(if (isMoving) 2 else 1), Color.parseColor(if (isMoving) "#FACC15" else "#22324A"))
                cornerRadius = dp(12).toFloat()
            }
        )
    }

    private fun makePill(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 12f
        isFocusable = true
        isClickable = true
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#2563EB"))
                    setStroke(dp(1), Color.parseColor("#93C5FD"))
                    cornerRadius = dp(12).toFloat()
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#131E30"))
                    setStroke(dp(1), Color.parseColor("#2A3D58"))
                    cornerRadius = dp(12).toFloat()
                }
            )
        }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
