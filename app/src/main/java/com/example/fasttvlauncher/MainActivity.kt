package com.example.fasttvlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var ivWallpaper: ImageView
    private lateinit var tvClock: TextView
    private lateinit var tvWeather: TextView
    private lateinit var tvHeroBadge: TextView
    private lateinit var tvHeroTitle: TextView
    private lateinit var tvHeroSub: TextView
    private lateinit var tvHeroProvider: TextView
    private lateinit var ivHeroBackdrop: ImageView
    private lateinit var tvNewsTicker: TextView
    private lateinit var appsRow: LinearLayout
    private lateinit var dotsRow: LinearLayout

    // OTT card poster ImageViews keyed by card title ("ZEE5", "Hotstar", etc.)
    private val ottPosters = mutableMapOf<String, ImageView>()

    // Center auto-show / auto-hide Now Playing bar
    private lateinit var mediaBar: LinearLayout
    private lateinit var tvMediaTitle: TextView
    private lateinit var tvMediaSub: TextView
    private lateinit var btnMediaPlay: TextView
    private var activeController: MediaController? = null
    private var mediaDismissedTrack: String = ""

    private var slides: List<FeaturedItem> = emptyList()
    private var heroIndex = 0
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            val timeStr = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now)
            val dateStr = SimpleDateFormat("EEE, dd MMM", Locale.ENGLISH).format(now)
            tvClock.text = "$timeStr  |  $dateStr"
            updateNowPlaying()
            handler.postDelayed(this, 4_000L)
        }
    }

    private val heroAutoSlide = object : Runnable {
        override fun run() {
            if (slides.size > 1) {
                heroIndex = (heroIndex + 1) % slides.size
                showHeroSlide()
            }
            handler.postDelayed(this, 6_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        loadWallpaper()
        loadFeatured()
        loadOttPosters()
        refreshWeatherAndNews()
        OverlayWidgetService.startOrUpdate(this)
    }

    override fun onResume() {
        super.onResume()
        OverlayWidgetService.setLauncherVisible(this, true)
        handler.post(clockTick)
        handler.removeCallbacks(heroAutoSlide)
        handler.postDelayed(heroAutoSlide, 6_000L)
        loadWallpaper()
        loadAppsRow()
        refreshWeatherAndNews()
        updateNowPlaying()
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(heroAutoSlide)
        mediaBar.visibility = View.INVISIBLE
        OverlayWidgetService.setLauncherVisible(this, false)
        super.onPause()
    }

    private fun stepHero(delta: Int) {
        if (slides.isEmpty()) return
        heroIndex = (heroIndex + delta + slides.size) % slides.size
        showHeroSlide()
        handler.removeCallbacks(heroAutoSlide)
        handler.postDelayed(heroAutoSlide, 6_000L)
    }

    private fun buildUi(): View {
        val outerFrame = FrameLayout(this)

        // === FULL-SCREEN HOME WALLPAPER LAYER ===
        ivWallpaper = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        outerFrame.addView(
            ivWallpaper,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(14), dp(28), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#D80B1424"),
                    Color.parseColor("#CC070D17"),
                    Color.parseColor("#D8060A12")
                )
            )
        }
        outerFrame.addView(
            root,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        // === TOP BAR ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        topBar.addView(makeMinimalIcon("📶") { AppUtils.openSystemSettings(this, Settings.ACTION_WIFI_SETTINGS) })
        topBar.addView(makeMinimalIcon("ᛒ") { AppUtils.openSystemSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS) })
        topBar.addView(makeMinimalIcon("⚙") { startActivity(Intent(this, SettingsActivity::class.java)) })
        topBar.addView(makeMinimalIcon("📺") { AppUtils.showTvInputDialog(this) })
        topBar.addView(makeMinimalIcon("↻") {
            loadWallpaper()
            loadFeatured()
            loadOttPosters()
            loadAppsRow()
            refreshWeatherAndNews()
            updateNowPlaying()
        })

        // Center Now Playing bar
        val centerWrap = FrameLayout(this)
        mediaBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeCardDrawable("#132035", "#2F4566", "#38BDF8", 14)
            setPadding(dp(12), dp(5), dp(10), dp(5))
            visibility = View.INVISIBLE
        }
        val mediaIcon = TextView(this).apply {
            text = "♪"
            setTextColor(Color.parseColor("#22C55E"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(8), 0)
        }
        val mediaTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tvMediaTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        tvMediaSub = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        mediaTexts.addView(tvMediaTitle)
        mediaTexts.addView(tvMediaSub)

        val btnMediaPrev = makeTinyCtl("⏮") {
            activeController?.transportControls?.skipToPrevious()
            handler.postDelayed({ updateNowPlaying() }, 350L)
        }
        btnMediaPlay = makeTinyCtl("⏸") {
            val ctrl = activeController ?: return@makeTinyCtl
            val playing = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) ctrl.transportControls.pause() else ctrl.transportControls.play()
            handler.postDelayed({ updateNowPlaying() }, 250L)
        }
        val btnMediaNext = makeTinyCtl("⏭") {
            activeController?.transportControls?.skipToNext()
            handler.postDelayed({ updateNowPlaying() }, 350L)
        }
        val btnMediaClose = makeTinyCtl("✕") {
            mediaDismissedTrack = tvMediaTitle.text.toString()
            activeController?.transportControls?.pause()
            mediaBar.visibility = View.INVISIBLE
        }

        mediaBar.addView(mediaIcon)
        mediaBar.addView(mediaTexts, LinearLayout.LayoutParams(dp(190), LinearLayout.LayoutParams.WRAP_CONTENT))
        mediaBar.addView(btnMediaPrev)
        mediaBar.addView(btnMediaPlay)
        mediaBar.addView(btnMediaNext)
        mediaBar.addView(btnMediaClose)

        centerWrap.addView(
            mediaBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        topBar.addView(centerWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        tvClock = TextView(this).apply {
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        tvWeather = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            isSingleLine = true
            text = "⛅ --°C  Shevgaon"
            setPadding(dp(14), 0, 0, 0)
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        topBar.addView(tvClock)
        topBar.addView(tvWeather)
        root.addView(topBar)

        // === HERO BANNER ===
        val heroFrame = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            background = makeHeroCardDrawable()
            clipToOutline = true
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            stepHero(-1)
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            stepHero(1)
                            return@setOnKeyListener true
                        }
                    }
                }
                false
            }
            setOnClickListener {
                val item = slides.getOrNull(heroIndex)
                when (item?.ottKey) {
                    "ZEE5" -> AppUtils.openOttCard(this@MainActivity, "ZEE5", listOf("com.graymatrix.did"))
                    "JioHotstar" -> AppUtils.openOttCard(this@MainActivity, "JioHotstar", listOf("in.startv.hotstar"))
                    "Netflix" -> AppUtils.openOttCard(this@MainActivity, "Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"))
                    "Prime Video" -> AppUtils.openOttCard(this@MainActivity, "Prime Video", listOf("com.amazon.amazonvideo.livingroom"))
                    else -> startActivity(Intent(this@MainActivity, IptvActivity::class.java))
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { bottomMargin = dp(12) }
        }

        ivHeroBackdrop = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.85f
        }
        heroFrame.addView(
            ivHeroBackdrop,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val scrim = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.parseColor("#E60A1322"),
                    Color.parseColor("#990E1B30"),
                    Color.parseColor("#220EA5E9")
                )
            ).apply { cornerRadius = dp(16).toFloat() }
        }
        heroFrame.addView(
            scrim,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val heroContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), dp(14), dp(48), dp(18))
        }
        tvHeroBadge = TextView(this).apply {
            text = "NEW • UPCOMING"
            setTextColor(Color.WHITE)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(11), dp(4), dp(11), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = dp(12).toFloat()
            }
        }
        tvHeroTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, dp(4))
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }
        tvHeroSub = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        heroContent.addView(tvHeroBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        heroContent.addView(tvHeroTitle)
        heroContent.addView(tvHeroSub)
        heroFrame.addView(
            heroContent,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        tvHeroProvider = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0F172A"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(14).toFloat()
            }
        }
        heroFrame.addView(
            tvHeroProvider,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
                .apply { setMargins(0, 0, dp(22), dp(16)) }
        )

        val btnPrev = TextView(this).apply {
            text = "‹"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 26f
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setOnClickListener { stepHero(-1) }
        }
        val btnNext = TextView(this).apply {
            text = "›"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 26f
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setOnClickListener { stepHero(1) }
        }
        heroFrame.addView(btnPrev, FrameLayout.LayoutParams(dp(36), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
        heroFrame.addView(btnNext, FrameLayout.LayoutParams(dp(36), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END))

        dotsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        heroFrame.addView(
            dotsRow,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        )
        root.addView(heroFrame)

        // === OTT RELEASES & QUICK RESUME (with real HD posters inside each card!) ===
        root.addView(sectionHeader("OTT Releases & Quick Resume"))
        val ottRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(10))
        }
        val ottSpecs = listOf(
            OttSpec("ZEE5", "Z5", "#1E1B4B", "#4C1D95", "#A855F7") {
                AppUtils.openOttCard(this, "ZEE5", listOf("com.graymatrix.did"))
            },
            OttSpec("Hotstar", "★", "#0F172A", "#1E3A8A", "#3B82F6") {
                AppUtils.openOttCard(this, "JioHotstar", listOf("in.startv.hotstar"))
            },
            OttSpec("Netflix", "N", "#1C0B0E", "#7F1D1D", "#EF4444") {
                AppUtils.openOttCard(this, "Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"))
            },
            OttSpec("Prime", "P", "#082032", "#075985", "#0EA5E9") {
                AppUtils.openOttCard(this, "Prime Video", listOf("com.amazon.amazonvideo.livingroom"))
            },
            OttSpec("SmartTube", "▶", "#1F1215", "#450A0A", "#DC2626") {
                AppUtils.launchSmartTubeOrYouTube(this)
            },
            OttSpec("Live News", "((•))", "#0B192C", "#164E63", "#22D3EE") {
                startActivity(Intent(this, IptvActivity::class.java))
            }
        )
        ottSpecs.forEachIndexed { i, spec ->
            ottRow.addView(makeOttPosterCard(spec, isLast = i == ottSpecs.lastIndex))
        }
        root.addView(ottRow)

        // === APPS ROW (OK Long-Press -> Move / Hide!) ===
        val appsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        appsHeader.addView(
            sectionHeader("Apps  (OK लाँग-प्रेस: Move / Hide)"),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        appsHeader.addView(makeSubtlePill("All Apps →") {
            startActivity(Intent(this, AllAppsActivity::class.java))
        })
        root.addView(appsHeader)

        appsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(10))
        }
        root.addView(appsRow)

        // === BREAKING NEWS TICKER ===
        val ticker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeCardDrawable("#0E1726", "#23324A", "#EF4444", 10)
            setPadding(dp(10), dp(7), dp(14), dp(7))
            isFocusable = true
            isClickable = true
            setOnClickListener { AppUtils.launchSmartTubeOrYouTube(this@MainActivity) }
        }
        val bBadge = TextView(this).apply {
            text = "BREAKING NEWS"
            setTextColor(Color.WHITE)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DC2626"))
                cornerRadius = dp(6).toFloat()
            }
        }
        tvNewsTicker = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
            setPadding(dp(12), 0, dp(12), 0)
            text = WeatherNewsHelper.lastNews
        }
        val okHint = TextView(this).apply {
            text = "Press OK for SmartTube Live News"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 11f
            isSingleLine = true
        }
        ticker.addView(bBadge)
        ticker.addView(tvNewsTicker, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ticker.addView(okHint)
        root.addView(ticker)

        return outerFrame
    }

    private fun loadWallpaper() {
        val wp = Prefs.getWallpaperUri(this)
        if (wp.isEmpty()) {
            ivWallpaper.setImageDrawable(null)
            return
        }
        try {
            contentResolver.openInputStream(Uri.parse(wp))?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                ivWallpaper.setImageBitmap(bmp)
            }
        } catch (_: Exception) {
            ivWallpaper.setImageDrawable(null)
        }
    }

    private fun loadOttPosters() {
        TmdbHelper.fetchOttPosters { map ->
            map.forEach { (cardKey, url) ->
                TmdbHelper.loadBitmap(url) { bmp ->
                    runOnUiThread {
                        val iv = ottPosters[cardKey]
                        if (iv != null && bmp != null) {
                            iv.setImageBitmap(bmp)
                        }
                    }
                }
            }
        }
    }

    private fun updateNowPlaying() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val comp = ComponentName(this, MediaNotificationListener::class.java)
            val sessions = msm.getActiveSessions(comp)
            val activeStates = setOf(
                PlaybackState.STATE_PLAYING,
                PlaybackState.STATE_BUFFERING,
                PlaybackState.STATE_CONNECTING,
                PlaybackState.STATE_SKIPPING_TO_NEXT,
                PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
                PlaybackState.STATE_PAUSED
            )
            val session = sessions.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: sessions.firstOrNull {
                it.playbackState?.state in activeStates
            }
            if (session != null) {
                val meta = session.metadata
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                    ?: "Now Playing"
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: session.packageName.substringAfterLast('.')
                val isPaused = session.playbackState?.state == PlaybackState.STATE_PAUSED
                if (title != mediaDismissedTrack || !isPaused) {
                    if (title != mediaDismissedTrack) mediaDismissedTrack = ""
                    activeController = session
                    tvMediaTitle.text = title
                    tvMediaSub.text = (if (isPaused) "Paused • " else "Now Playing • ") + artist
                    btnMediaPlay.text = if (isPaused) "▶" else "⏸"
                    mediaBar.visibility = View.VISIBLE
                    return
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        activeController = null
        mediaBar.visibility = View.INVISIBLE
    }

    private fun loadFeatured() {
        TmdbHelper.fetchFeatured(Prefs.getFilterLang(this)) { list ->
            runOnUiThread {
                slides = list
                heroIndex = 0
                showHeroSlide()
                handler.removeCallbacks(heroAutoSlide)
                handler.postDelayed(heroAutoSlide, 6_000L)
            }
        }
    }

    private fun showHeroSlide() {
        val item = slides.getOrNull(heroIndex) ?: return
        tvHeroBadge.text = item.badge
        tvHeroTitle.text = item.title
        tvHeroSub.text = item.meta
        tvHeroProvider.text = item.providerName
        TmdbHelper.loadBitmap(item.backdropUrl) { bmp ->
            runOnUiThread {
                if (bmp != null) ivHeroBackdrop.setImageBitmap(bmp) else ivHeroBackdrop.setImageDrawable(null)
            }
        }

        dotsRow.removeAllViews()
        slides.indices.forEach { i ->
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == heroIndex) Color.WHITE else Color.parseColor("#64748B"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(6) }
            }
            dotsRow.addView(dot)
        }
    }

    private fun orderedVisibleApps(): List<InstalledApp> {
        val hidden = Prefs.getHiddenPackages(this)
        val visible = AppUtils.getInstalledLaunchableApps(this).filter { !hidden.contains(it.packageName) }
        val customOrder = Prefs.getAppOrder(this)
        return if (customOrder.isEmpty()) {
            visible
        } else {
            visible.sortedWith(compareBy<InstalledApp>(
                { val idx = customOrder.indexOf(it.packageName); if (idx >= 0) idx else Int.MAX_VALUE },
                { it.label.lowercase() }
            ))
        }
    }

    private fun loadAppsRow() {
        appsRow.removeAllViews()
        val pm = packageManager
        val fullList = orderedVisibleApps()
        val apps = fullList.take(6)
        apps.forEachIndexed { idx, app ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeCardDrawable("#131E30", "#22324A", "#38BDF8", 12)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                isFocusable = true
                isClickable = true
                setOnClickListener { AppUtils.launchPackage(this@MainActivity, app.packageName) }
                setOnLongClickListener {
                    showHomeAppMenu(app, fullList)
                    true
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(58), 1f).apply {
                    if (idx < apps.lastIndex) marginEnd = dp(10)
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
                typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(8), 0, 0, 0)
            }
            card.addView(iv, LinearLayout.LayoutParams(dp(30), dp(30)))
            card.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            appsRow.addView(card)
        }
    }

    private fun showHomeAppMenu(app: InstalledApp, fullList: List<InstalledApp>) {
        val options = arrayOf("← Move Left", "→ Move Right", "👁 Hide App")
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                val pkgs = fullList.map { it.packageName }.toMutableList()
                val idx = pkgs.indexOf(app.packageName)
                when (which) {
                    0 -> if (idx > 0) {
                        pkgs.removeAt(idx)
                        pkgs.add(idx - 1, app.packageName)
                        Prefs.setAppOrder(this, pkgs)
                    }
                    1 -> if (idx >= 0 && idx < pkgs.lastIndex) {
                        pkgs.removeAt(idx)
                        pkgs.add(idx + 1, app.packageName)
                        Prefs.setAppOrder(this, pkgs)
                    }
                    2 -> {
                        Prefs.hidePackage(this, app.packageName)
                        Toast.makeText(this, "${app.label} लपवले (Settings मध्ये Unhide करा)", Toast.LENGTH_SHORT).show()
                    }
                }
                loadAppsRow()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private data class OttSpec(
        val title: String,
        val badgeText: String,
        val startHex: String,
        val endHex: String,
        val accentHex: String,
        val onClick: () -> Unit
    )

    private fun makeOttPosterCard(spec: OttSpec, isLast: Boolean): View {
        val frame = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            background = makeOttDrawable(spec.startHex, spec.endHex)
            clipToOutline = true
            setOnClickListener { spec.onClick() }
            layoutParams = LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                if (!isLast) marginEnd = dp(10)
            }
        }
        val ivPoster = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.85f
        }
        ottPosters[spec.title] = ivPoster
        frame.addView(
            ivPoster,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val bottomScrim = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, Color.argb(215, 7, 13, 23))
            ).apply { cornerRadius = dp(12).toFloat() }
        }
        frame.addView(
            bottomScrim,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val tvTitle = TextView(this).apply {
            text = spec.title
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        frame.addView(
            tvTitle,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
                .apply { setMargins(dp(12), 0, 0, dp(10)) }
        )
        val badge = TextView(this).apply {
            text = spec.badgeText
            setTextColor(Color.WHITE)
            textSize = if (spec.badgeText.length > 2) 9f else 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(spec.accentHex))
                cornerRadius = dp(8).toFloat()
            }
        }
        frame.addView(
            badge,
            FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM or Gravity.END)
                .apply { setMargins(0, 0, dp(10), dp(8)) }
        )
        return frame
    }

    private fun refreshWeatherAndNews() {
        WeatherNewsHelper.fetchWeather { w -> runOnUiThread { tvWeather.text = w } }
        WeatherNewsHelper.fetchNews { n -> runOnUiThread { tvNewsTicker.text = n } }
    }

    private fun makeMinimalIcon(glyph: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = glyph
        setTextColor(Color.parseColor("#CBD5E1"))
        textSize = 15f
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        setPadding(dp(8), dp(6), dp(8), dp(6))
        val states = StateListDrawable()
        states.addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor("#3338BDF8"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(18).toFloat()
            }
        )
        states.addState(intArrayOf(), GradientDrawable().apply { setColor(Color.TRANSPARENT) })
        background = states
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) }
    }

    private fun makeTinyCtl(glyph: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = glyph
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        val states = StateListDrawable()
        states.addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor("#0EA5E9"))
                cornerRadius = dp(14).toFloat()
            }
        )
        states.addState(intArrayOf(), GradientDrawable().apply { setColor(Color.TRANSPARENT) })
        background = states
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(2) }
    }

    private fun makeSubtlePill(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#CBD5E1"))
        textSize = 11f
        isFocusable = true
        isClickable = true
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = makeCardDrawable("#131E30", "#2A3D58", "#38BDF8", 12)
        setOnClickListener { onClick() }
    }

    private fun makeHeroCardDrawable(): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#172554"))
            ).apply {
                setStroke(dp(2), Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#0D1524"), Color.parseColor("#132035"))
            ).apply {
                setStroke(dp(1), Color.parseColor("#293B54"))
                cornerRadius = dp(16).toFloat()
            }
        )
    }

    private fun makeOttDrawable(startHex: String, endHex: String): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
            ).apply {
                setStroke(dp(3), Color.parseColor("#38BDF8"))
                cornerRadius = dp(12).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
            ).apply {
                setStroke(dp(1), Color.parseColor("#2A3D58"))
                cornerRadius = dp(12).toFloat()
            }
        )
    }

    private fun makeCardDrawable(bgHex: String, strokeHex: String, focusHex: String, radiusDp: Int): StateListDrawable =
        StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#1A2D4A"))
                    setStroke(dp(2), Color.parseColor(focusHex))
                    cornerRadius = dp(radiusDp).toFloat()
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    setStroke(dp(1), Color.parseColor(strokeHex))
                    cornerRadius = dp(radiusDp).toFloat()
                }
            )
        }

    private fun sectionHeader(title: String): TextView = TextView(this).apply {
        text = title
        setTextColor(Color.parseColor("#E2E8F0"))
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
