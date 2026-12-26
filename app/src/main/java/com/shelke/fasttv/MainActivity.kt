package com.shelke.fasttv

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val uiHandler = Handler(Looper.getMainLooper())

    private lateinit var clockTv: TextView
    private lateinit var weatherTv: TextView
    private lateinit var heroBadgeTv: TextView
    private lateinit var heroTitleTv: TextView
    private lateinit var heroSubTv: TextView
    private lateinit var tickerTv: TextView
    private lateinit var appsRow: LinearLayout
    private lateinit var pillRow: LinearLayout

    private var currentConfig = LauncherConfig()
    private var newsList: List<NewsItem> = emptyList()
    private var newsIndex = 0
    private var currentFilter = "ALL"

    private val clockTick = object : Runnable {
        override fun run() {
            val fmt = SimpleDateFormat("hh:mm a • EEE, d MMM", Locale.ENGLISH)
            clockTv.text = fmt.format(Date())
            uiHandler.postDelayed(this, 15_000L)
        }
    }

    private val tickerTick = object : Runnable {
        override fun run() {
            if (newsList.isNotEmpty()) {
                newsIndex = (newsIndex + 1) % newsList.size
                tickerTv.text = "● BREAKING  |  ${newsList[newsIndex].title}"
            }
            uiHandler.postDelayed(this, 6_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentFilter = Prefs.getFilterLang(this)
        setContentView(buildUi())
        loadApps()
        loadAllData(force = false)
    }

    override fun onResume() {
        super.onResume()
        // Auto-hide corner overlay while launcher itself is visible
        OverlayService.send(this, OverlayService.ACTION_HIDE)
        uiHandler.removeCallbacks(clockTick)
        uiHandler.post(clockTick)
        uiHandler.removeCallbacks(tickerTick)
        uiHandler.postDelayed(tickerTick, 6_000L)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(clockTick)
        uiHandler.removeCallbacks(tickerTick)
        if (Prefs.isOverlayEnabled(this)) {
            OverlayService.send(this, OverlayService.ACTION_SHOW)
        }
        super.onPause()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0F1A"))
            setPadding(dp(28), dp(20), dp(28), dp(18))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // ---- TOP BAR ----
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        pillRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        rebuildFilterPills()
        topBar.addView(pillRow)

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        topBar.addView(spacer)

        val tvInputBtn = makePill("TV / Input") { showTvInputDialog() }
        val refreshBtn = makePill("Refresh") {
            Toast.makeText(this, "Refreshing...", Toast.LENGTH_SHORT).show()
            loadAllData(force = true)
            loadApps()
        }
        val settingsBtn = makePill("Settings") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        topBar.addView(tvInputBtn)
        topBar.addView(refreshBtn)
        topBar.addView(settingsBtn)

        val statusBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(dp(14), 0, 0, 0)
        }
        clockTv = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#F8FAFC"))
            typeface = Typeface.DEFAULT_BOLD
            text = "--:--"
        }
        weatherTv = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#38BDF8"))
            text = Prefs.getLastWeather(this@MainActivity)
        }
        statusBox.addView(clockTv)
        statusBox.addView(weatherTv)
        topBar.addView(statusBox)

        root.addView(topBar)

        // ---- HERO BANNER (Lightweight Static, Zero Autoplay Video) ----
        val heroBg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#0F2447"), Color.parseColor("#1E3A8A"), Color.parseColor("#0B1120"))
        ).apply {
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#334155"))
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = heroBg
            setPadding(dp(26), dp(22), dp(26), dp(22))
            isFocusable = true
            isClickable = true
            setOnClickListener { openLiveTv(currentFilter) }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        heroBadgeTv = TextView(this).apply {
            text = currentConfig.heroBadge
            textSize = 11f
            setTextColor(Color.parseColor("#38BDF8"))
            typeface = Typeface.DEFAULT_BOLD
        }
        heroTitleTv = TextView(this).apply {
            text = currentConfig.heroTitle
            textSize = 28f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(4), 0, dp(2))
        }
        heroSubTv = TextView(this).apply {
            text = currentConfig.heroSubtitle + "  •  Press OK to watch Live TV"
            textSize = 14f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        hero.addView(heroBadgeTv)
        hero.addView(heroTitleTv)
        hero.addView(heroSubTv)
        hero.setOnFocusChangeListener { v, hasFocus ->
            v.animate().scaleX(if (hasFocus) 1.015f else 1f).scaleY(if (hasFocus) 1.015f else 1f).setDuration(120).start()
        }
        root.addView(hero)

        // ---- APPS SECTION ----
        val appsLabel = TextView(this).apply {
            text = "APPS"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(18), 0, dp(8))
        }
        root.addView(appsLabel)

        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        appsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        scroll.addView(appsRow)
        root.addView(scroll)

        // ---- BREAKING NEWS TICKER ----
        val tickerBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            isFocusable = true
            isClickable = true
            setOnClickListener { openSmartTubeOrYouTube() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        tickerTv = TextView(this).apply {
            text = "● BREAKING  |  Loading Shevgaon & Maharashtra news..."
            textSize = 14f
            setTextColor(Color.parseColor("#FDE047"))
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tickerHint = TextView(this).apply {
            text = "OK: SmartTube / YT"
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(12), 0, 0, 0)
        }
        tickerBox.addView(tickerTv)
        tickerBox.addView(tickerHint)
        root.addView(tickerBox)

        return root
    }

    private fun makePill(label: String, selected: Boolean = false, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_pill)
            isFocusable = true
            isClickable = true
            isSelected = selected
            setPadding(dp(14), dp(7), dp(14), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener { onClick() }
        }
    }

    private fun rebuildFilterPills() {
        pillRow.removeAllViews()
        val filters = listOf("ALL" to "All", "MARATHI" to "Marathi", "HINDI" to "Hindi", "EN" to "EN")
        for ((key, label) in filters) {
            pillRow.addView(makePill(label, currentFilter == key) {
                currentFilter = key
                Prefs.setFilterLang(this, key)
                rebuildFilterPills()
                openLiveTv(key)
            })
        }
    }

    private fun loadAllData(force: Boolean) {
        scope.launch {
            val cfg = Repo.loadConfig(this@MainActivity, force)
            currentConfig = cfg
            heroBadgeTv.text = cfg.heroBadge
            heroTitleTv.text = cfg.heroTitle
            heroSubTv.text = "${cfg.heroSubtitle}  •  Press OK to watch Live TV"

            val weather = Repo.fetchWeather(this@MainActivity, cfg)
            weatherTv.text = weather

            val news = Repo.loadNews(cfg)
            newsList = news
            newsIndex = 0
            if (news.isNotEmpty()) {
                tickerTv.text = "● BREAKING  |  ${news[0].title}"
            }

            // Pre-cache M3U in background
            Repo.loadChannels(this@MainActivity, cfg, forceNetwork = force)
        }
    }

    private fun loadApps() {
        appsRow.removeAllViews()

        // Built-in Live TV card first
        appsRow.addView(makeAppCard("Live TV\n(M3U)", null) { openLiveTv(currentFilter) })

        val pm = packageManager
        val seen = mutableSetOf<String>(packageName)
        val apps = mutableListOf<ResolveInfo>()

        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        for (ri in pm.queryIntentActivities(leanbackIntent, 0)) {
            if (seen.add(ri.activityInfo.packageName)) apps.add(ri)
        }

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in pm.queryIntentActivities(mainIntent, 0)) {
            if (seen.add(ri.activityInfo.packageName)) apps.add(ri)
        }

        apps.sortBy { it.loadLabel(pm).toString().lowercase() }

        for (ri in apps) {
            val pkg = ri.activityInfo.packageName
            val label = ri.loadLabel(pm).toString()
            val icon = try { ri.loadIcon(pm) } catch (_: Exception) { null }
            appsRow.addView(makeAppCard(label, icon) { launchPackage(pkg) })
        }
    }

    private fun makeAppCard(label: String, icon: android.graphics.drawable.Drawable?, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card)
            setPadding(dp(12), dp(14), dp(12), dp(12))
            isFocusable = true
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(dp(136), dp(124)).apply {
                marginEnd = dp(14)
            }
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
            scaleType = ImageView.ScaleType.FIT_CENTER
            if (icon != null) setImageDrawable(icon) else setImageResource(R.drawable.ic_launcher)
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        }
        card.addView(iv)
        card.addView(tv)
        card.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) 1.08f else 1f)
                .scaleY(if (hasFocus) 1.08f else 1f)
                .setDuration(120)
                .start()
        }
        return card
    }

    private fun showTvInputDialog() {
        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add("Live TV — All Free Channels (M3U)" to { openLiveTv("ALL") })
        items.add("Live TV — Marathi Channels" to { openLiveTv("MARATHI") })
        items.add("Live TV — Hindi Channels" to { openLiveTv("HINDI") })

        val pm = packageManager
        val shortcuts = Prefs.getIptvShortcuts(this).toList().sorted()
        for (pkg in shortcuts) {
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }
            items.add("IPTV App: $label" to { launchPackage(pkg) })
        }

        items.add("Add / Remove IPTV Shortcuts & M3U..." to {
            startActivity(Intent(this, SettingsActivity::class.java))
        })

        val labels = items.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("TV / Input")
            .setItems(labels) { _, which -> items[which].second.invoke() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openLiveTv(filter: String) {
        startActivity(Intent(this, PlayerActivity::class.java).apply {
            putExtra("filter", filter)
        })
    }

    private fun launchPackage(pkg: String) {
        val pm: PackageManager = packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(this, "Cannot launch $pkg", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSmartTubeOrYouTube() {
        val candidates = listOf(
            "org.smarttube.stable",
            "com.teamsmart.videomanager.tv",
            "com.google.android.youtube.tv",
            "com.google.android.youtube"
        )
        for (pkg in candidates) {
            val intent = packageManager.getLeanbackLaunchIntentForPackage(pkg)
                ?: packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                startActivity(intent)
                return
            }
        }
        Toast.makeText(this, "SmartTube / YouTube not installed", Toast.LENGTH_SHORT).show()
    }
}
