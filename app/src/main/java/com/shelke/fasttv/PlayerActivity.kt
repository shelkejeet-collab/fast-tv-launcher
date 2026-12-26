package com.shelke.fasttv

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PlayerActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val uiHandler = Handler(Looper.getMainLooper())

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var infoBar: LinearLayout
    private lateinit var chTitleTv: TextView
    private lateinit var chSubTv: TextView
    private lateinit var spinner: ProgressBar

    private var channels: List<TvChannel> = emptyList()
    private var idx = 0

    private val hideInfo = Runnable { infoBar.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = intent.getStringExtra("filter") ?: "ALL"
        setContentView(buildUi())
        initPlayer()

        scope.launch {
            val cfg = Repo.loadConfig(this@PlayerActivity, force = false)
            val all = Repo.loadChannels(this@PlayerActivity, cfg, forceNetwork = false)
            channels = if (filter == "ALL") all else all.filter { it.lang == filter }.ifEmpty { all }
            spinner.visibility = View.GONE

            if (channels.isEmpty()) {
                Toast.makeText(
                    this@PlayerActivity,
                    "No channels found. Check internet or custom M3U in Settings.",
                    Toast.LENGTH_LONG
                ).show()
                chTitleTv.text = "No channels available"
                showInfoBar(false)
            } else {
                playChannel(0)
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        playerView = PlayerView(this).apply {
            useController = false
            keepScreenOn = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(playerView)

        spinner = ProgressBar(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        }
        root.addView(spinner)

        infoBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(190, 10, 15, 26))
            setPadding(dp(24), dp(16), dp(24), dp(16))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        chTitleTv = TextView(this).apply {
            text = "Loading channels..."
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        chSubTv = TextView(this).apply {
            text = "UP/DOWN: Switch  •  OK: Channel List  •  BACK: Exit"
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(4), 0, 0)
        }
        infoBar.addView(chTitleTv)
        infoBar.addView(chSubTv)
        root.addView(infoBar)

        return root
    }

    private fun initPlayer() {
        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    spinner.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                }

                override fun onPlayerError(error: PlaybackException) {
                    spinner.visibility = View.GONE
                    Toast.makeText(
                        this@PlayerActivity,
                        "Stream unavailable — press UP/DOWN for next channel",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            })
        }
    }

    private fun playChannel(index: Int) {
        if (channels.isEmpty()) return
        idx = (index + channels.size) % channels.size
        val ch = channels[idx]
        chTitleTv.text = "${idx + 1}. ${ch.name}"
        chSubTv.text = "${ch.group}  •  UP/DOWN: Switch  •  OK: Channel List  •  BACK: Exit"
        showInfoBar(true)
        spinner.visibility = View.VISIBLE
        player?.apply {
            setMediaItem(MediaItem.fromUri(ch.url))
            prepare()
            playWhenReady = true
        }
    }

    private fun showInfoBar(autoHide: Boolean) {
        infoBar.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideInfo)
        if (autoHide) uiHandler.postDelayed(hideInfo, 4500L)
    }

    private fun showChannelList() {
        if (channels.isEmpty()) return
        val names = channels.mapIndexed { i, c -> "${i + 1}. ${c.name} (${c.group})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Live Channels (${channels.size})")
            .setSingleChoiceItems(names, idx) { dlg, which ->
                dlg.dismiss()
                playChannel(which)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                playChannel(idx - 1)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                playChannel(idx + 1)
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MENU -> {
                showChannelList()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(hideInfo)
        scope.cancel()
        player?.release()
        player = null
        super.onDestroy()
    }
}
