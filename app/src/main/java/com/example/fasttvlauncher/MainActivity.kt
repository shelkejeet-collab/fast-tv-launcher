package com.example.fasttvlauncher

import android.app.Dialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.speech.tts.TextToSpeech

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private data class WishSlide(
        val badge: String,
        val title: String,
        val subtitle: String,
        val details: String,
        val imageUrl: String,
        val audioUrl: String
    )

    private lateinit var ivWallpaper: ImageView
    private lateinit var ivNetIcon: ImageView
    private lateinit var ivVpnIcon: ImageView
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

    private val ottBackdrops = mutableMapOf<String, ImageView>()

    // Center auto-show / auto-hide Now Playing bar + Sticky Remote Mode
    private lateinit var mediaBar: LinearLayout
    private lateinit var tvMediaTitle: TextView
    private lateinit var tvMediaSub: TextView
    private lateinit var btnMediaPlay: TextView
    private lateinit var btnMediaQueue: TextView
    private var activeController: MediaController? = null
    private var mediaDismissedTrack: String = ""
    private var mediaLocked: Boolean = false

    // Audio player for Wishes / Panchang popup
    private var wishMediaPlayer: MediaPlayer? = null

    private var wishSlide: WishSlide? = null
    private var tmdbSlides: List<FeaturedItem> = emptyList()
    private var heroIndex = 0
    private var currentNetMode = -1 // 0=offline, 1=wifi, 2=ethernet
    private val handler = Handler(Looper.getMainLooper())

    private fun totalSlideCount(): Int = (if (wishSlide != null) 1 else 0) + tmdbSlides.size

    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            val timeStr = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now)
            val dateStr = SimpleDateFormat("EEE, dd MMM", Locale.ENGLISH).format(now)
            val parts = mutableListOf<String>()
            if (Prefs.getShowClock(this@MainActivity)) parts.add(timeStr)
            if (Prefs.getShowDate(this@MainActivity)) parts.add(dateStr)
            tvClock.text = parts.joinToString("  |  ")
            tvClock.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
            tvWeather.visibility = if (Prefs.getShowWeather(this@MainActivity)) View.VISIBLE else View.GONE
            updateNetworkAndVpnIcons()
            updateNowPlaying()
            handler.postDelayed(this, 4_000L)
        }
    }

    private val heroAutoSlide = object : Runnable {
        override fun run() {
            val count = totalSlideCount()
            if (count > 1) {
                heroIndex = (heroIndex + 1) % count
                showHeroSlide()
            }
            handler.postDelayed(this, 6_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        tts = TextToSpeech(this, this)
        loadWallpaper()
        loadWishes()
        loadFeatured()
        loadOttPosters()
        refreshWeatherAndNews()
        OverlayWidgetService.startOrUpdate(this)
    }

    override fun onResume() {
        super.onResume()
        OverlayWidgetService.setLauncherVisible(this, true)
        loadWallpaper()
        loadWishes()
        handler.removeCallbacks(clockTick)
        handler.post(clockTick)
        handler.removeCallbacks(heroAutoSlide)
        handler.postDelayed(heroAutoSlide, 6_000L)
        loadAppsRow()
        refreshWeatherAndNews()
        updateNetworkAndVpnIcons()
        updateNowPlaying()
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(heroAutoSlide)
        mediaLocked = false
        stopWishAudio()
        mediaBar.visibility = View.INVISIBLE
        OverlayWidgetService.setLauncherVisible(this, false)
        super.onPause()
    }

    override fun onDestroy() {
        stopWishAudio()
        tts?.stop()
tts?.shutdown()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (mediaLocked && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    activeController?.transportControls?.skipToPrevious()
                    handler.postDelayed({ updateNowPlaying() }, 250L)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    activeController?.transportControls?.skipToNext()
                    handler.postDelayed({ updateNowPlaying() }, 250L)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    toggleActiveMediaPlayback()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    setMediaLocked(false)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!activeController?.queue.isNullOrEmpty()) {
                        showMediaQueueDialog()
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun buildUi(): View {
        val outer = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#1E3A5F"),
                    Color.parseColor("#162A47"),
                    Color.parseColor("#0F1E36")
                )
            )
        }

        // Full-screen custom wallpaper layer
        ivWallpaper = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        outer.addView(
            ivWallpaper,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val wallpaperScrim = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#99060A12"),
                    Color.parseColor("#88070D17"),
                    Color.parseColor("#CC060A12")
                )
            )
        }
        outer.addView(
            wallpaperScrim,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(14), dp(28), dp(12))
        }

        // === TOP BAR: White Vector Icons | Auto-show Now Playing Bar | Single-line Clock & Weather ===
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        // Network icon (auto-switches between Wi-Fi and RJ45 Ethernet!)
        val netBtn = makeVectorIconButton(drawWifiIcon(offline = false)) {
            AppUtils.openSystemSettings(this, Settings.ACTION_WIFI_SETTINGS)
        }
        ivNetIcon = netBtn.getChildAt(0) as ImageView
        topBar.addView(netBtn)

        // VPN shield icon (ONLY visible when VPN is ON!)
        val vpnBtn = makeVectorIconButton(drawVpnShieldIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_VPN_SETTINGS)
        }
        ivVpnIcon = vpnBtn.getChildAt(0) as ImageView
        vpnBtn.visibility = View.GONE
        vpnBtn.tag = "vpn_btn"
        topBar.addView(vpnBtn)

        // Bluetooth icon
        topBar.addView(makeVectorIconButton(drawBluetoothIcon()) {
            AppUtils.openSystemSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS)
        })

        // Live TV icon
        topBar.addView(makeVectorIconButton(drawTvIcon()) {
            AppUtils.showTvInputDialog(this)
        })

        // Settings gear icon -> Quick Settings popup (Launcher Settings / Android Settings)
        topBar.addView(makeVectorIconButton(drawGearIcon()) {
            showQuickSettingsPopup()
        })

        // Refresh icon
        topBar.addView(makeVectorIconButton(drawRefreshIcon()) {
            loadWishes()
            loadFeatured()
            loadOttPosters()
            loadAppsRow()
            refreshWeatherAndNews()
            updateNetworkAndVpnIcons()
            updateNowPlaying()
        })

        // Center auto-show / auto-hide Now Playing bar (supports Sticky Remote Control!)
        val centerWrap = FrameLayout(this)
        mediaBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeCardDrawable("#132035", "#2F4566", "#38BDF8", 14)
            setPadding(dp(12), dp(5), dp(10), dp(5))
            isFocusable = true
            isClickable = true
            visibility = View.INVISIBLE
            setOnClickListener {
                if (activeController != null) {
                    setMediaLocked(!mediaLocked)
                }
            }
        }
        val mediaIcon = TextView(this).apply {
            text = "♪"
            setTextColor(Color.parseColor("#22C55E"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(8), 0)
        }
        val mediaTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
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

        val btnMediaPrev = makeTinyCtl("⏮") { activeController?.transportControls?.skipToPrevious() }
        btnMediaPlay = makeTinyCtl("⏸") { toggleActiveMediaPlayback() }
        val btnMediaNext = makeTinyCtl("⏭") { activeController?.transportControls?.skipToNext() }
       btnMediaQueue = makeTinyCtl("▾") { showMediaQueueDialog() }.apply {
            visibility = View.GONE
        }
       val btnMediaClose = makeTinyCtl("✕") {
            setMediaLocked(false)
            val ctrl = activeController
            val t = tvMediaTitle.text?.toString().orEmpty()
            if (ctrl != null) {
                mediaDismissedTrack = "${ctrl.packageName}|$t"
                try { ctrl.transportControls.pause() } catch (_: Exception) {}
                try { ctrl.transportControls.stop() } catch (_: Exception) {}
            } else {
                mediaDismissedTrack = t
            }
            mediaBar.visibility = View.INVISIBLE
        }

        mediaBar.addView(mediaIcon)
        mediaBar.addView(mediaTexts, LinearLayout.LayoutParams(dp(185), LinearLayout.LayoutParams.WRAP_CONTENT))
        mediaBar.addView(btnMediaPrev)
        mediaBar.addView(btnMediaPlay)
        mediaBar.addView(btnMediaNext)
        mediaBar.addView(btnMediaQueue)
        mediaBar.addView(btnMediaClose)

        centerWrap.addView(
            mediaBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        topBar.addView(centerWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Right single-line Clock | Date   Weather City
        tvClock = TextView(this).apply {
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        tvWeather = TextView(this).apply {
         setTextColor(Color.parseColor("#E2E8F0"))
         textSize = 14f
         typeface = Typeface.DEFAULT_BOLD
         text = "🌤 --°C"
         setPadding(dp(10), dp(4), dp(8), dp(4))
         setShadowLayer(4f, 0f, 1f, Color.BLACK)
         isFocusable = true
         isClickable = true
         setOnClickListener { showWeatherPopup() }
         setOnFocusChangeListener { v, has ->
             v.background = if (has) {
                 GradientDrawable().apply {
                     setColor(Color.parseColor("#3338BDF8"))
                     setStroke(dp(1), Color.parseColor("#38BDF8"))
                     cornerRadius = dp(10).toFloat()
                 }
             } else null
         }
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
            setOnClickListener {
                val wish = wishSlide
                if (wish != null && heroIndex == 0) {
                    showWishDetailsDialog(wish)
                    return@setOnClickListener
                }
                val tmdbIdx = if (wish != null) heroIndex - 1 else heroIndex
                val item = tmdbSlides.getOrNull(tmdbIdx)
                when (item?.ottKey) {
                    "ZEE5" -> AppUtils.openOttCard(this@MainActivity, "ZEE5", listOf("com.graymatrix.did"))
                    "JioHotstar" -> AppUtils.openOttCard(this@MainActivity, "JioHotstar", listOf("in.startv.hotstar"))
                    "Netflix" -> AppUtils.openOttCard(this@MainActivity, "Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"))
                    "Prime Video" -> AppUtils.openOttCard(this@MainActivity, "Prime Video", listOf("com.amazon.amazonvideo.livingroom"))
                    else -> startActivity(Intent(this@MainActivity, IptvActivity::class.java))
                }
            }
            setOnKeyListener { _, keyCode, event ->
                val count = totalSlideCount()
                if (event.action == KeyEvent.ACTION_DOWN && count > 1) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            heroIndex = (heroIndex + 1) % count
                            showHeroSlide()
                            restartHeroTimer()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            heroIndex = (heroIndex - 1 + count) % count
                            showHeroSlide()
                            restartHeroTimer()
                            true
                        }
                        else -> false
                    }
                } else false
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { bottomMargin = dp(12) }
        }

        ivHeroBackdrop = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.72f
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
                    Color.parseColor("#AA0E1B30"),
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
            text = "TOP 5 • WEB SERIES"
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
                .apply { setMargins(0, 0, dp(36), dp(16)) }
        )

        val btnPrev = TextView(this).apply {
            text = "‹"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 28f
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setOnClickListener {
                val count = totalSlideCount()
                if (count > 0) {
                    heroIndex = (heroIndex - 1 + count) % count
                    showHeroSlide()
                    restartHeroTimer()
                }
            }
        }
        val btnNext = TextView(this).apply {
            text = "›"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 28f
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setOnClickListener {
                val count = totalSlideCount()
                if (count > 0) {
                    heroIndex = (heroIndex + 1) % count
                    showHeroSlide()
                    restartHeroTimer()
                }
            }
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

        // === OTT RELEASES & QUICK RESUME ===
        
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
                startActivity(Intent(this, IptvActivity::class.java).putExtra("initial_tab", "News"))
            }
        )
        ottSpecs.forEachIndexed { i, spec ->
            ottRow.addView(makeOttPosterCard(spec, isLast = i == ottSpecs.lastIndex))
        }
        root.addView(ottRow)

       

        appsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(10))
        }
        root.addView(appsRow)

        // === BREAKING NEWS TICKER (Click -> Short News Reader Popup!) ===
        val ticker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeCardDrawable("#0E1726", "#23324A", "#EF4444", 10)
            setPadding(dp(10), dp(7), dp(14), dp(7))
            isFocusable = true
            isClickable = true
            setOnClickListener { showShortNewsDialog() }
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
            text = "OK: संक्षिप्त बातमी वाचा"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
            isSingleLine = true
        }
        ticker.addView(bBadge)
        ticker.addView(tvNewsTicker, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ticker.addView(okHint)
        root.addView(ticker)

        outer.addView(
            root,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        return outer
    }

    // === v2.8: STICKY NOW PLAYING REMOTE CONTROL & QUEUE ===
    private fun setMediaLocked(locked: Boolean) {
        mediaLocked = locked
        if (locked) {
            mediaBar.background = GradientDrawable().apply {
                setColor(Color.parseColor("#132D24"))
                setStroke(dp(2), Color.parseColor("#22C55E"))
                cornerRadius = dp(14).toFloat()
            }
            tvMediaSub.text = "◀ ▶ गाणे  •  OK Play/Pause  •  BACK बंद"
            tvMediaSub.setTextColor(Color.parseColor("#86EFAC"))
            Toast.makeText(this, "रिमोट कंट्रोल लॉक (BACK: अनलॉक)", Toast.LENGTH_SHORT).show()
        } else {
            mediaBar.background = makeCardDrawable("#132035", "#2F4566", "#38BDF8", 14)
            tvMediaSub.setTextColor(Color.parseColor("#94A3B8"))
            updateNowPlaying()
        }
    }

    private fun toggleActiveMediaPlayback() {
        val ctrl = activeController ?: return
        val playing = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
        if (playing) ctrl.transportControls.pause() else ctrl.transportControls.play()
        handler.postDelayed({ updateNowPlaying() }, 250L)
    }
private fun showMediaQueueDialog() {
        val ctrl = activeController ?: return
        val queue = ctrl.queue
        if (queue.isNullOrEmpty()) {
            Toast.makeText(this, AppLang.t(this@MainActivity, "no_queue"), Toast.LENGTH_SHORT).show()
            return
        }

        val loc = IntArray(2)
        mediaBar.getLocationOnScreen(loc)
        val barWidth = mediaBar.width.takeIf { it > dp(220) } ?: dp(460)

        var activeQueueId = ctrl.playbackState?.activeQueueItemId ?: -1L
        var pinnedOnly = Prefs.isPinnedOnlyMode(this)
        var autoHideRef: Runnable? = null

        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0f)
            val lp = attributes
            lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
            lp.x = loc[0]
            lp.y = loc[1] + mediaBar.height - dp(2)
            lp.width = barWidth
            attributes = lp
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F50F241D"))
                setStroke(dp(2), Color.parseColor("#22C55E"))
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat())
            }
        }

        val resetAutoHide: () -> Unit = {
            autoHideRef?.let { handler.removeCallbacks(it) }
            val r = Runnable {
                try {
                    if (dialog.isShowing) {
                        box.animate().alpha(0f).setDuration(350L).withEndAction {
                            try { dialog.dismiss() } catch (_: Exception) {}
                        }.start()
                    }
                } catch (_: Exception) {}
            }
            autoHideRef = r
            handler.postDelayed(r, 11_000L)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        val titleTv = TextView(this).apply {
            text = "${AppLang.t(this@MainActivity, "queue_title")} (${queue.size})"
            setTextColor(Color.parseColor("#86EFAC"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val pinToggleTv = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            isFocusable = true
            isClickable = true
        }
        header.addView(titleTv)
        header.addView(pinToggleTv)
        box.addView(header)

        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230))
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(listLayout)
        box.addView(scroll)

        fun styleToggle() {
            pinToggleTv.text = if (pinnedOnly) AppLang.t(this@MainActivity, "pinned_only") else AppLang.t(this@MainActivity, "all_songs")
            pinToggleTv.setTextColor(if (pinnedOnly) Color.parseColor("#FEF08A") else Color.parseColor("#CBD5E1"))
            pinToggleTv.background = GradientDrawable().apply {
                setColor(if (pinnedOnly) Color.parseColor("#422F0A") else Color.parseColor("#22FFFFFF"))
                setStroke(dp(1), if (pinnedOnly) Color.parseColor("#F59E0B") else Color.parseColor("#44FFFFFF"))
                cornerRadius = dp(8).toFloat()
            }
        }

        lateinit var renderRows: () -> Unit
        renderRows = {
            styleToggle()
            listLayout.removeAllViews()
            val pinned = Prefs.getPinnedTracks(this)
            val rows = queue.mapIndexed { idx, qi ->
                val t = qi.description?.title?.toString().orEmpty().ifBlank { "Track ${idx + 1}" }
                val key = "${ctrl.packageName}|$t"
                Triple(idx, qi, key)
            }.let { all ->
                val filtered = if (pinnedOnly) all.filter { pinned.contains(it.third) } else all
                filtered.sortedByDescending { if (pinned.contains(it.third)) 1 else 0 }
            }

            rows.forEach { (idx, qi, key) ->
                val isPin = pinned.contains(key)
                val isPlaying = qi.queueId == activeQueueId
                val t = qi.description?.title?.toString().orEmpty().ifBlank { "Track ${idx + 1}" }
                val prefix = buildString {
                    if (isPlaying) append("▶ ")
                    if (isPin) append("★ ")
                    append("${idx + 1}. ")
                }
                val rowTv = TextView(this).apply {
                    text = "$prefix$t"
                    setTextColor(if (isPlaying) Color.parseColor("#4ADE80") else if (isPin) Color.parseColor("#FDE047") else Color.WHITE)
                    textSize = 13f
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    isFocusable = true
                    isClickable = true
                    setOnFocusChangeListener { v, has ->
                        if (has) resetAutoHide()
                        v.background = GradientDrawable().apply {
                            setColor(if (has) Color.parseColor("#3322C55E") else if (isPlaying) Color.parseColor("#22166534") else Color.TRANSPARENT)
                            if (has) setStroke(dp(1), Color.parseColor("#4ADE80"))
                            cornerRadius = dp(8).toFloat()
                        }
                    }
                    setOnClickListener {
                        activeQueueId = qi.queueId
                        ctrl.transportControls.skipToQueueItem(qi.queueId)
                        renderRows()
                        resetAutoHide()
                        handler.postDelayed({ updateNowPlaying() }, 400L)
                    }
                    setOnLongClickListener {
                        val nowPin = Prefs.togglePinnedTrack(this@MainActivity, key)
                        Toast.makeText(
                            this@MainActivity,
                            if (nowPin) "★ ${AppLang.t(this@MainActivity, "pin_song")}" else AppLang.t(this@MainActivity, "unpin_song"),
                            Toast.LENGTH_SHORT
                        ).show()
                        renderRows()
                        resetAutoHide()
                        true
                    }
                }
                listLayout.addView(rowTv)
            }
        }

        pinToggleTv.setOnClickListener {
            pinnedOnly = !pinnedOnly
            Prefs.setPinnedOnlyMode(this, pinnedOnly)
            renderRows()
            resetAutoHide()
        }

        dialog.setOnKeyListener { _, _, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN) resetAutoHide()
            false
        }
        dialog.setOnDismissListener {
            autoHideRef?.let { handler.removeCallbacks(it) }
            btnMediaQueue.text = "▾"
        }

        btnMediaQueue.text = "▴"
        renderRows()
        dialog.setContentView(box)
        dialog.show()
        resetAutoHide()
    }

    private fun showNoInternetDialog(onRetry: (() -> Unit)? = null) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20E1F3A"))
                setStroke(dp(2), Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(420), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val h = TextView(this).apply {
            text = "⚠ ${AppLang.t(this@MainActivity, "no_internet_title")}"
            setTextColor(Color.parseColor("#FDE047"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        }
        val m = TextView(this).apply {
            text = AppLang.t(this@MainActivity, "no_internet_msg")
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 14f
            setPadding(0, dp(8), 0, dp(16))
        }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun makeBtn(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2238BDF8"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(10).toFloat()
            }
            setOnFocusChangeListener { v, has ->
                (v.background as? GradientDrawable)?.setColor(Color.parseColor(if (has) "#0284C7" else "#2238BDF8"))
            }
            setOnClickListener { onClick() }
        }
        val bNet = makeBtn(AppLang.t(this@MainActivity, "network_settings")) {
            dialog.dismiss()
            try { startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) } catch (_: Exception) {}
        }
        val bRetry = makeBtn(AppLang.t(this@MainActivity, "retry")) {
            dialog.dismiss()
            onRetry?.invoke()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(10)
            }
        }
        btnRow.addView(bNet)
        btnRow.addView(bRetry)
        card.addView(h)
        card.addView(m)
        card.addView(btnRow)
        dialog.setContentView(card)
        dialog.show()
    }

    private fun showWeatherPopup() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20E1F3A"))
                setStroke(dp(2), Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
        }
        val titleTv = TextView(this).apply {
            text = "${AppLang.t(this@MainActivity, "weather_details")} • ${Prefs.getWeatherCityName(this@MainActivity)}"
            setTextColor(Color.parseColor("#7DD3FC"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }
        val bodyTv = TextView(this).apply {
            text = AppLang.t(this@MainActivity, "searching")
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, dp(10), 0, dp(14))
        }
        val searchBtn = TextView(this).apply {
            text = "🔍 ${AppLang.t(this@MainActivity, "search_city_pin")}"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2238BDF8"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(10).toFloat()
            }
            setOnFocusChangeListener { v, has ->
                (v.background as? GradientDrawable)?.setColor(Color.parseColor(if (has) "#0284C7" else "#2238BDF8"))
            }
            setOnClickListener {
                dialog.dismiss()
                showCityPinSearchDialog()
            }
        }

        card.addView(titleTv)
        card.addView(bodyTv)
        card.addView(searchBtn)
        dialog.setContentView(card)
        dialog.show()

        if (!AppLang.isOnline(this)) {
            bodyTv.text = "${AppLang.t(this@MainActivity, "no_internet_title")} — ${AppLang.t(this@MainActivity, "no_internet_msg")}"
            return
        }

        WeatherNewsHelper.fetchDetailedWeather(
            Prefs.getWeatherCityName(this),
            Prefs.getWeatherLat(this),
            Prefs.getWeatherLon(this),
            AppLang.get(this)
        ) { w ->
            runOnUiThread {
                if (w == null) {
                    bodyTv.text = AppLang.t(this@MainActivity, "city_not_found")
                } else {
                    bodyTv.text = buildString {
                        append("${w.icon}  ${w.tempC}°C  (${w.desc})\n\n")
                        append("${AppLang.t(this@MainActivity, "feels_like")}: ${w.feelsLikeC}°C\n")
                        append("${AppLang.t(this@MainActivity, "min_max")}: ${w.minC}°C / ${w.maxC}°C\n")
                        append("${AppLang.t(this@MainActivity, "humidity")}: ${w.humidity}%\n")
                        append("${AppLang.t(this@MainActivity, "wind")}: ${w.windKmh} km/h")
                    }
                    val hideCity = Prefs.isHideCityName(this@MainActivity)
                    tvWeather.text = if (hideCity) "${w.icon} ${w.tempC}°C" else "${w.icon} ${w.tempC}°C ${w.city}"
                }
            }
        }
    }

    private fun showCityPinSearchDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20E1F3A"))
                setStroke(dp(2), Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
        }
        val input = android.widget.EditText(this).apply {
            hint = AppLang.t(this@MainActivity, "search_city_pin")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            isSingleLine = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(10).toFloat()
            }
        }
        val resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val btnSearch = TextView(this).apply {
            text = "🔍 ${AppLang.t(this@MainActivity, "search")}"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener {
                val q = input.text.toString().trim()
                if (q.isEmpty()) return@setOnClickListener
                resultsBox.removeAllViews()
                resultsBox.addView(TextView(this@MainActivity).apply {
                    text = AppLang.t(this@MainActivity, "searching")
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setPadding(0, dp(8), 0, 0)
                })
                WeatherNewsHelper.searchCitiesOrPin(q) { list ->
                    runOnUiThread {
                        resultsBox.removeAllViews()
                        if (list.isEmpty()) {
                            resultsBox.addView(TextView(this@MainActivity).apply {
                                text = AppLang.t(this@MainActivity, "city_not_found")
                                setTextColor(Color.parseColor("#F87171"))
                                setPadding(0, dp(8), 0, 0)
                            })
                            return@runOnUiThread
                        }
                        list.forEach { item ->
                            val row = TextView(this@MainActivity).apply {
                                text = item.displayName
                                setTextColor(Color.WHITE)
                                textSize = 13f
                                setPadding(dp(10), dp(8), dp(10), dp(8))
                                isFocusable = true
                                isClickable = true
                                setOnFocusChangeListener { v, has ->
                                    v.setBackgroundColor(if (has) Color.parseColor("#3338BDF8") else Color.TRANSPARENT)
                                }
                                setOnClickListener {
                                    Prefs.setWeatherLocation(this@MainActivity, item.shortName, item.lat, item.lon)
                                    dialog.dismiss()
                                    showWeatherPopup()
                                }
                            }
                            resultsBox.addView(row)
                        }
                    }
                }
            }
        }

        card.addView(input)
        card.addView(btnSearch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })
        card.addView(resultsBox)
        dialog.setContentView(card)
        dialog.show()
    }

    // === v2.8: WISHES.JSON DATE-WISE HERO CARD + DETAILS POPUP + AUDIO ===
    private fun loadWishes() {
        if (!Prefs.getWishesEnabled(this)) {
            wishSlide = null
            showHeroSlide()
            return
        }
        val urlStr = Prefs.getWishesUrl(this).trim()
        if (urlStr.isBlank()) {
            wishSlide = null
            showHeroSlide()
            return
        }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date())
        Thread {
            var found: WishSlide? = null
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = JSONArray(body)
                    var defaultObj: org.json.JSONObject? = null
                    var todayObj: org.json.JSONObject? = null
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val d = obj.optString("date", "").trim()
                        if (d == today) {
                            todayObj = obj
                            break
                        } else if (d.equals("default", ignoreCase = true)) {
                            defaultObj = obj
                        }
                    }
                    val chosen = todayObj ?: defaultObj
                    if (chosen != null) {
                        val title = chosen.optString("title", "").trim()
                        if (title.isNotEmpty()) {
                            found = WishSlide(
                                badge = chosen.optString("badge", "शुभेच्छा").trim().ifEmpty { "शुभेच्छा" },
                                title = title,
                                subtitle = chosen.optString("subtitle", "").trim(),
                                details = chosen.optString("details", "").trim(),
                                imageUrl = chosen.optString("image", "").trim(),
                                audioUrl = chosen.optString("audio", "").trim()
                            )
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            runOnUiThread {
                val changed = wishSlide != found
                wishSlide = found
                if (changed) {
                    heroIndex = 0
                }
                showHeroSlide()
            }
        }.start()
    }

    private fun stopWishAudio() {
        try {
            wishMediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        } catch (_: Exception) {
        }
        wishMediaPlayer = null
        tts?.stop()
    }

    private fun showWishDetailsDialog(wish: WishSlide) {
        speakWishText("${wish.title}. ${wish.subtitle}. ${wish.details}")
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20B1324"))
                setStroke(dp(1), Color.parseColor("#F59E0B"))
                cornerRadius = dp(16).toFloat()
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val tag = TextView(this).apply {
            text = wish.badge
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D97706"))
                cornerRadius = dp(6).toFloat()
            }
        }
        val title = TextView(this).apply {
            text = wish.title
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), 0, 0, 0)
        }
        header.addView(tag)
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(header)

        val scroll = ScrollView(this)
        val bodyLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (wish.imageUrl.isNotBlank()) {
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(180)
                ).apply { bottomMargin = dp(12) }
            }
            bodyLayout.addView(iv)
            TmdbHelper.loadBitmap(wish.imageUrl) { bmp ->
                runOnUiThread { if (bmp != null) iv.setImageBitmap(bmp) }
            }
        }

        if (wish.subtitle.isNotBlank()) {
            bodyLayout.addView(TextView(this).apply {
                text = wish.subtitle
                setTextColor(Color.parseColor("#FDE047"))
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, dp(8))
            })
        }

        val detailText = wish.details.ifBlank { wish.subtitle.ifBlank { wish.title } }
        bodyLayout.addView(TextView(this).apply {
            text = detailText
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 14f
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(4), 0, dp(10))
        })

        scroll.addView(bodyLayout)
        box.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(290)))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(12), 0, 0)
        }

        if (wish.audioUrl.isNotBlank()) {
            lateinit var btnAudio: TextView
            btnAudio = makeSubtlePill("▶ ऐका (Play)") {
                if (wishMediaPlayer?.isPlaying == true) {
                    stopWishAudio()
                    btnAudio.text = "▶ ऐका (Play)"
                } else {
                    stopWishAudio()
                    btnAudio.text = "⏳ लोड..."
                    Thread {
                        try {
                            val mp = MediaPlayer().apply {
                                setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .build()
                                )
                                setDataSource(wish.audioUrl)
                                setOnPreparedListener {
                                    wishMediaPlayer = it
                                    it.start()
                                    runOnUiThread { btnAudio.text = "⏹ थांबवा (Stop)" }
                                }
                                setOnCompletionListener {
                                    stopWishAudio()
                                    runOnUiThread { btnAudio.text = "▶ ऐका (Play)" }
                                }
                                setOnErrorListener { _, _, _ ->
                                    stopWishAudio()
                                    runOnUiThread {
                                        btnAudio.text = "▶ ऐका (Play)"
                                        Toast.makeText(this@MainActivity, "ऑडिओ प्ले करता आला नाही", Toast.LENGTH_SHORT).show()
                                    }
                                    true
                                }
                                prepareAsync()
                            }
                            wishMediaPlayer = mp
                        } catch (_: Exception) {
                            stopWishAudio()
                            runOnUiThread {
                                btnAudio.text = "▶ ऐका (Play)"
                                Toast.makeText(this@MainActivity, "ऑडिओ लिंक लोड झाली नाही", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }.start()
                }
            }
            footer.addView(
                btnAudio,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { marginEnd = dp(10) }
            )
        }

        val btnClose = makeSubtlePill("बंद करा") {
            dialog.dismiss()
        }
        footer.addView(btnClose)
        box.addView(footer)

        dialog.setOnDismissListener { stopWishAudio() }
        dialog.setContentView(box)
        dialog.window?.setLayout(dp(600), WindowManager.LayoutParams.WRAP_CONTENT)
        dialog.show()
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

            // Fallback check for active network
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
                val bmp = when (newMode) {
                    2 -> drawEthernetIcon()
                    1 -> drawWifiIcon(offline = false)
                    else -> drawWifiIcon(offline = true)
                }
                ivNetIcon.setImageBitmap(bmp)
                (ivNetIcon.parent as? View)?.contentDescription = when (newMode) {
                    2 -> "Ethernet RJ45 Connected"
                    1 -> "Wi-Fi Connected"
                    else -> "Offline"
                }
            }

            (ivVpnIcon.parent as? View)?.visibility = if (hasVpn) View.VISIBLE else View.GONE
        } catch (_: Exception) {
        }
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

        val cardsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val launcherCard = makeQuickSettingTile(
            iconBmp = drawLauncherIcon(),
            label = "Launcher\nSettings"
        ) {
            dialog.dismiss()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val androidCard = makeQuickSettingTile(
            iconBmp = drawAndroidIcon(),
            label = "Android\nSettings"
        ) {
            dialog.dismiss()
            AppUtils.openSystemSettings(this, Settings.ACTION_SETTINGS)
        }

        cardsRow.addView(
            launcherCard,
            LinearLayout.LayoutParams(dp(145), dp(115)).apply { marginEnd = dp(12) }
        )
        cardsRow.addView(
            androidCard,
            LinearLayout.LayoutParams(dp(145), dp(115))
        )
        box.addView(cardsRow)

        dialog.setContentView(box)
        dialog.window?.apply {
            setGravity(Gravity.TOP or Gravity.START)
            val lp = attributes
            lp.x = dp(28)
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
            val states = StateListDrawable().apply {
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
            background = states
            val iv = ImageView(this@MainActivity).apply {
                setImageBitmap(iconBmp)
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { bottomMargin = dp(10) }
            }
            val tv = TextView(this@MainActivity).apply {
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

    // === BREAKING NEWS SHORT READER POPUP ===
    private fun showShortNewsDialog() {
        val items = WeatherNewsHelper.lastNewsItems
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20B1324"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val redTag = TextView(this).apply {
            text = "ताज्या बातम्या"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DC2626"))
                cornerRadius = dp(6).toFloat()
            }
        }
        val title = TextView(this).apply {
            text = "शेवगाव • अहिल्यानगर • महाराष्ट्र (संक्षिप्त)"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), 0, 0, 0)
        }
        header.addView(redTag)
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(header)

        val scroll = ScrollView(this)
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (items.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = WeatherNewsHelper.lastNews
                setTextColor(Color.parseColor("#E2E8F0"))
                textSize = 14f
                setPadding(dp(8), dp(16), dp(8), dp(16))
            }
            listLayout.addView(emptyTv)
        } else {
            items.forEachIndexed { idx, item ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    isFocusable = true
                    isClickable = true
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    background = makeCardDrawable("#131F36", "#233452", "#38BDF8", 10)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                val h = TextView(this).apply {
                    text = "${idx + 1}. ${item.title}"
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                }
                val s = TextView(this).apply {
                    val cleanTitle = item.title.take(20).trim()
                    val showSnip = item.snippet.isNotBlank() && !item.snippet.contains(cleanTitle, ignoreCase = true)
                    text = if (showSnip) item.snippet else ""
                    visibility = if (showSnip) View.VISIBLE else View.GONE
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12f
                    setPadding(0, dp(4), 0, dp(4))
                }
                val metaText = listOf(item.source, item.pubDate).filter { it.isNotBlank() }.joinToString("  •  ")
                val m = TextView(this).apply {
                    text = metaText
                    setTextColor(Color.parseColor("#38BDF8"))
                    textSize = 11f
                }
                card.addView(h)
                card.addView(s)
                if (metaText.isNotEmpty()) card.addView(m)
                listLayout.addView(card)
            }
        }
        scroll.addView(listLayout)
        box.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(330)))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(12), 0, 0)
        }
        val btnLive = makeSubtlePill("▶ Live News (SmartTube)") {
            dialog.dismiss()
            AppUtils.launchSmartTubeOrYouTube(this)
        }
        val btnClose = makeSubtlePill("बंद करा") {
            dialog.dismiss()
        }
        footer.addView(btnLive, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
        footer.addView(btnClose)
        box.addView(footer)

        dialog.setContentView(box)
        dialog.window?.setLayout(dp(600), WindowManager.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    // === WHITE VECTOR ICON DRAWING HELPERS (NO XML NEEDED!) ===
    private fun makeVectorIconButton(bmp: Bitmap, onClick: () -> Unit): FrameLayout {
        val wrap = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            val states = StateListDrawable().apply {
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
            background = states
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
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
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
        if (offline) {
            c.drawLine(12f, 12f, 52f, 52f, strokePaint(Color.parseColor("#EF4444"), 4.6f))
        }
        return bmp
    }

    private fun drawEthernetIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.2f)
        val path = Path().apply {
            moveTo(14f, 12f)
            lineTo(50f, 12f)
            lineTo(50f, 42f)
            lineTo(41f, 42f)
            lineTo(41f, 50f)
            lineTo(23f, 50f)
            lineTo(23f, 42f)
            lineTo(14f, 42f)
            close()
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
            moveTo(32f, 8f)
            lineTo(52f, 16f)
            lineTo(52f, 31f)
            quadTo(52f, 47f, 32f, 56f)
            quadTo(12f, 47f, 12f, 31f)
            lineTo(12f, 16f)
            close()
        }
        c.drawPath(path, p)
        val chk = Path().apply {
            moveTo(22f, 32f)
            lineTo(29f, 39f)
            lineTo(43f, 24f)
        }
        c.drawPath(chk, strokePaint(Color.parseColor("#38BDF8"), 4.6f))
        return bmp
    }

    private fun drawBluetoothIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.4f)
        val path = Path().apply {
            moveTo(19f, 20f)
            lineTo(44f, 42f)
            lineTo(31f, 54f)
            lineTo(31f, 10f)
            lineTo(44f, 22f)
            lineTo(19f, 44f)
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
        val tri = Path().apply {
            moveTo(28f, 25f)
            lineTo(28f, 37f)
            lineTo(39f, 31f)
            close()
        }
        c.drawPath(tri, fillPaint(Color.WHITE))
        return bmp
    }

    private fun drawGearIcon(color: Int = Color.WHITE): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(color, 4.4f)
        c.drawCircle(32f, 32f, 11f, p)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val x1 = (32 + Math.cos(angle) * 16).toFloat()
            val y1 = (32 + Math.sin(angle) * 16).toFloat()
            val x2 = (32 + Math.cos(angle) * 23).toFloat()
            val y2 = (32 + Math.sin(angle) * 23).toFloat()
            c.drawLine(x1, y1, x2, y2, strokePaint(color, 6.2f))
        }
        return bmp
    }

    private fun drawRefreshIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.6f)
        c.drawArc(RectF(12f, 12f, 52f, 52f), 25f, 300f, false, p)
        val arrow = Path().apply {
            moveTo(44f, 10f)
            lineTo(52f, 22f)
            lineTo(39f, 22f)
        }
        c.drawPath(arrow, p)
        return bmp
    }

    private fun drawLauncherIcon(): Bitmap {
        val (bmp, c) = newIconCanvas()
        val p = strokePaint(Color.WHITE, 4.8f)
        val path = Path().apply {
            moveTo(12f, 52f)
            lineTo(32f, 12f)
            lineTo(52f, 52f)
            moveTo(20f, 39f)
            lineTo(44f, 39f)
        }
        c.drawPath(path, p)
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

    // === WALLPAPER, HERO, OTT, APPS, NOW PLAYING ===
    private fun loadWallpaper() {
        val uriStr = Prefs.getWallpaperUri(this)
        if (uriStr.isBlank()) {
            ivWallpaper.visibility = View.GONE
            ivWallpaper.setImageDrawable(null)
            return
        }
        try {
            val uri = Uri.parse(uriStr)
            contentResolver.openInputStream(uri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                if (bmp != null) {
                    ivWallpaper.setImageBitmap(bmp)
                    ivWallpaper.visibility = View.VISIBLE
                }
            }
        } catch (_: Exception) {
            ivWallpaper.visibility = View.GONE
        }
    }

    private fun restartHeroTimer() {
        handler.removeCallbacks(heroAutoSlide)
        handler.postDelayed(heroAutoSlide, 6_000L)
    }

    private fun updateNowPlaying() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val comp = ComponentName(this, MediaNotificationListener::class.java)
            val sessions = msm.getActiveSessions(comp)

            // 1st priority: Actively playing / buffering (e.g. VLC playing beats paused JioSaavn!)
            val playingTarget = sessions.firstOrNull {
                val st = it.playbackState?.state
                st == PlaybackState.STATE_PLAYING ||
                    st == PlaybackState.STATE_BUFFERING ||
                    st == PlaybackState.STATE_SKIPPING_TO_NEXT ||
                    st == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
            }

            // 2nd priority: Paused session (only if not dismissed with ✕)
            val pausedTarget = if (playingTarget == null) {
                sessions.firstOrNull {
                    if (it.playbackState?.state != PlaybackState.STATE_PAUSED) return@firstOrNull false
                    val meta = it.metadata
                    val t = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                        ?: ""
                    val key = "${it.packageName}|$t"
                    key != mediaDismissedTrack && t != mediaDismissedTrack
                }
            } else null

            val target = playingTarget ?: pausedTarget
            if (target != null) {
                val meta = target.metadata
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                    ?: target.packageName.substringAfterLast('.').ifBlank { "Now Playing" }
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: target.packageName.substringAfterLast('.')
                val isPlaying = target.playbackState?.state == PlaybackState.STATE_PLAYING
                val key = "${target.packageName}|$title"

                if (isPlaying) {
                    mediaDismissedTrack = ""
                } else if (key == mediaDismissedTrack) {
                    activeController = null
                    mediaLocked = false
                    btnMediaQueue.visibility = View.GONE
                    mediaBar.visibility = View.INVISIBLE
                    return
                }

                activeController = target
                val hasQueue = !target.queue.isNullOrEmpty()
                btnMediaQueue.visibility = if (hasQueue) View.VISIBLE else View.GONE
                tvMediaTitle.text = title
                if (!mediaLocked) {
                    val qHint = if (hasQueue) " • Queue: ${target.queue?.size ?: 0}" else " • OK: रिमोट"
                    tvMediaSub.text = (if (isPlaying) "Now Playing • $artist" else "Paused • $artist") + qHint
                }
                btnMediaPlay.text = if (isPlaying) "⏸" else "▶"
                mediaBar.visibility = View.VISIBLE
                return
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        activeController = null
        mediaLocked = false
        btnMediaQueue.visibility = View.GONE
        mediaBar.visibility = View.INVISIBLE
    }

    private fun loadFeatured() {
        TmdbHelper.fetchFeatured(Prefs.getFilterLang(this)) { list ->
            runOnUiThread {
                tmdbSlides = list
                if (heroIndex >= totalSlideCount()) heroIndex = 0
                showHeroSlide()
            }
        }
    }

    private fun loadOttPosters() {
        val customJsonUrl = "https://raw.githubusercontent.com/shelkejeet-collab/fast-tv-launcher/main/ott_posters.json"
        Thread {
            val manualMap = mutableMapOf<String, String>()
            try {
                val conn = (URL(customJsonUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val obj = org.json.JSONObject(body)
                    obj.keys().forEach { k ->
                        val v = obj.optString(k, "").trim()
                        if (v.isNotBlank()) manualMap[k] = v
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }

            TmdbHelper.fetchOttPosters { autoMap ->
                runOnUiThread {
                    val poolUrls = autoMap.values.distinct().filter { it.isNotBlank() }
                    ottBackdrops.entries.forEachIndexed { idx, (key, iv) ->
                        // १. Manual URL तपासणे (ott_posters.json मधून)
                        val manualUrl = manualMap[key]?.takeIf { it.isNotBlank() }
                        
                        // २. Auto URL fallback (TMDB वरून)
                        val primaryAutoUrl = autoMap[key]
                            ?: if (key.contains("Hotstar", true)) autoMap["JioHotstar"] ?: autoMap["Hotstar"] else null
                        
                        // अंतिम निवडलेली लिंक
                        val targetUrl = manualUrl
                            ?: primaryAutoUrl?.takeIf { it.isNotBlank() }
                            ?: poolUrls.getOrNull(idx % poolUrls.size.coerceAtLeast(1))
                            ?: return@forEachIndexed

                        TmdbHelper.loadBitmap(targetUrl) { bmp ->
                            runOnUiThread {
                                if (bmp != null) {
                                    iv.setImageBitmap(bmp)
                                } else {
                                    val alt = poolUrls.firstOrNull { it != targetUrl } ?: return@runOnUiThread
                                    TmdbHelper.loadBitmap(alt) { b2 ->
                                        runOnUiThread { if (b2 != null) iv.setImageBitmap(b2) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }.start()
    }

    private fun showHeroSlide() {
        val count = totalSlideCount()
        if (count == 0) return
        if (heroIndex >= count) heroIndex = 0

        val wish = wishSlide
        val reqIndex = heroIndex
        ivHeroBackdrop.setImageDrawable(null)

        if (wish != null && heroIndex == 0) {
            tvHeroBadge.text = wish.badge
            tvHeroTitle.text = wish.title
            tvHeroSub.text = wish.subtitle
            tvHeroProvider.text = if (wish.audioUrl.isNotBlank()) "OK: वाचा / ऐका ▶" else "OK: सविस्तर वाचा"
            if (wish.imageUrl.isNotBlank()) {
                TmdbHelper.loadBitmap(wish.imageUrl) { bmp ->
                    runOnUiThread {
                        if (heroIndex != reqIndex) return@runOnUiThread
                        if (bmp != null) ivHeroBackdrop.setImageBitmap(bmp)
                    }
                }
           
            } else {
                ivHeroBackdrop.setImageBitmap(createWishCosmicBackdrop())
            }
        } else {
            val tmdbIdx = if (wish != null) heroIndex - 1 else heroIndex
            val item = tmdbSlides.getOrNull(tmdbIdx) ?: return
            tvHeroBadge.text = item.badge
            tvHeroTitle.text = item.title
            tvHeroSub.text = item.meta
            tvHeroProvider.text = item.providerName
            TmdbHelper.loadBitmap(item.backdropUrl) { bmp ->
                runOnUiThread {
                    if (heroIndex != reqIndex) return@runOnUiThread
                    if (bmp != null) ivHeroBackdrop.setImageBitmap(bmp) else ivHeroBackdrop.setImageDrawable(null)
                }
            }
        }

        dotsRow.removeAllViews()
        for (i in 0 until count) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == heroIndex) Color.WHITE else Color.parseColor("#64748B"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(5) }
            }
            dotsRow.addView(dot)
        }
    }

    private fun loadAppsRow() {
        appsRow.removeAllViews()
        val pm = packageManager
        val hidden = Prefs.getHiddenPackages(this) + Prefs.getHiddenSetV28(this)
        val order = Prefs.getAppOrder(this)
        val all = AppUtils.getInstalledLaunchableApps(this).filterNot { it.packageName in hidden }
        val sorted = all.sortedWith(compareBy<InstalledApp> {
            val idx = order.indexOf(it.packageName)
            if (idx >= 0) idx else Int.MAX_VALUE
        }.thenBy { it.label.lowercase() })
        val apps = sorted.take(6)

        apps.forEachIndexed { idx, app ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeCardDrawable("#131E30", "#22324A", "#38BDF8", 10)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                isFocusable = true
                isClickable = true
                isLongClickable = true
                setOnClickListener { AppUtils.launchPackage(this@MainActivity, app.packageName) }
                setOnLongClickListener {
                    showHomeAppOptions(app.packageName, app.label, sorted.map { it.packageName }, idx)
                    true
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    marginEnd = dp(8)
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
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(6), 0, 0, 0)
            }
            card.addView(iv, LinearLayout.LayoutParams(dp(22), dp(22)))
            card.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            appsRow.addView(card)
        }

        // Apps रोमध्ये शेवटी छोटे All Apps बटण
        val allAppsBtn = TextView(this).apply {
            text = "All Apps →"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = makeCardDrawable("#1D3557", "#3B82F6", "#7DD3FC", 10)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AllAppsActivity::class.java))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(44)
            )
        }
        appsRow.addView(allAppsBtn)
    }
    

    private fun showHomeAppOptions(pkg: String, label: String, currentOrder: List<String>, idx: Int) {
        val options = arrayOf("← डावीकडे हलवा (Move Left)", "→ उजवीकडे हलवा (Move Right)", "अ‍ॅप लपवा (Hide App)")
        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(options) { _, which ->
                val list = currentOrder.toMutableList()
                when (which) {
                    0 -> if (idx > 0) {
                        val tmp = list[idx - 1]; list[idx - 1] = list[idx]; list[idx] = tmp
                        Prefs.setAppOrder(this, list)
                        loadAppsRow()
                    }
                    1 -> if (idx < list.lastIndex) {
                        val tmp = list[idx + 1]; list[idx + 1] = list[idx]; list[idx] = tmp
                        Prefs.setAppOrder(this, list)
                        loadAppsRow()
                    }
                    2 -> {
                        Prefs.hidePackage(this, pkg)
                        Toast.makeText(this, "$label लपवले (Settings → Hidden Apps)", Toast.LENGTH_SHORT).show()
                        loadAppsRow()
                    }
                }
            }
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
            clipToOutline = true
            background = makeOttDrawable(spec.startHex, spec.endHex)
            setOnClickListener { spec.onClick() }
            layoutParams = LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                if (!isLast) marginEnd = dp(10)
            }
        }
        val ivBg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.72f
        }
        ottBackdrops[spec.title] = ivBg
        frame.addView(ivBg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val scrim = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#22000000"), Color.parseColor("#CC060A12"))
            ).apply { cornerRadius = dp(12).toFloat() }
        }
        frame.addView(scrim, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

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

    private fun makeTinyCtl(glyph: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = glyph
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        val states = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#0EA5E9"))
                    cornerRadius = dp(14).toFloat()
                }
            )
            addState(intArrayOf(), GradientDrawable().apply { setColor(Color.TRANSPARENT) })
        }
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
        setPadding(dp(12), dp(5), dp(12), dp(5))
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
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("mr", "IN"))
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setSpeechRate(0.95f)
                isTtsReady = true
            }
        }
    }

 private fun speakWishText(textToSpeak: String) {
        if (isTtsReady && textToSpeak.isNotEmpty()) {
            tts?.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, "wish_tts")
        }
    }   
 private fun createWishCosmicBackdrop(width: Int = 1280, height: Int = 720): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // 1. सण-उत्सव व अध्यात्मिक ग्रेडियंट बॅकग्राउंड
        val bgGrad = android.graphics.LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(
                Color.parseColor("#1E1B4B"), // गडद निळसर जांभळा
                Color.parseColor("#4C1D95"), // रॉयल जांभळा
                Color.parseColor("#7C2D12"), // उत्सवी भगवा-तांबूस
                Color.parseColor("#0F172A")  // रात्रीचा निळा
            ),
            null,
            android.graphics.Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { shader = bgGrad })

        // 2. उजव्या बाजूला नवग्रह व राशी चक्राचे केंद्र
        val cx = width * 0.77f
        val cy = height * 0.50f

        // सोनेरी उत्सवी प्रकाश (Glow)
        val glow = android.graphics.RadialGradient(
            cx, cy, 340f,
            intArrayOf(Color.parseColor("#66F59E0B"), Color.parseColor("#22FDE047"), Color.TRANSPARENT),
            null,
            android.graphics.Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, 340f, Paint().apply { shader = glow })

        // उत्सवाचे हलके प्रकाशकिरण (Festival Sunburst Rays)
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22FDE047")
            strokeWidth = 3f
        }
        for (i in 0 until 24) {
            val angle = Math.toRadians(i * 15.0)
            val x2 = cx + (Math.cos(angle) * 320f).toFloat()
            val y2 = cy + (Math.sin(angle) * 320f).toFloat()
            c.drawLine(cx, cy, x2, y2, rayPaint)
        }

        // 3. ग्रह व राशींची वर्तुळे (Orbits)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#55FBBF24")
            strokeWidth = 2f
        }
        c.drawCircle(cx, cy, 245f, ringPaint)
        c.drawCircle(cx, cy, 180f, ringPaint)
        c.drawCircle(cx, cy, 115f, ringPaint)
        c.drawCircle(cx, cy, 55f, ringPaint)

        // 4. 12 राशींची चिन्हे (Zodiac Ring)
        val zodiac = arrayOf("♈", "♉", "♊", "♋", "♌", "♍", "♎", "♏", "♐", "♑", "♒", "♓")
        val zPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CCFDE68A")
            textSize = 30f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        for (i in zodiac.indices) {
            val angle = Math.toRadians(i * 30.0 - 90.0)
            val x = cx + (Math.cos(angle) * 212f).toFloat()
            val y = cy + (Math.sin(angle) * 212f).toFloat() + 10f
            c.drawText(zodiac[i], x, y, zPaint)
        }

        // 5. नवग्रह मंडल (9 Graha Dots on inner orbits)
        val grahaColors = intArrayOf(
            Color.parseColor("#F59E0B"), // सूर्य
            Color.parseColor("#F8FAFC"), // चंद्र
            Color.parseColor("#EF4444"), // मंगळ
            Color.parseColor("#22C55E"), // बुध
            Color.parseColor("#FACC15"), // गुरू
            Color.parseColor("#E0F2FE"), // शुक्र
            Color.parseColor("#60A5FA"), // शनी
            Color.parseColor("#94A3B8"), // राहू
            Color.parseColor("#C084FC")  // केतू
        )
        val gPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (i in 0 until 9) {
            val radius = if (i % 2 == 0) 115f else 180f
            val angle = Math.toRadians(i * 40.0 + 18.0)
            val gx = cx + (Math.cos(angle) * radius).toFloat()
            val gy = cy + (Math.sin(angle) * radius).toFloat()
            gPaint.color = grahaColors[i]
            c.drawCircle(gx, gy, if (i == 0) 11f else 7.5f, gPaint)
        }

        // मध्यभागी शुभ चिन्ह (सूर्य / स्वस्तिक / स्टार)
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FEF08A")
            textSize = 44f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText("✦", cx, cy + 15f, centerPaint)

        // 6. बॅकग्राउंडमध्ये लुकलुकणाऱ्या चांदण्या
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#88FFFFFF")
        }
        val starCoords = arrayOf(
            0.12f to 0.18f, 0.25f to 0.12f, 0.42f to 0.22f,
            0.55f to 0.14f, 0.18f to 0.80f, 0.48f to 0.78f,
            0.60f to 0.86f, 0.35f to 0.45f, 0.92f to 0.15f,
            0.94f to 0.82f, 0.08f to 0.52f, 0.65f to 0.28f
        )
        for ((sx, sy) in starCoords) {
            c.drawCircle(width * sx, height * sy, 2.8f, starPaint)
        }

        return bmp
    }
}
