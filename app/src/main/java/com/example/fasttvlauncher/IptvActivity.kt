package com.example.fasttvlauncher

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors

class IptvActivity : AppCompatActivity() {

    private val categories = listOf("Favorites", "All", "Marathi", "Hindi", "News", "Entertainment", "Sports", "Movies")
    private var selectedCategory = "Marathi"
    private var allChannels: List<ChannelItem> = emptyList()
    private var visibleChannels: List<ChannelItem> = emptyList()
    private var currentChannelIdx = -1
    private var currentChannelUrl = ""

    private val ioPool = Executors.newSingleThreadExecutor()
    private var player: ExoPlayer? = null

    private lateinit var playerView: PlayerView
    private lateinit var guideOverlay: LinearLayout
    private lateinit var listLayout: LinearLayout
    private lateinit var infoStrip: LinearLayout
    private lateinit var tvStatus: TextView
    private lateinit var tvPlayingNumber: TextView
    private lateinit var tvPlayingTitle: TextView
    private lateinit var tvPlayingGroup: TextView
    private lateinit var btnScaleMode: TextView
    private lateinit var btnPlayerFav: TextView
    private val catButtons = mutableMapOf<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        loadPlaylist()
    }

    override fun onResume() {
        super.onResume()
        // Keep floating corner clock visible over full-screen Live TV, hidden while guide is open
        OverlayWidgetService.setLauncherVisible(this, guideOverlay.visibility == View.VISIBLE)
    }

    override fun onPause() {
        player?.pause()
        OverlayWidgetService.setLauncherVisible(this, false)
        super.onPause()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        ioPool.shutdownNow()
        super.onDestroy()
    }

    @OptIn(UnstableApi::class)
    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        // === 1. FULL-SCREEN BACKGROUND LIVE TV PLAYER ===
        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = toExoResizeMode(Prefs.getVideoResizeMode(this@IptvActivity))
            setOnClickListener {
                if (guideOverlay.visibility == View.VISIBLE) {
                    hideGuide()
                } else {
                    toggleInfoStrip()
                }
            }
        }
        root.addView(
            playerView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        // === 2. LEFT-SIDE SET-TOP BOX CHANNEL GUIDE OVERLAY (60% width) ===
        val guideWidth = (resources.displayMetrics.widthPixels * 0.60f).toInt()
        guideOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.argb(242, 7, 13, 23),
                    Color.argb(228, 10, 19, 34),
                    Color.argb(190, 12, 24, 42)
                )
            )
            visibility = View.VISIBLE
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        headerRow.addView(makeTopPill("← Home") { finish() })
        val title = TextView(this).apply {
            text = "Live TV Guide"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), 0, 0, 0)
        }
        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(makeTopPill("↻ Reload") { loadPlaylist() })
        headerRow.addView(makeTopPill("✕ Hide") { hideGuide() })
        guideOverlay.addView(headerRow)

        // Category pills (clicking All / Marathi / Hindi etc. loads & auto-plays 1st channel!)
        val catScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(10))
        }
        categories.forEach { cat ->
            val label = if (cat == "Favorites") "★ Fav" else cat
            val btn = makeCatPill(label) {
                selectedCategory = cat
                updateCategoryUi()
                renderChannels()
                if (visibleChannels.isNotEmpty()) {
                    playChannel(0, keepGuideOpen = true)
                }
            }
            catButtons[cat] = btn
            catRow.addView(btn)
        }
        catScroll.addView(catRow)
        guideOverlay.addView(catScroll)

        tvStatus = TextView(this).apply {
            text = "चॅनेल्स लोड होत आहेत…"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(dp(2), 0, 0, dp(8))
        }
        guideOverlay.addView(tvStatus)

        val scroll = ScrollView(this)
        listLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listLayout)
        guideOverlay.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(
            guideOverlay,
            FrameLayout.LayoutParams(guideWidth, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START)
        )

        // === 3. BOTTOM SET-TOP BOX INFO STRIP ===
        infoStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(10), dp(16), dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(215, 7, 13, 23),
                    Color.argb(245, 5, 10, 18)
                )
            )
            visibility = View.GONE
        }

        tvPlayingNumber = TextView(this).apply {
            text = "01"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = dp(8).toFloat()
            }
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        val infoTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(10), 0)
        }
        tvPlayingTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        tvPlayingGroup = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        infoTexts.addView(tvPlayingTitle)
        infoTexts.addView(tvPlayingGroup)

        btnScaleMode = makeTopPill(scaleModeLabel(Prefs.getVideoResizeMode(this))) { cycleScaleMode() }
        btnPlayerFav = makeTopPill("☆ Fav") { toggleCurrentFavorite() }
        val btnGuide = makeTopPill("☰ List") { showGuide() }

        infoStrip.addView(tvPlayingNumber)
        infoStrip.addView(infoTexts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        infoStrip.addView(btnScaleMode)
        infoStrip.addView(btnPlayerFav)
        infoStrip.addView(btnGuide)

        root.addView(
            infoStrip,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        updateCategoryUi()
        return root
    }

    private fun loadPlaylist() {
        tvStatus.text = "चॅनेल्स लोड होत आहेत…"
        ioPool.execute {
            try {
                val localUri = Prefs.getM3uLocalUri(this)
                val text = if (localUri.isNotEmpty()) {
                    contentResolver.openInputStream(Uri.parse(localUri))
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                } else {
                    WeatherNewsHelper.httpGet(Prefs.getM3uUrl(this), 15_000)
                }
                val parsed = M3uParser.parse(text)
                runOnUiThread {
                    allChannels = parsed
                    if (selectedCategory == "Marathi" && parsed.none { it.tags.contains("Marathi") }) {
                        selectedCategory = "All"
                        updateCategoryUi()
                    }
                    renderChannels()
                    if (visibleChannels.isNotEmpty() && currentChannelUrl.isEmpty()) {
                        playChannel(0, keepGuideOpen = true)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "प्लेलिस्ट लोड झाली नाही (${e.message}). Settings मध्ये M3U लिंक तपासा."
                }
            }
        }
    }

    private fun updateCategoryUi() {
        catButtons.forEach { (cat, btn) ->
            val active = (cat == selectedCategory)
            btn.isSelected = active
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#CBD5E1"))
        }
    }

    private fun renderChannels() {
        listLayout.removeAllViews()
        val favs = Prefs.getFavoriteUrls(this)
        visibleChannels = when (selectedCategory) {
            "Favorites" -> allChannels.filter { favs.contains(it.url) }
            "All" -> allChannels
            else -> allChannels.filter { it.tags.contains(selectedCategory) }
        }
        tvStatus.text = "${selectedCategory}: ${visibleChannels.size} चॅनेल्स  •  OK दाबून प्ले करा • ★ ने Favorite जोडा"

        if (visibleChannels.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (selectedCategory == "Favorites") {
                    "अजून एकही Favorite चॅनेल नाही. Marathi किंवा Hindi मध्ये ★ बटण दाबून जोडा."
                } else {
                    "या कॅटेगरीमध्ये चॅनेल्स सापडले नाहीत."
                }
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 14f
                setPadding(dp(8), dp(20), dp(8), dp(20))
            }
            listLayout.addView(empty)
            return
        }

        visibleChannels.forEachIndexed { idx, ch ->
            val isPlaying = (ch.url == currentChannelUrl)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(4), dp(6), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
            }

            // Main focusable channel row with crisp Set-Top Box blue selection highlight
            val playArea = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeChannelRowDrawable(isPlaying)
                setPadding(dp(10), dp(9), dp(10), dp(9))
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    if (ch.url == currentChannelUrl && guideOverlay.visibility == View.VISIBLE) {
                        hideGuide()
                    } else {
                        playChannel(idx, keepGuideOpen = false)
                    }
                }
                setOnLongClickListener {
                    val added = Prefs.toggleFavorite(this@IptvActivity, ch.url)
                    Toast.makeText(
                        this@IptvActivity,
                        if (added) "★ ${ch.name} Favorites मध्ये जोडले" else "${ch.name} Favorites मधून काढले",
                        Toast.LENGTH_SHORT
                    ).show()
                    renderChannels()
                    true
                }
            }

            val tvNum = TextView(this).apply {
                text = String.format("%02d", idx + 1)
                setTextColor(if (isPlaying) Color.parseColor("#38BDF8") else Color.parseColor("#94A3B8"))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(34), LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            val nameCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), 0, dp(6), 0)
            }
            val tvName = TextView(this).apply {
                text = (if (isPlaying) "▶ " else "") + ch.name
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }
            val tvGroup = TextView(this).apply {
                text = ch.group
                setTextColor(if (isPlaying) Color.parseColor("#BAE6FD") else Color.parseColor("#94A3B8"))
                textSize = 10f
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }
            nameCol.addView(tvName)
            nameCol.addView(tvGroup)

            playArea.addView(tvNum)
            playArea.addView(nameCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            // Compact high-contrast dark-badge gold star Favorite button
            val isFav = favs.contains(ch.url)
            val favBtn = TextView(this).apply {
                text = if (isFav) "★" else "☆"
                setTextColor(if (isFav) Color.parseColor("#FACC15") else Color.parseColor("#CBD5E1"))
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = makeFavBadgeDrawable(isFav)
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    val added = Prefs.toggleFavorite(this@IptvActivity, ch.url)
                    text = if (added) "★" else "☆"
                    setTextColor(if (added) Color.parseColor("#FACC15") else Color.parseColor("#CBD5E1"))
                    background = makeFavBadgeDrawable(added)
                    if (ch.url == currentChannelUrl) updatePlayerFavButton(ch.url)
                    if (selectedCategory == "Favorites") renderChannels()
                }
            }

            row.addView(playArea, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            })
            row.addView(favBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
            listLayout.addView(row)
        }
    }

    @OptIn(UnstableApi::class)
    private fun playChannel(idx: Int, keepGuideOpen: Boolean) {
        if (idx !in visibleChannels.indices) return
        currentChannelIdx = idx
        val ch = visibleChannels[idx]
        currentChannelUrl = ch.url

        if (player == null) {
            player = ExoPlayer.Builder(this).build()
            playerView.player = player
        }
        playerView.resizeMode = toExoResizeMode(Prefs.getVideoResizeMode(this))
        btnScaleMode.text = scaleModeLabel(Prefs.getVideoResizeMode(this))

        tvPlayingNumber.text = String.format("%02d", idx + 1)
        tvPlayingTitle.text = ch.name
        tvPlayingGroup.text = "${selectedCategory} • ${ch.group}"
        updatePlayerFavButton(ch.url)

        player?.setMediaItem(MediaItem.fromUri(ch.url))
        player?.prepare()
        player?.playWhenReady = true

        if (keepGuideOpen) {
            renderChannels()
        } else {
            hideGuide()
            renderChannels()
        }
    }

    private fun showGuide() {
        guideOverlay.visibility = View.VISIBLE
        infoStrip.visibility = View.GONE
        OverlayWidgetService.setLauncherVisible(this, true)
    }

    private fun hideGuide() {
        guideOverlay.visibility = View.GONE
        infoStrip.visibility = View.VISIBLE
        OverlayWidgetService.setLauncherVisible(this, false)
        btnScaleMode.requestFocus()
    }

    private fun toggleInfoStrip() {
        infoStrip.visibility = if (infoStrip.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun stepChannel(delta: Int) {
        if (visibleChannels.isEmpty()) return
        val base = if (currentChannelIdx < 0) 0 else currentChannelIdx
        val next = (base + delta + visibleChannels.size) % visibleChannels.size
        playChannel(next, keepGuideOpen = (guideOverlay.visibility == View.VISIBLE))
    }

    private fun toggleCurrentFavorite() {
        val ch = visibleChannels.getOrNull(currentChannelIdx) ?: return
        Prefs.toggleFavorite(this, ch.url)
        updatePlayerFavButton(ch.url)
        renderChannels()
    }

    private fun updatePlayerFavButton(url: String) {
        val fav = Prefs.getFavoriteUrls(this).contains(url)
        btnPlayerFav.text = if (fav) "★ Fav" else "☆ Fav"
        btnPlayerFav.setTextColor(if (fav) Color.parseColor("#FACC15") else Color.WHITE)
    }

    @OptIn(UnstableApi::class)
    private fun cycleScaleMode() {
        val next = (Prefs.getVideoResizeMode(this) + 1) % 3
        Prefs.setVideoResizeMode(this, next)
        playerView.resizeMode = toExoResizeMode(next)
        btnScaleMode.text = scaleModeLabel(next)
    }

    @OptIn(UnstableApi::class)
    private fun toExoResizeMode(mode: Int): Int = when (mode) {
        Prefs.MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        Prefs.MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }

    private fun scaleModeLabel(mode: Int): String = when (mode) {
        Prefs.MODE_FIT -> "↔ Fit"
        Prefs.MODE_ZOOM -> "↔ Zoom"
        else -> "↔ Full"
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (guideOverlay.visibility != View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_BACK -> {
                    showGuide()
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> {
                    stepChannel(-1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    stepChannel(1)
                    return true
                }
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> {
                    cycleScaleMode()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    showGuide()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun makeChannelRowDrawable(isPlaying: Boolean): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor("#0EA5E9"))
                setStroke(dp(2), Color.WHITE)
                cornerRadius = dp(10).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable().apply {
                setColor(if (isPlaying) Color.parseColor("#CC0284C7") else Color.parseColor("#661E293B"))
                setStroke(dp(1), if (isPlaying) Color.parseColor("#38BDF8") else Color.parseColor("#334155"))
                cornerRadius = dp(10).toFloat()
            }
        )
    }

    private fun makeFavBadgeDrawable(isFav: Boolean): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor("#0EA5E9"))
                setStroke(dp(2), Color.parseColor("#FACC15"))
                cornerRadius = dp(10).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable().apply {
                setColor(if (isFav) Color.parseColor("#CC0F172A") else Color.parseColor("#880F172A"))
                setStroke(dp(1), if (isFav) Color.parseColor("#FACC15") else Color.parseColor("#475569"))
                cornerRadius = dp(10).toFloat()
            }
        )
    }

    private fun makeCatPill(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#CBD5E1"))
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#0EA5E9"))
                    setStroke(dp(2), Color.WHITE)
                    cornerRadius = dp(16).toFloat()
                }
            )
            addState(
                intArrayOf(android.R.attr.state_selected),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#0284C7"))
                    setStroke(dp(1), Color.parseColor("#38BDF8"))
                    cornerRadius = dp(16).toFloat()
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#881E293B"))
                    setStroke(dp(1), Color.parseColor("#475569"))
                    cornerRadius = dp(16).toFloat()
                }
            )
        }
        isFocusable = true
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
    }

    private fun makeTopPill(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(11), dp(6), dp(11), dp(6))
        background = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#0EA5E9"))
                    setStroke(dp(2), Color.WHITE)
                    cornerRadius = dp(14).toFloat()
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#AA0F172A"))
                    setStroke(dp(1), Color.parseColor("#475569"))
                    cornerRadius = dp(14).toFloat()
                }
            )
        }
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
