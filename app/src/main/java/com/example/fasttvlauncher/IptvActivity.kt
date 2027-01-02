package com.example.fasttvlauncher

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors

class IptvActivity : AppCompatActivity() {

    private val pool = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val localPrefs by lazy { getSharedPreferences("fast_tv_launcher_prefs", Context.MODE_PRIVATE) }

    private lateinit var playerView: PlayerView
    private lateinit var previewBorder: View
    private lateinit var spinner: ProgressBar
    private lateinit var osdBar: LinearLayout
    private lateinit var tvOsdNum: TextView
    private lateinit var tvOsdTitle: TextView
    private lateinit var tvOsdSub: TextView

    private lateinit var btnAv: TextView
    private lateinit var btnReloadOsd: TextView
    private lateinit var btnZoom: TextView
    private lateinit var btnFavOsd: TextView
    private lateinit var btnListOsd: TextView

    private lateinit var guideOverlay: FrameLayout
    private lateinit var catContainer: LinearLayout
    private lateinit var chContainer: LinearLayout
    private lateinit var tvGuideHeader: TextView

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null

    private var allChannels: List<ChannelItem> = emptyList()
    private var currentList: List<ChannelItem> = emptyList()
    private var currentChannel: ChannelItem? = null
    private var currentIndex = -1
    private var activeTab = "Fav"
    private var forcedInitialTab: String? = null
    private var focusChannelUrl: String? = null
    private var searchQuery: String = ""
    private var movingChannelUrl: String? = null

    private var previewRunnable: Runnable? = null

    private val hideOsdRunnable = Runnable {
        if (guideOverlay.visibility != View.VISIBLE) {
            osdBar.visibility = View.GONE
            playerView.requestFocus()
        }
    }

    private val tabs = listOf(
        "Fav" to "★ Fav",
        "All" to "All",
        "Custom" to "★ Custom",
        "Marathi" to "Marathi",
        "Hindi" to "Hindi",
        "Entertainment" to "Entertainment",
        "Movies" to "Movies",
        "News" to "News",
        "Sports" to "Sports",
        "Music" to "Music",
        "Info" to "Info"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        forcedInitialTab = intent?.getStringExtra("initial_tab")?.takeIf { it.isNotBlank() }

        setContentView(buildUi())
        initPlayer()
        loadPlaylist(showGuideWhenReady = true)
    }

    override fun onResume() {
        super.onResume()
        OverlayWidgetService.setLauncherVisible(this, false)
        player?.playWhenReady = true
    }

