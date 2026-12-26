package com.example.fasttvlauncher

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvClock: TextView
    private lateinit var tvWeather: TextView
    private lateinit var tvHeroTitle: TextView
    private lateinit var tvHeroSub: TextView
    private lateinit var tvNewsTicker: TextView
    private lateinit var appsRow: LinearLayout
    private lateinit var langButtons: MutableMap<String, TextView>
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            tvClock.text = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now) +
                "  |  " + SimpleDateFormat("EEE, dd MMM", Locale.ENGLISH).format(now)
            handler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        langButtons = mutableMapOf()
        setContentView(buildUi())
        loadData()
        OverlayWidgetService.startOrUpdate(this)
    }

    override fun onResume() {
        super.onResume()
        // Hide floating overlay on launcher Home so we NEVER get double clocks!
        OverlayWidgetService.setLauncherVisible(this, true)
        handler.post(clockTick)
        updateLangUi()
        loadAppsRow()
        refreshWeatherAndNews()
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        // Show floating corner clock overlay when leaving launcher for external apps / Live TV
        OverlayWidgetService.setLauncherVisible(this, false)
        super.onPause()
    }

    private fun buildUi(): View {
        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0A1320"))
            isFillViewport = true
        }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(20), dp(28), dp(18))
        }

        // === TOP BAR ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }

        val leftIcons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        leftIcons.addView(makeTopPill("📶 Wi-Fi") { AppUtils.openSystemSettings(this, Settings.ACTION_WIFI_SETTINGS) })
        leftIcons.addView(makeTopPill("ᛒ BT") { AppUtils.openSystemSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS) })
        leftIcons.addView(makeTopPill("📺 TV / Input") { AppUtils.showTvInputDialog(this) })
        leftIcons.addView(makeTopPill("↻ Refresh") { loadData() })
        leftIcons.addView(makeTopPill("⚙ Settings") { startActivity(Intent(this, SettingsActivity::class.java)) })
        topBar.addView(leftIcons)

        // Language filter pills
        val langRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        listOf("All", "Marathi", "Hindi", "EN").forEach { lang ->
            val btn = makeTopPill(lang) {
                Prefs.setFilterLang(this, lang)
                updateLangUi()
                updateHeroText()
            }
            langButtons[lang] = btn
            langRow.addView(btn)
        }
        topBar.addView(langRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Clock & Weather (single clean Home clock)
        val rightClockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        tvClock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        tvWeather = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            text = "⛅ --°C Shevgaon"
        }
        rightClockBox.addView(tvClock)
        rightClockBox.addView(tvWeather)
        topBar.addView(rightClockBox)
        page.addView(topBar)

        // === HERO BANNER (Lightweight, ZERO autoplay video) ===
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_hero_gradient)
            setPadding(dp(26), dp(20), dp(26), dp(20))
            isFocusable = true
            isClickable = true
            setOnClickListener { startActivity(Intent(this@MainActivity, IptvActivity::class.java)) }
        }
        val badge = TextView(this).apply {
            text = "NEW • LIVE TV"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = dp(12).toFloat()
            }
        }
        tvHeroTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(10), 0, dp(4))
        }
        tvHeroSub = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
        }
        hero.addView(badge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        hero.addView(tvHeroTitle)
        hero.addView(tvHeroSub)
        val heroLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        heroLp.bottomMargin = dp(16)
        page.addView(hero, heroLp)

        // === OTT RELEASES & QUICK RESUME ===
        page.addView(sectionHeader("OTT & Quick Launch"))
        val ottScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val ottRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(14))
        }
        val ottItems = listOf(
            Triple("Live TV (M3U)", "Marathi / Hindi ★", "#0284C7") to {
                startActivity(Intent(this, IptvActivity::class.java))
            },
            Triple("ZEE5", "Custom Mapping", "#7C3AED") to {
                AppUtils.openOttCard(this, "ZEE5", listOf("com.graymatrix.did"))
            },
            Triple("JioHotstar", "Custom Mapping", "#1D4ED8") to {
                AppUtils.openOttCard(this, "JioHotstar", listOf("in.startv.hotstar"))
            },
            Triple("Netflix", "Map any App", "#DC2626") to {
                AppUtils.openOttCard(this, "Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"))
            },
            Triple("Prime Video", "Map any App", "#0369A1") to {
                AppUtils.openOttCard(this, "Prime Video", listOf("com.amazon.amazonvideo.livingroom"))
            },
            Triple("SmartTube", "Live News & Video", "#B91C1C") to {
                AppUtils.launchSmartTubeOrYouTube(this)
            }
        )
        ottItems.forEach { (info, action) ->
            ottRow.addView(makeOttCard(info.first, info.second, info.third, action))
        }
        ottScroll.addView(ottRow)
        page.addView(ottScroll)

        // === APPS ROW + ALL APPS ===
        val appsHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        appsHeaderRow.addView(
            sectionHeader("Apps"),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        appsHeaderRow.addView(makeTopPill("⊞ All Apps →") {
            startActivity(Intent(this, AllAppsActivity::class.java))
        })
        page.addView(appsHeaderRow)

        val appsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        appsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(16))
        }
        appsScroll.addView(appsRow)
        page.addView(appsScroll)

        // === BREAKING NEWS TICKER ===
        val ticker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_ticker)
            setPadding(dp(12), dp(9), dp(14), dp(9))
            isFocusable = true
            isClickable = true
            setOnClickListener { AppUtils.launchSmartTubeOrYouTube(this@MainActivity) }
        }
        val bBadge = TextView(this).apply {
            text = "BREAKING NEWS"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DC2626"))
                cornerRadius = dp(6).toFloat()
            }
        }
        tvNewsTicker = TextView(this).apply {
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 13f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
            setPadding(dp(12), 0, dp(10), 0)
            text = WeatherNewsHelper.lastNews
        }
        val okHint = TextView(this).apply {
            text = "OK: SmartTube Live News"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
        }
        ticker.addView(bBadge)
        ticker.addView(tvNewsTicker, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ticker.addView(okHint)
        page.addView(ticker)

        root.addView(page)
        updateHeroText()
        return root
    }

    private fun loadData() {
        updateHeroText()
        loadAppsRow()
        refreshWeatherAndNews()
    }

    private fun refreshWeatherAndNews() {
        WeatherNewsHelper.fetchWeather { w ->
            runOnUiThread { tvWeather.text = w }
        }
        WeatherNewsHelper.fetchNews { n ->
            runOnUiThread { tvNewsTicker.text = n }
        }
    }

    private fun updateLangUi() {
        val active = Prefs.getFilterLang(this)
        langButtons.forEach { (lang, tv) ->
            tv.isSelected = (lang == active)
        }
    }

    private fun updateHeroText() {
        val lang = Prefs.getFilterLang(this)
        tvHeroTitle.text = when (lang) {
            "Marathi" -> "मराठी लाइव्ह टीव्ही व आवडती चॅनेल्स"
            "Hindi" -> "हिंदी लाइव टीवी व पसंदीदा चैनल"
            "EN" -> "Fast TV Launcher • Live TV"
            else -> "Fast TV Launcher • All Channels"
        }
        tvHeroSub.text = when (lang) {
            "Marathi" -> "SD फुल स्क्रीन (Fill) • ★ फेवरेट चॅनेल्स • जाहिरातमुक्त वेग • OK दाबा"
            "Hindi" -> "SD फुल स्क्रीन (Fill) • ★ फेवरेट चैनल • तेज स्पीड • OK दबाएं"
            else -> "Full-screen SD Live TV • ★ Favorites • Zero Autoplay Ads • Press OK"
        }
    }

    private fun loadAppsRow() {
        appsRow.removeAllViews()
        val pm = packageManager
        val apps = AppUtils.getInstalledLaunchableApps(this).take(12)
        apps.forEach { app ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_app_card)
                setPadding(dp(12), dp(10), dp(14), dp(10))
                isFocusable = true
                isClickable = true
                setOnClickListener { AppUtils.launchPackage(this@MainActivity, app.packageName) }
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
                textSize = 13f
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(10), 0, 0, 0)
            }
            card.addView(iv, LinearLayout.LayoutParams(dp(34), dp(34)))
            card.addView(tv, LinearLayout.LayoutParams(dp(100), LinearLayout.LayoutParams.WRAP_CONTENT))
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = dp(10)
            appsRow.addView(card, lp)
        }
    }

    private fun makeOttCard(title: String, sub: String, accentHex: String, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setBackgroundResource(R.drawable.bg_app_card)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor(accentHex))
                cornerRadius = dp(6).toFloat()
            }
        }
        val tvTitle = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(10), 0, dp(2))
        }
        val tvSub = TextView(this).apply {
            text = sub
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
        }
        card.addView(dot, LinearLayout.LayoutParams(dp(34), dp(6)))
        card.addView(tvTitle)
        card.addView(tvSub)
        val lp = LinearLayout.LayoutParams(dp(156), dp(86))
        lp.marginEnd = dp(10)
        card.layoutParams = lp
        return card
    }

    private fun makeTopPill(text: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12f
            isSingleLine = true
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
    }

    private fun sectionHeader(title: String): TextView = TextView(this).apply {
        text = title
        setTextColor(Color.parseColor("#E2E8F0"))
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
