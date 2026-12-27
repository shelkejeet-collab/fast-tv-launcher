package com.example.fasttvlauncher

import android.content.Intent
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.Locale
import java.util.concurrent.Executors

class IptvActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var guideOverlay: LinearLayout
    private lateinit var sidebarCol: LinearLayout
    private lateinit var channelCol: LinearLayout
    private lateinit var tvStatus: TextView

    // Bottom OSD Bar
    private lateinit var osdBar: LinearLayout
    private lateinit var tvOsdNum: TextView
    private lateinit var tvOsdTitle: TextView
    private lateinit var tvOsdSub: TextView
    private lateinit var btnOsdZoom: TextView
    private lateinit var btnOsdFav: TextView

    private val pool = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val osdAutoHide = Runnable {
        if (guideOverlay.visibility != View.VISIBLE) {
            osdBar.visibility = View.GONE
        }
    }

    private var allChannels: MutableList<ChannelItem> = mutableListOf()
    private var visibleChannels: List<ChannelItem> = emptyList()
    private var currentChannel: ChannelItem? = null
    private var activeTab = "Marathi"

    private val tabs = listOf("Fav", "All", "Marathi", "Hindi", "News", "Entertainment", "Sports", "Movies")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        initPlayer()
        loadPlaylist(autoPlayFirst = true)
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
        handler.removeCallbacks(osdAutoHide)
        player?.release()
        player = null
        pool.shutdown()
        super.onDestroy()
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
        }

        // Full-screen ExoPlayer
        playerView = PlayerView(this).apply {
            useController = false
            keepScreenOn = true
            isFocusable = true
            isClickable = true
            setOnClickListener {
                if (guideOverlay.visibility == View.VISIBLE) {
                    hideGuide()
                } else {
                    showOsd(autoHide = true)
                }
            }
        }
        root.addView(
            playerView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        // Status overlay when loading/error
        tvStatus = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0F172A"))
                cornerRadius = dp(10).toFloat()
            }
            text = "चॅनेल लोड होत आहेत…"
            visibility = View.GONE
        }
        root.addView(
            tvStatus,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )

        // === COMPACT 2-COLUMN LEFT GUIDE OVERLAY (TiviMate / Sketch Style!) ===
        guideOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            visibility = View.GONE
        }

        // Column 1: Slim Vertical Sidebar Box (Fav / All / Marathi / Hindi / Categories / Reload / Home)
        val sidebarWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EC0D1729"))
                setStroke(dp(1), Color.parseColor("#334155"))
                cornerRadius = dp(12).toFloat()
            }
        }
        val sideScroll = ScrollView(this)
        sidebarCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        sideScroll.addView(sidebarCol)
        sidebarWrap.addView(sideScroll, LinearLayout.LayoutParams(dp(116), LinearLayout.LayoutParams.MATCH_PARENT))
        guideOverlay.addView(
            sidebarWrap,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT)
                .apply { marginEnd = dp(8) }
        )

        // Column 2: Compact Channel List Box
        val chanWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60F1C33"))
                setStroke(dp(1), Color.parseColor("#334155"))
                cornerRadius = dp(12).toFloat()
            }
        }
        val listHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        val hdrTitle = TextView(this).apply {
            text = "Live TV Channels"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        val hdrClose = makeTinyBtn("✕") { hideGuide() }
        listHdr.addView(hdrTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        listHdr.addView(hdrClose)
        chanWrap.addView(listHdr)

        val chanHint = TextView(this).apply {
            text = "OK: प्ले • लाँग-प्रेस: Move ↑/↓ / ★"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10f
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        chanWrap.addView(chanHint)

        val chanScroll = ScrollView(this)
        channelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        chanScroll.addView(channelCol)
        chanWrap.addView(chanScroll, LinearLayout.LayoutParams(dp(278), 0, 1f))

        guideOverlay.addView(
            chanWrap,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )

        root.addView(
            guideOverlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START)
        )

        // === BOTTOM OSD BAR (Auto-hides after 5.5s!) ===
        osdBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60B1324"))
                setStroke(dp(1), Color.parseColor("#334155"))
                cornerRadius = dp(12).toFloat()
            }
            visibility = View.GONE
        }

        tvOsdNum = TextView(this).apply {
            text = "01"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = dp(8).toFloat()
            }
        }
        val osdInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(10), 0)
        }
        tvOsdTitle = TextView(this).apply {
            text = "Live TV"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        tvOsdSub = TextView(this).apply {
            text = "Live Broadcast"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        osdInfo.addView(tvOsdTitle)
        osdInfo.addView(tvOsdSub)

        val btnOsdAv = makeOsdPill("♪ A/V") {
            showAudioVideoDialog()
            scheduleOsdHide()
        }
        val btnOsdReload = makeOsdPill("↻") {
            reloadCurrentChannel()
            scheduleOsdHide()
        }
        btnOsdZoom = makeOsdPill("↔ Zoom") {
            cycleZoomMode()
            scheduleOsdHide()
        }
        btnOsdFav = makeOsdPill("☆ Fav") {
            currentChannel?.let { ch ->
                val added = Prefs.toggleFavorite(this, ch.url)
                Toast.makeText(this, if (added) "★ Favorite मध्ये जोडले" else "Favorite मधून काढले", Toast.LENGTH_SHORT).show()
                updateOsdFavLabel()
                renderChannels()
            }
            scheduleOsdHide()
        }
        val btnOsdSettings = makeOsdPill("⚙") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val btnOsdList = makeOsdPill("☰ List") {
            showGuide()
        }

        osdBar.addView(tvOsdNum)
        osdBar.addView(osdInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        osdBar.addView(btnOsdAv)
        osdBar.addView(btnOsdReload)
        osdBar.addView(btnOsdZoom)
        osdBar.addView(btnOsdFav)
        osdBar.addView(btnOsdSettings)
        osdBar.addView(btnOsdList)

        root.addView(
            osdBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
                .apply { setMargins(dp(18), 0, dp(18), dp(14)) }
        )

        return root
    }

    private fun initPlayer() {
        player = ExoPlayer.Builder(this).build().also { p ->
            playerView.player = p
            applyResizeMode(Prefs.getVideoResizeMode(this))
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    runOnUiThread {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> {
                                tvStatus.text = "लोड होत आहे…"
                                tvStatus.visibility = View.VISIBLE
                            }
                            Player.STATE_READY -> {
                                tvStatus.visibility = View.GONE
                            }
                            else -> {}
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    runOnUiThread {
                        tvStatus.text = "स्ट्रीम उपलब्ध नाही — ↻ Reload किंवा दुसरे चॅनेल निवडा"
                        tvStatus.visibility = View.VISIBLE
                    }
                }
            })
        }
    }

    private fun loadPlaylist(autoPlayFirst: Boolean) {
        tvStatus.text = "M3U यादी लोड होत आहे…"
        tvStatus.visibility = View.VISIBLE
        pool.execute {
            val content = try {
                val localUri = Prefs.getM3uLocalUri(this)
                if (localUri.isNotBlank()) {
                    contentResolver.openInputStream(Uri.parse(localUri))?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                } else {
                    WeatherNewsHelper.httpGet(Prefs.getM3uUrl(this), 15_000)
                }
            } catch (_: Exception) {
                ""
            }
            val parsed = if (content.isNotBlank()) M3uParser.parse(content) else emptyList()
            val savedOrder = Prefs.getChannelOrder(this)
            val sorted = parsed.sortedWith(compareBy<ChannelItem> {
                val idx = savedOrder.indexOf(it.url)
                if (idx >= 0) idx else Int.MAX_VALUE
            })
            runOnUiThread {
                allChannels = sorted.toMutableList()
                tvStatus.visibility = View.GONE
                if (allChannels.isEmpty()) {
                    tvStatus.text = "चॅनेल सापडले नाहीत — Settings मधून M3U तपासा"
                    tvStatus.visibility = View.VISIBLE
                }
                renderSidebar()
                applyTab(activeTab, autoPlay = autoPlayFirst)
                if (currentChannel == null) showGuide()
            }
        }
    }

    private fun renderSidebar() {
        sidebarCol.removeAllViews()
        tabs.forEach { tab ->
            val label = if (tab == "Fav") "★ Fav" else tab
            val isSelected = tab == activeTab
            val btn = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 11f
                typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isClickable = true
                setPadding(dp(10), dp(8), dp(8), dp(8))
                background = makeSidebarDrawable(isSelected)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
                setOnClickListener {
                    activeTab = tab
                    renderSidebar()
                    applyTab(tab, autoPlay = true)
                }
            }
            sidebarCol.addView(btn)
        }

        // Divider
        sidebarCol.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#334155"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                .apply { topMargin = dp(6); bottomMargin = dp(6) }
        })

        // Reload & Home inside sidebar sub-box!
        sidebarCol.addView(makeSidebarAction("↻ Reload") { loadPlaylist(autoPlayFirst = false) })
        sidebarCol.addView(makeSidebarAction("← Home") { finish() })
    }

    private fun makeSidebarAction(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#CBD5E1"))
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        isFocusable = true
        isClickable = true
        setPadding(dp(10), dp(8), dp(8), dp(8))
        background = makeSidebarDrawable(false)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) }
        setOnClickListener { onClick() }
    }

    private fun applyTab(tab: String, autoPlay: Boolean) {
        val favs = Prefs.getFavoriteUrls(this)
        visibleChannels = when (tab) {
            "Fav" -> allChannels.filter { it.url in favs }
            "All" -> allChannels
            else -> allChannels.filter { tab in it.tags }
        }
        renderChannels()
        if (autoPlay && visibleChannels.isNotEmpty()) {
            playChannel(visibleChannels.first(), hideMenu = false)
        }
    }

    private fun renderChannels() {
        channelCol.removeAllViews()
        val favs = Prefs.getFavoriteUrls(this)

        if (visibleChannels.isEmpty()) {
            channelCol.addView(TextView(this).apply {
                text = "या विभागात चॅनेल्स नाहीत"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
                setPadding(dp(8), dp(16), dp(8), dp(16))
            })
            return
        }

        visibleChannels.forEachIndexed { idx, ch ->
            val isFav = ch.url in favs
            val isPlaying = currentChannel?.url == ch.url
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isClickable = true
                isLongClickable = true
                setPadding(dp(8), dp(7), dp(6), dp(7))
                background = makeChannelRowDrawable(isPlaying)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
                setOnClickListener { playChannel(ch, hideMenu = true) }
                setOnLongClickListener {
                    showChannelMoveDialog(ch)
                    true
                }
            }

            val num = TextView(this).apply {
                text = String.format(Locale.ENGLISH, "%02d", idx + 1)
                setTextColor(Color.parseColor("#7DD3FC"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, dp(8), 0)
            }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            val nameTv = TextView(this).apply {
                text = if (isPlaying) "▶ ${ch.name}" else ch.name
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }
            val grpTv = TextView(this).apply {
                text = ch.group
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 9.5f
                isSingleLine = true
            }
            info.addView(nameTv)
            info.addView(grpTv)

            val star = TextView(this).apply {
                text = if (isFav) "★" else "☆"
                setTextColor(if (isFav) Color.parseColor("#FACC15") else Color.parseColor("#94A3B8"))
                textSize = 14f
                gravity = Gravity.CENTER
                isFocusable = true
                isClickable = true
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    setStroke(dp(1), if (isFav) Color.parseColor("#FACC15") else Color.parseColor("#475569"))
                    cornerRadius = dp(6).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(6) }
                setOnClickListener {
                    Prefs.toggleFavorite(this@IptvActivity, ch.url)
                    updateOsdFavLabel()
                    if (activeTab == "Fav") applyTab("Fav", autoPlay = false) else renderChannels()
                }
            }

            row.addView(num)
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(star)
            channelCol.addView(row)
        }
    }

    private fun showChannelMoveDialog(ch: ChannelItem) {
        val opts = arrayOf("↑ वर हलवा (Move Up)", "↓ खाली हलवा (Move Down)", "★ Favorite जोडा / काढा")
        AlertDialog.Builder(this)
            .setTitle(ch.name)
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> moveChannelInList(ch, -1)
                    1 -> moveChannelInList(ch, +1)
                    2 -> {
                        Prefs.toggleFavorite(this, ch.url)
                        updateOsdFavLabel()
                        if (activeTab == "Fav") applyTab("Fav", autoPlay = false) else renderChannels()
                    }
                }
            }
            .show()
    }

    private fun moveChannelInList(ch: ChannelItem, delta: Int) {
        val idxInVisible = visibleChannels.indexOfFirst { it.url == ch.url }
        val targetVisIdx = idxInVisible + delta
        if (idxInVisible < 0 || targetVisIdx !in visibleChannels.indices) return
        val neighbor = visibleChannels[targetVisIdx]

        val i1 = allChannels.indexOfFirst { it.url == ch.url }
        val i2 = allChannels.indexOfFirst { it.url == neighbor.url }
        if (i1 >= 0 && i2 >= 0) {
            val tmp = allChannels[i1]
            allChannels[i1] = allChannels[i2]
            allChannels[i2] = tmp
            Prefs.setChannelOrder(this, allChannels.map { it.url })
            Toast.makeText(this, "चॅनेल क्रम सेव्ह झाला!", Toast.LENGTH_SHORT).show()
            applyTab(activeTab, autoPlay = false)
        }
    }

    private fun playChannel(ch: ChannelItem, hideMenu: Boolean) {
        currentChannel = ch
        val idx = visibleChannels.indexOfFirst { it.url == ch.url }.let { if (it >= 0) it + 1 else 1 }
        tvOsdNum.text = String.format(Locale.ENGLISH, "%02d", idx)
        tvOsdTitle.text = ch.name
        tvOsdSub.text = "Live • ${ch.group}"
        updateOsdFavLabel()

        player?.let { p ->
            p.setMediaItem(MediaItem.fromUri(ch.url))
            p.prepare()
            p.playWhenReady = true
        }
        renderChannels()
        if (hideMenu) hideGuide()
        showOsd(autoHide = true)
    }

    private fun reloadCurrentChannel() {
        val ch = currentChannel ?: return
        playChannel(ch, hideMenu = false)
        Toast.makeText(this, "चॅनेल रिफ्रेश होत आहे…", Toast.LENGTH_SHORT).show()
    }

    // === DUAL AUDIO (Hindi / English) & VIDEO QUALITY SELECTOR ===
    private fun showAudioVideoDialog() {
        val p = player ?: return
        val tracks = p.currentTracks
        val choices = mutableListOf<Pair<String, () -> Unit>>()

        // Audio tracks (Dual Audio support!)
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val lang = fmt.language?.let {
                        try { Locale(it).displayLanguage } catch (_: Exception) { it }
                    }?.takeIf { it.isNotBlank() } ?: "Audio Track ${i + 1}"
                    val labelSuffix = if (fmt.label.isNullOrBlank()) "" else " (${fmt.label})"
                    val selMark = if (group.isTrackSelected(i)) "✓ " else ""
                    choices.add("${selMark}Audio: $lang$labelSuffix" to {
                        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                            .build()
                        Toast.makeText(this, "Audio: $lang", Toast.LENGTH_SHORT).show()
                    })
                }
            }
        }

        // Video Quality options
        val videoHeights = listOf("Auto (सर्वोत्तम)" to Int.MAX_VALUE, "1080p HD" to 1080, "720p HD" to 720, "480p SD" to 480)
        videoHeights.forEach { (label, maxH) ->
            choices.add("Video: $label" to {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setMaxVideoSize(Int.MAX_VALUE, maxH)
                    .build()
                Toast.makeText(this, "Video: $label", Toast.LENGTH_SHORT).show()
            })
        }

        if (choices.isEmpty()) {
            Toast.makeText(this, "या चॅनेलवर वेगळे Audio/Video ट्रॅक्स उपलब्ध नाहीत", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Audio / Video निवड")
            .setItems(choices.map { it.first }.toTypedArray()) { _, idx ->
                choices[idx].second.invoke()
            }
            .setNegativeButton("बंद करा", null)
            .show()
    }

    private fun cycleZoomMode() {
        val next = (Prefs.getVideoResizeMode(this) + 1) % 3
        Prefs.setVideoResizeMode(this, next)
        applyResizeMode(next)
    }

    private fun applyResizeMode(mode: Int) {
        val (rm, label) = when (mode) {
            Prefs.MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT to "↔ Fit"
            Prefs.MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "↔ Zoom"
            else -> AspectRatioFrameLayout.RESIZE_MODE_FILL to "↔ Full"
        }
        playerView.resizeMode = rm
        btnOsdZoom.text = label
    }

    private fun updateOsdFavLabel() {
        val isFav = currentChannel?.url?.let { it in Prefs.getFavoriteUrls(this) } == true
        btnOsdFav.text = if (isFav) "★ Fav" else "☆ Fav"
    }

    private fun showGuide() {
        guideOverlay.visibility = View.VISIBLE
        osdBar.visibility = View.GONE
        handler.removeCallbacks(osdAutoHide)
    }

    private fun hideGuide() {
        guideOverlay.visibility = View.GONE
        showOsd(autoHide = true)
    }

    private fun showOsd(autoHide: Boolean) {
        osdBar.visibility = View.VISIBLE
        if (autoHide) scheduleOsdHide()
    }

    private fun scheduleOsdHide() {
        handler.removeCallbacks(osdAutoHide)
        handler.postDelayed(osdAutoHide, 5_500L)
    }

    private fun switchChannelRelative(delta: Int) {
        if (visibleChannels.isEmpty()) return
        val curIdx = visibleChannels.indexOfFirst { it.url == currentChannel?.url }.coerceAtLeast(0)
        val nextIdx = (curIdx + delta + visibleChannels.size) % visibleChannels.size
        playChannel(visibleChannels[nextIdx], hideMenu = true)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (guideOverlay.visibility != View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    switchChannelRelative(-1); return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    switchChannelRelative(+1); return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (osdBar.visibility != View.VISIBLE) {
                        switchChannelRelative(-1); return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (osdBar.visibility != View.VISIBLE) {
                        switchChannelRelative(+1); return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_INFO -> {
                    showOsd(autoHide = true); return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    showGuide(); return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (guideOverlay.visibility == View.VISIBLE) {
            hideGuide()
        } else if (osdBar.visibility == View.VISIBLE) {
            osdBar.visibility = View.GONE
            handler.removeCallbacks(osdAutoHide)
        } else {
            super.onBackPressed()
        }
    }

    private fun makeOsdPill(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        isFocusable = true
        isClickable = true
        setPadding(dp(10), dp(6), dp(10), dp(6))
        background = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_focused),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#2563EB"))
                    setStroke(dp(1), Color.parseColor("#93C5FD"))
                    cornerRadius = dp(8).toFloat()
                }
            )
            addState(
                intArrayOf(),
                GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    setStroke(dp(1), Color.parseColor("#475569"))
                    cornerRadius = dp(8).toFloat()
                }
            )
        }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun makeTinyBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 12f
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        background = makeSidebarDrawable(false)
        layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        setOnClickListener { onClick() }
    }

    private fun makeSidebarDrawable(selected: Boolean): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB"))
                setStroke(dp(1), Color.parseColor("#93C5FD"))
                cornerRadius = dp(8).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#0284C7" else "#1E293B"))
                setStroke(dp(1), Color.parseColor(if (selected) "#38BDF8" else "#334155"))
                cornerRadius = dp(8).toFloat()
            }
        )
    }

    private fun makeChannelRowDrawable(playing: Boolean): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB"))
                setStroke(dp(2), Color.parseColor("#93C5FD"))
                cornerRadius = dp(8).toFloat()
            }
        )
        addState(
            intArrayOf(),
            GradientDrawable().apply {
                setColor(Color.parseColor(if (playing) "#1E3A8A" else "#15233D"))
                setStroke(dp(1), Color.parseColor(if (playing) "#38BDF8" else "#293B54"))
                cornerRadius = dp(8).toFloat()
            }
        )
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