    override fun onPause() {
        player?.playWhenReady = false
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideOsdRunnable)
        previewRunnable?.let { handler.removeCallbacks(it) }
        player?.release()
        player = null
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        // Single PlayerView (resizes between Fullscreen and 16:9 Mini Preview)
        playerView = PlayerView(this).apply {
            useController = false
            isFocusable = true
            isFocusableInTouchMode = true
        }
        applyResizeMode()
        root.addView(playerView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Blue border box drawn around the Mini Preview when guide is open
        previewBorder = View(this).apply {
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.parseColor("#38BDF8"))
                cornerRadius = dp(8).toFloat()
            }
        }
        root.addView(previewBorder, FrameLayout.LayoutParams(0, 0))

        // Buffering spinner
        spinner = ProgressBar(this).apply { visibility = View.GONE }
        root.addView(spinner, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))

        // === BOTTOM HORIZONTAL OSD BAR ===
        osdBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#EC0B1424"))
                setStroke(dp(1), Color.parseColor("#475569"))
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
            descendantFocusability = LinearLayout.FOCUS_AFTER_DESCENDANTS
        }

        tvOsdNum = TextView(this).apply {
            text = "01"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor("#2563EB"))
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        osdBar.addView(tvOsdNum, LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(12)
        })

        val infoCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tvOsdTitle = TextView(this).apply {
            text = "Live TV"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        tvOsdSub = TextView(this).apply {
            text = "Live • Ready"
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        infoCol.addView(tvOsdTitle)
        infoCol.addView(tvOsdSub)
        osdBar.addView(infoCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(14)
        })

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnAv = makeOsdButton("♪ A/V") {
            resetOsdTimer()
            showAudioVideoDialog()
        }
        btnReloadOsd = makeOsdButton("↻ Reload") {
            resetOsdTimer()
            currentChannel?.let { playChannel(it, showOsdAfter = true) }
        }
        btnZoom = makeOsdButton("↔ Full") {
            resetOsdTimer()
            val next = (Prefs.getVideoResizeMode(this) + 1) % 3
            Prefs.setVideoResizeMode(this, next)
            applyResizeMode()
            updateZoomLabel()
        }
        btnFavOsd = makeOsdButton("★ Fav") {
            resetOsdTimer()
            currentChannel?.let { ch ->
                val added = Prefs.toggleFavorite(this, ch.url)
                Toast.makeText(
                    this,
                    if (added) "★ ${ch.name} added to Favorites" else "${ch.name} removed from Favorites",
                    Toast.LENGTH_SHORT
                ).show()
                updateFavButtonLabel()
                if (activeTab == "Fav") renderChannels()
            }
        }
        btnListOsd = makeOsdButton("≡ List") {
            openGuide()
        }

        val osdButtons = listOf(btnAv, btnReloadOsd, btnZoom, btnFavOsd, btnListOsd)
        osdButtons.forEachIndexed { idx, btn ->
            btn.id = View.generateViewId()
            btnRow.addView(btn)
            if (idx < osdButtons.lastIndex) {
                btn.layoutParams = (btn.layoutParams as LinearLayout.LayoutParams).apply {
                    marginEnd = dp(8)
                }
            }
        }
        for (i in osdButtons.indices) {
            osdButtons[i].nextFocusLeftId = osdButtons[if (i == 0) osdButtons.lastIndex else i - 1].id
            osdButtons[i].nextFocusRightId = osdButtons[if (i == osdButtons.lastIndex) 0 else i + 1].id
        }

        osdBar.addView(btnRow)
        val osdLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            setMargins(dp(20), 0, dp(20), dp(18))
        }
        root.addView(osdBar, osdLp)

        // === COMPACT 2-COLUMN LIVE TV GUIDE (leaves right side clear for 16:9 Mini Preview) ===
        guideOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#B3050A14"))
            visibility = View.GONE
            isClickable = true
        }

        val guideCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#F00B1424"))
                setStroke(dp(1), Color.parseColor("#334155"))
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        // Left vertical slim category box
        val catScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#CC111C30"))
                setStroke(dp(1), Color.parseColor("#334155"))
            }
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        catContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        catScroll.addView(catContainer)
        guideCard.addView(catScroll, LinearLayout.LayoutParams(dp(136), LinearLayout.LayoutParams.MATCH_PARENT).apply {
            marginEnd = dp(8)
        })

        // Middle compact channel list box (reduced width for Mini Preview)
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#CC111C30"))
                setStroke(dp(1), Color.parseColor("#334155"))
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, 0, dp(6))
        }
        tvGuideHeader = TextView(this).apply {
            text = "Loading channels..."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        headerRow.addView(tvGuideHeader, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        headerRow.addView(makeSmallHeaderBtn("🔍 Search") { showSearchDialog() })
        rightCol.addView(headerRow)

        val chScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        chContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chScroll.addView(chContainer)
        rightCol.addView(chScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        guideCard.addView(rightCol, LinearLayout.LayoutParams(dp(320), LinearLayout.LayoutParams.MATCH_PARENT))

        val guideLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            dp(470),
            Gravity.START or Gravity.CENTER_VERTICAL
        ).apply {
            marginStart = dp(20)
        }
        guideOverlay.addView(guideCard, guideLp)
        // Put guideOverlay UNDER playerView? No — keep PlayerView resized on the right side by bringing it to front when previewing
        root.addView(guideOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        updateZoomLabel()
        return root
    }

    private fun setMiniPreviewMode(enabled: Boolean) {
        if (enabled) {
            val w = dp(352) // 16:9 width
            val h = dp(198) // 16:9 height
            val lp = FrameLayout.LayoutParams(w, h, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = dp(24)
            }
            playerView.layoutParams = lp
            previewBorder.layoutParams = FrameLayout.LayoutParams(w + dp(6), h + dp(6), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = dp(21)
            }
            previewBorder.visibility = View.VISIBLE
            playerView.bringToFront()
            previewBorder.bringToFront()
            spinner.bringToFront()
        } else {
            previewRunnable?.let { handler.removeCallbacks(it) }
            previewBorder.visibility = View.GONE
            playerView.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            applyResizeMode()
            guideOverlay.bringToFront()
            osdBar.bringToFront()
            spinner.bringToFront()
        }
    }

    private fun schedulePreview(ch: ChannelItem) {
        previewRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            if (guideOverlay.visibility == View.VISIBLE && currentChannel?.url != ch.url) {
                playChannel(ch, showOsdAfter = false)
            }
        }
        previewRunnable = r
        handler.postDelayed(r, 600L)
    }

    private fun initPlayer() {
        trackSelector = DefaultTrackSelector(this)
        player = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector!!)
            .build().also { exo ->
                playerView.player = exo
                exo.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        spinner.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                        if (state == Player.STATE_READY) {
                            currentChannel?.let {
                                tvOsdSub.text = "Live • ${it.group.ifBlank { "TV" }} • Playing"
                            }
                        }
                    }
                })
            }
    }

    private fun applyResizeMode() {
        playerView.resizeMode = when (Prefs.getVideoResizeMode(this)) {
            Prefs.MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            Prefs.MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
    }

    private fun updateZoomLabel() {
        btnZoom.text = when (Prefs.getVideoResizeMode(this)) {
            Prefs.MODE_FIT -> "↔ Fit"
            Prefs.MODE_ZOOM -> "↔ Zoom"
            else -> "↔ Full"
        }
    }

    private fun updateFavButtonLabel() {
        val ch = currentChannel
        val isFav = ch != null && Prefs.getFavoriteUrls(this).contains(ch.url)
        btnFavOsd.text = if (isFav) "★ Saved" else "☆ Fav"
    }

    private fun loadPlaylist(showGuideWhenReady: Boolean) {
        spinner.visibility = View.VISIBLE
        pool.execute {
            val builtInContent = try {
                WeatherNewsHelper.httpGet(Prefs.getM3uUrl(this), 15_000)
            } catch (_: Exception) {
                ""
            }
            val customContent = try {
                val localUri = Prefs.getM3uLocalUri(this)
                val customUrl = Prefs.getCustomM3uUrl(this)
                when {
                    localUri.isNotEmpty() ->
                        contentResolver.openInputStream(Uri.parse(localUri))?.bufferedReader()?.readText().orEmpty()
                    customUrl.isNotEmpty() ->
                        WeatherNewsHelper.httpGet(customUrl, 15_000)
                    else -> ""
                }
            } catch (_: Exception) {
                ""
            }

            val builtInList = if (builtInContent.isNotBlank()) M3uParser.parse(builtInContent, isCustom = false) else emptyList()
            val customList = if (customContent.isNotBlank()) M3uParser.parse(customContent, isCustom = true) else emptyList()
            val seen = HashSet<String>()
            val merged = mutableListOf<ChannelItem>()
            builtInList.forEach { if (seen.add(it.url)) merged.add(it) }
            customList.forEach { if (seen.add(it.url)) merged.add(it) }

            runOnUiThread {
                spinner.visibility = View.GONE
                allChannels = applyCustomOrder(merged)

                activeTab = when {
                    forcedInitialTab != null -> forcedInitialTab!!
                    Prefs.getFavoriteUrls(this).isNotEmpty() -> "Fav"
                    else -> "Marathi"
                }

                renderCategories()
                renderChannels()
                if (showGuideWhenReady) openGuide()

                if (allChannels.isEmpty()) {
                    Toast.makeText(this, "Failed to load channel list", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun getChannelOrder(): List<String> =
        localPrefs.getString("channel_custom_order", "")
            ?.split("||")
            ?.filter { it.isNotBlank() }
            ?: emptyList()

    private fun setChannelOrder(urls: List<String>) {
        localPrefs.edit().putString("channel_custom_order", urls.joinToString("||")).apply()
    }

    private fun applyCustomOrder(list: List<ChannelItem>): List<ChannelItem> {
        val order = getChannelOrder()
        if (order.isEmpty()) return list
        val pos = order.withIndex().associate { it.value to it.index }
        return list.sortedWith(compareBy<ChannelItem>({ pos[it.url] ?: Int.MAX_VALUE }))
    }

    private fun filterByTab(tab: String): List<ChannelItem> {
        val favs = Prefs.getFavoriteUrls(this)
        val added = Prefs.getCategoryAddedUrls(this, tab)
        val removed = Prefs.getCategoryRemovedUrls(this, tab)
        val base = when (tab) {
            "Fav" -> allChannels.filter { favs.contains(it.url) }
            "All" -> allChannels
            "Custom" -> allChannels.filter { it.isCustom }
            else -> allChannels.filter { ch ->
                if (removed.contains(ch.url)) return@filter false
                if (added.contains(ch.url)) return@filter true
                ch.tags.any { t -> t.equals(tab, ignoreCase = true) } ||
                    ch.group.contains(tab, ignoreCase = true) ||
                    ch.name.contains(tab, ignoreCase = true)
            }
        }
        return if (searchQuery.isBlank()) base else base.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.group.contains(searchQuery, ignoreCase = true)
        }
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "Enter channel name (e.g. ABP, Zee, Sony)..."
            setText(searchQuery)
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("🔍 Search Channel")
            .setView(input)
            .setPositiveButton("Search") { _, _ ->
                searchQuery = input.text?.toString()?.trim().orEmpty()
                if (searchQuery.isNotBlank() && activeTab == "Fav") {
                    activeTab = "All"
                }
                renderCategories()
                renderChannels()
            }
            .setNeutralButton("Clear") { _, _ ->
                searchQuery = ""
                renderChannels()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renderCategories() {
        catContainer.removeAllViews()
        tabs.forEach { (key, label) ->
            val selected = key == activeTab
            val btn = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = makeCategorySelector(selected)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                isFocusable = true
                isClickable = true
                setOnClickListener {
                    if (movingChannelUrl != null) finishChannelMove()
                    activeTab = key
                    searchQuery = ""
                    renderCategories()
                    renderChannels()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
            }
            catContainer.addView(btn)
        }

        val divider = View(this).apply { setBackgroundColor(Color.parseColor("#334155")) }
        catContainer.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(4)
            bottomMargin = dp(6)
        })

        catContainer.addView(makeSideAction("↻ Reload") { loadPlaylist(showGuideWhenReady = true) })
        catContainer.addView(makeSideAction("← Home") { finish() })
    }

    private fun renderChannels() {
        chContainer.removeAllViews()
        val favs = Prefs.getFavoriteUrls(this)
        currentList = filterByTab(activeTab)

        if (movingChannelUrl != null) {
            tvGuideHeader.text = "✥ MOVE MODE: ↑ ↓ to move • OK to save"
            tvGuideHeader.setTextColor(Color.parseColor("#60A5FA"))
        } else {
            val qTag = if (searchQuery.isNotBlank()) " • \"$searchQuery\"" else ""
            tvGuideHeader.text = "$activeTab (${currentList.size})$qTag"
            tvGuideHeader.setTextColor(Color.parseColor("#CBD5E1"))
        }

        if (currentList.isEmpty()) {
            chContainer.addView(TextView(this).apply {
                text = when {
                    searchQuery.isNotBlank() -> "\"$searchQuery\" not found.\nClear Search to view all."
                    activeTab == "Fav" -> "No Favorites yet.\nLong-press OK on a channel to add ★ Fav."
                    else -> "No channels in this category."
                }
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
                setPadding(dp(10), dp(20), dp(10), dp(20))
            })
            return
        }

        var viewToFocus: View? = null

        currentList.forEachIndexed { idx, ch ->
            val isFav = favs.contains(ch.url)
            val isPlaying = currentChannel?.url == ch.url
            val isMovingThis = ch.url == movingChannelUrl

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeChannelSelector(isPlaying, isMovingThis, ch.isCustom)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                isFocusable = true
                isClickable = true
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus && movingChannelUrl == null) {
                        schedulePreview(ch)
                    }
                }
                setOnClickListener {
                    if (movingChannelUrl != null) {
                        finishChannelMove()
                    } else {
                        currentIndex = idx
                        playChannel(ch, showOsdAfter = true)
                        closeGuide()
                    }
                }
                setOnLongClickListener {
                    if (movingChannelUrl == null) {
                        showChannelActionDialog(ch)
                    }
                    true
                }
                setOnKeyListener { _, keyCode, event ->
                    if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                    if (movingChannelUrl != null && movingChannelUrl == ch.url) {
                        when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                moveChannelInList(ch, -1, keepLocked = true)
                                return@setOnKeyListener true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                moveChannelInList(ch, +1, keepLocked = true)
                                return@setOnKeyListener true
                            }
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                                finishChannelMove()
                                return@setOnKeyListener true
                            }
                        }
                    }
                    false
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
            }

            val num = TextView(this).apply {
                text = "%02d".format(idx + 1)
                setTextColor(Color.parseColor("#93C5FD"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, dp(8), 0)
            }
            row.addView(num)

            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val nameTv = TextView(this).apply {
                text = when {
                    isMovingThis -> "✥ ${ch.name}"
                    isPlaying -> "▶ ${ch.name}"
                    else -> ch.name
                }
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val grpTv = TextView(this).apply {
                text = if (isMovingThis) "↑ ↓ to move • OK to save" else ch.group.ifBlank { activeTab }
                setTextColor(Color.parseColor(if (isMovingThis) "#BFDBFE" else "#94A3B8"))
                textSize = 10f
                maxLines = 1
            }
            col.addView(nameTv)
            col.addView(grpTv)
            row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val star = TextView(this).apply {
                text = if (isFav) "★" else "☆"
                setTextColor(if (isFav) Color.parseColor("#FACC15") else Color.parseColor("#64748B"))
                textSize = 15f
                setPadding(dp(6), 0, dp(2), 0)
            }
            row.addView(star)

            chContainer.addView(row)
            if (isMovingThis || focusChannelUrl == ch.url || (focusChannelUrl == null && isPlaying)) {
                viewToFocus = row
            }
        }

        if (viewToFocus != null) {
            val v = viewToFocus
            chContainer.post { v?.requestFocus() }
        }
    }

    private fun showChannelActionDialog(ch: ChannelItem) {
        val isFav = Prefs.getFavoriteUrls(this).contains(ch.url)
        val items = arrayOf(
            "✥ Move Channel (Up/Down to target)",
            if (isFav) "☆ Remove from Favorites" else "★ Add to Favorites",
            "⊞ Category Add / Remove (Saved in All)"
        )
        AlertDialog.Builder(this)
            .setTitle(ch.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        if (searchQuery.isNotBlank()) {
                            Toast.makeText(this, "Clear Search before moving channels", Toast.LENGTH_SHORT).show()
                        } else {
                            movingChannelUrl = ch.url
                            focusChannelUrl = ch.url
                            renderChannels()
                        }
                    }
                    1 -> {
                        Prefs.toggleFavorite(this, ch.url)
                        focusChannelUrl = ch.url
                        updateFavButtonLabel()
                        renderChannels()
                    }
                    2 -> showCategoryManageDialog(ch)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCategoryManageDialog(ch: ChannelItem) {
        val editableCats = arrayOf("Marathi", "Hindi", "Entertainment", "Movies", "News", "Sports", "Music", "Info")
        val checked = BooleanArray(editableCats.size) { i ->
            val cat = editableCats[i]
            val added = Prefs.getCategoryAddedUrls(this, cat).contains(ch.url)
            val removed = Prefs.getCategoryRemovedUrls(this, cat).contains(ch.url)
            (ch.tags.contains(cat) || added) && !removed
        }
        AlertDialog.Builder(this)
            .setTitle("Select Categories: ${ch.name}")
            .setMultiChoiceItems(editableCats, checked) { _, which, isChecked ->
                val cat = editableCats[which]
                if (isChecked) {
                    Prefs.addChannelToCategory(this, cat, ch.url)
                } else {
                    Prefs.removeChannelFromCategory(this, cat, ch.url)
                }
            }
            .setPositiveButton("Save") { _, _ ->
                focusChannelUrl = ch.url
                renderChannels()
                Toast.makeText(this, "Categories updated (Saved in All)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun moveChannelInList(ch: ChannelItem, direction: Int, keepLocked: Boolean) {
        val idxInView = currentList.indexOfFirst { it.url == ch.url }
        val targetInView = idxInView + direction
        if (idxInView < 0 || targetInView < 0 || targetInView >= currentList.size) return

        val neighbor = currentList[targetInView]
        val mutableAll = allChannels.toMutableList()
        val a = mutableAll.indexOfFirst { it.url == ch.url }
        val b = mutableAll.indexOfFirst { it.url == neighbor.url }
        if (a < 0 || b < 0) return

        val tmp = mutableAll[a]
        mutableAll[a] = mutableAll[b]
        mutableAll[b] = tmp
        allChannels = mutableAll
        focusChannelUrl = ch.url
        if (keepLocked) movingChannelUrl = ch.url
        renderChannels()
    }

    private fun finishChannelMove() {
        val url = movingChannelUrl
        movingChannelUrl = null
        setChannelOrder(allChannels.map { it.url })
        focusChannelUrl = url
        Toast.makeText(this, "Channel order saved!", Toast.LENGTH_SHORT).show()
        renderChannels()
    }

    private fun playChannel(ch: ChannelItem, showOsdAfter: Boolean) {
        currentChannel = ch
        val idx = currentList.indexOfFirst { it.url == ch.url }
        if (idx >= 0) currentIndex = idx
        tvOsdNum.text = "%02d".format((if (currentIndex >= 0) currentIndex else 0) + 1)
        tvOsdTitle.text = ch.name
        tvOsdSub.text = "Live • ${ch.group.ifBlank { activeTab }} • Loading..."
        updateFavButtonLabel()

        player?.apply {
            setMediaItem(MediaItem.fromUri(ch.url))
            prepare()
            playWhenReady = true
        }
        if (showOsdAfter) showOsd(focusFirstButton = true)
    }

    private fun showOsd(focusFirstButton: Boolean) {
        osdBar.visibility = View.VISIBLE
        if (focusFirstButton) osdBar.post { btnAv.requestFocus() }
        resetOsdTimer()
    }

    private fun resetOsdTimer() {
        handler.removeCallbacks(hideOsdRunnable)
        handler.postDelayed(hideOsdRunnable, 5_500L)
    }

    private fun openGuide() {
        handler.removeCallbacks(hideOsdRunnable)
        osdBar.visibility = View.GONE
        guideOverlay.visibility = View.VISIBLE
        setMiniPreviewMode(true)
        renderCategories()
        renderChannels()
        chContainer.post {
            if (chContainer.childCount > 0) {
                chContainer.getChildAt(0).requestFocus()
            } else if (catContainer.childCount > 0) {
                catContainer.getChildAt(0).requestFocus()
            }
        }
    }

    private fun closeGuide() {
        if (movingChannelUrl != null) finishChannelMove()
        guideOverlay.visibility = View.GONE
        setMiniPreviewMode(false)
        if (osdBar.visibility == View.VISIBLE) {
            osdBar.post { btnAv.requestFocus() }
            resetOsdTimer()
        } else {
            playerView.requestFocus()
        }
    }

    private fun stepChannel(delta: Int) {
        if (currentList.isEmpty()) return
        val base = if (currentIndex >= 0) currentIndex else 0
        val nextIdx = (base + delta + currentList.size) % currentList.size
        currentIndex = nextIdx
        playChannel(currentList[nextIdx], showOsdAfter = true)
    }

    private fun showAudioVideoDialog() {
        val exo = player ?: return
        val ts = trackSelector ?: return
        val groups = exo.currentTracks.groups

        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("Audio: Auto (Default)" to {
            ts.parameters = ts.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
        })
        options.add("Video: Auto Quality" to {
            ts.parameters = ts.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
        })

        for (g in groups) {
            when (g.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until g.length) {
                        val fmt = g.getTrackFormat(i)
                        val lang = fmt.language?.uppercase() ?: "Track ${i + 1}"
                        val label = fmt.label?.takeIf { it.isNotBlank() } ?: lang
                        val mark = if (g.isTrackSelected(i)) " ✓" else ""
                        options.add("♪ Audio: $label$mark" to {
                            ts.parameters = ts.buildUponParameters()
                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, listOf(i)))
                                .build()
                            Toast.makeText(this, "Audio: $label", Toast.LENGTH_SHORT).show()
                        })
                    }
                }
                C.TRACK_TYPE_VIDEO -> {
                    for (i in 0 until g.length) {
                        val fmt = g.getTrackFormat(i)
                        if (fmt.height <= 0) continue
                        val label = "${fmt.height}p"
                        val mark = if (g.isTrackSelected(i)) " ✓" else ""
                        options.add("▣ Video: $label$mark" to {
                            ts.parameters = ts.buildUponParameters()
                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, listOf(i)))
                                .build()
                            Toast.makeText(this, "Video: $label", Toast.LENGTH_SHORT).show()
                        })
                    }
                }
            }
        }

        val labels = options.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Audio / Video Track")
            .setItems(labels) { _, which ->
                options[which].second.invoke()
                resetOsdTimer()
            }
            .setNegativeButton("Close") { _, _ -> resetOsdTimer() }
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (guideOverlay.visibility == View.VISIBLE) {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (movingChannelUrl != null) {
                        finishChannelMove()
                    } else if (currentChannel != null) {
                        closeGuide()
                    } else {
                        finish()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            val osdVisible = osdBar.visibility == View.VISIBLE
            when (event.keyCode) {
                // CH+ goes forward (3, 4, 5) | CH- goes back (5, 4, 3)
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    stepChannel(+1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    stepChannel(-1)
                    return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    if (osdVisible) openGuide() else showOsd(focusFirstButton = true)
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (osdVisible) {
                        handler.removeCallbacks(hideOsdRunnable)
                        osdBar.visibility = View.GONE
                        playerView.requestFocus()
                    } else {
                        openGuide()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (!osdVisible) {
                        showOsd(focusFirstButton = true)
                        return true
                    }
                    resetOsdTimer()
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!osdVisible) {
                        showOsd(focusFirstButton = true)
                        return true
                    }
                    resetOsdTimer()
                    return super.dispatchKeyEvent(event)
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    stepChannel(+1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!osdVisible) showOsd(focusFirstButton = true) else stepChannel(-1)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun makeOsdButton(label: String, onClick: () -> Unit): TextView {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#2563EB"))
            setStroke(dp(2), Color.parseColor("#BFDBFE"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#CC1E293B"))
            setStroke(dp(1), Color.parseColor("#475569"))
        }
        val sel = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = sel
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isFocusable = true
            isClickable = true
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.08f else 1f).scaleY(if (hasFocus) 1.08f else 1f).setDuration(100).start()
                if (hasFocus) resetOsdTimer()
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun makeSmallHeaderBtn(label: String, onClick: () -> Unit): TextView {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#2563EB"))
            setStroke(dp(2), Color.parseColor("#BFDBFE"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#1E293B"))
            setStroke(dp(1), Color.parseColor("#475569"))
        }
        val sel = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            background = sel
            setPadding(dp(10), dp(5), dp(10), dp(5))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    private fun makeCategorySelector(selected: Boolean): StateListDrawable {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#2563EB"))
            setStroke(dp(2), Color.parseColor("#BFDBFE"))
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor(if (selected) "#1D4ED8" else "#1E293B"))
            setStroke(dp(1), Color.parseColor(if (selected) "#60A5FA" else "#334155"))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun makeChannelSelector(isPlaying: Boolean, isMoving: Boolean, isCustom: Boolean = false): StateListDrawable {
        val focused = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(
                Color.parseColor(
                    when {
                        isMoving -> "#1D4ED8"
                        isCustom -> "#B45309"
                        else -> "#2563EB"
                    }
                )
            )
            setStroke(
                dp(2),
                Color.parseColor(
                    when {
                        isMoving -> "#FACC15"
                        isCustom -> "#FDE047"
                        else -> "#BFDBFE"
                    }
                )
            )
        }
        val normal = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(
                Color.parseColor(
                    when {
                        isMoving -> "#1D4ED8"
                        isPlaying -> "#172554"
                        isCustom -> "#422F0A"
                        else -> "#1E293B"
                    }
                )
            )
            setStroke(
                dp(1),
                Color.parseColor(
                    when {
                        isMoving -> "#FACC15"
                        isPlaying -> "#60A5FA"
                        isCustom -> "#F59E0B"
                        else -> "#334155"
                    }
                )
            )
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun makeSideAction(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        background = makeCategorySelector(false)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        isFocusable = true
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
