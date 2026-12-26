package com.shelke.fasttv

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OverlayService : Service() {

    private var wm: WindowManager? = null
    private var view: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var hiddenByLauncher = false

    private val tick = object : Runnable {
        override fun run() {
            updateText()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                hiddenByLauncher = true
                removeView()
                return START_STICKY
            }
            ACTION_SHOW -> {
                hiddenByLauncher = false
            }
            ACTION_REFRESH -> {
                removeView()
            }
        }

        if (!Prefs.isOverlayEnabled(this) || hiddenByLauncher) {
            removeView()
            return START_STICKY
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            removeView()
            return START_STICKY
        }

        ensureView()
        updateText()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    private fun ensureView() {
        if (view != null) return
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE)
            setShadowLayer(6f, 1.5f, 1.5f, Color.argb(220, 0, 0, 0))
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(16, 10, 16, 10)
            textSize = Prefs.getOverlayFontSize(this@OverlayService)
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val gravity = when (Prefs.getOverlayCorner(this)) {
            "TOP_LEFT" -> Gravity.TOP or Gravity.START
            "BOTTOM_LEFT" -> Gravity.BOTTOM or Gravity.START
            "BOTTOM_RIGHT" -> Gravity.BOTTOM or Gravity.END
            else -> Gravity.TOP or Gravity.END
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            x = 24
            y = 18
        }

        try {
            wm?.addView(tv, lp)
            view = tv
        } catch (_: Exception) {
        }
    }

    private fun updateText() {
        val tv = view ?: return
        val isMr = Prefs.getOverlayLang(this) == "MR"
        val loc = if (isMr) Locale("mr", "IN") else Locale.ENGLISH
        val timeStr = SimpleDateFormat("hh:mm a", loc).format(Date())
        val weather = Prefs.getLastWeather(this)
        val tempOnly = weather.substringBefore(" • ").trim()
        tv.textSize = Prefs.getOverlayFontSize(this)
        tv.text = "$timeStr  $tempOnly"
    }

    private fun removeView() {
        val v = view ?: return
        try {
            wm?.removeView(v)
        } catch (_: Exception) {
        }
        view = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        removeView()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SHOW = "com.shelke.fasttv.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.shelke.fasttv.OVERLAY_HIDE"
        const val ACTION_REFRESH = "com.shelke.fasttv.OVERLAY_REFRESH"

        fun send(ctx: Context, action: String) {
            try {
                ctx.startService(Intent(ctx, OverlayService::class.java).apply { this.action = action })
            } catch (_: Exception) {
            }
        }
    }
}
