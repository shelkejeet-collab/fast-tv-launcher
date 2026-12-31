package com.example.fasttvlauncher

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.media.tv.TvInputManager
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

data class InstalledApp(val label: String, val packageName: String)

object AppUtils {
    fun getInstalledLaunchableApps(ctx: Context): List<InstalledApp> {
        val pm = ctx.packageManager
        val map = linkedMapOf<String, InstalledApp>()

        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val mobIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val all: List<ResolveInfo> = pm.queryIntentActivities(tvIntent, 0) + pm.queryIntentActivities(mobIntent, 0)
        for (ri in all) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ctx.packageName || map.containsKey(pkg)) continue
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            map[pkg] = InstalledApp(label, pkg)
        }
        return map.values.sortedBy { it.label.lowercase() }
    }

    fun launchPackage(ctx: Context, pkg: String): Boolean {
        val pm = ctx.packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        return if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        } else {
            false
        }
    }

    fun launchSmartTubeOrYouTube(ctx: Context) {
        val candidates = listOf(
            "org.smarttube.stable",
            "org.smarttube.beta",
            "com.teamsmart.videomanager.tv",
            "com.google.android.youtube.tv",
            "com.google.android.youtube"
        )
        for (pkg in candidates) {
            if (launchPackage(ctx, pkg)) return
        }
        Toast.makeText(ctx, "SmartTube / YouTube सापडले नाही", Toast.LENGTH_SHORT).show()
    }

    fun openOttCard(ctx: Context, key: String, defaultPackages: List<String>) {
        val mapped = Prefs.getOttMapping(ctx, key)
        if (mapped.isNotEmpty() && launchPackage(ctx, mapped)) return
        for (pkg in defaultPackages) {
            if (launchPackage(ctx, pkg)) return
        }
        Toast.makeText(ctx, "$key साठी Settings मधून ॲप निवडा", Toast.LENGTH_SHORT).show()
    }

    fun openSystemSettings(ctx: Context, action: String) {
        try {
            ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

  fun showTvInputDialog(ctx: Context) {
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val items = mutableListOf<Triple<String, String, () -> Unit>>()
        // 1) Live TV (with offline check)
        items.add(Triple("📺", AppLang.t(ctx, "live_tv")) {
            if (!AppLang.isOnline(ctx)) {
                showOfflineCard(ctx) {
                    if (AppLang.isOnline(ctx)) {
                        ctx.startActivity(Intent(ctx, IptvActivity::class.java))
                    } else {
                        showOfflineCard(ctx) {}
                    }
                }
            } else {
                ctx.startActivity(Intent(ctx, IptvActivity::class.java))
            }
        })

        // 2) Custom IPTV app shortcuts added by user in Settings
        val pm = ctx.packageManager
        val customPkgs = Prefs.getCustomIptvPackages(ctx)
        for (pkg in customPkgs) {
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }
            items.add(Triple("📡", label) {
                if (!launchPackage(ctx, pkg)) {
                    Toast.makeText(ctx, "$label not available", Toast.LENGTH_SHORT).show()
                }
            })
        }

        // 3) Hardware HDMI / AV inputs (when supported by TV)
        try {
            val tim = ctx.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager
            val inputs = tim.tvInputList.orEmpty()
            for (info in inputs) {
                if (info.isPassthroughInput) {
                    val label = info.loadLabel(ctx).toString().ifBlank { info.id }
                    items.add(Triple("🔌", label) {
                        try {
                            val i = Intent(Intent.ACTION_VIEW).setData(
                                android.media.tv.TvContract.buildChannelUriForPassthroughInput(info.id)
                            )
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ctx.startActivity(i)
                        } catch (_: Exception) {
                            Toast.makeText(ctx, "$label not available", Toast.LENGTH_SHORT).show()
                        }
                    })
                }
            }
        } catch (_: Exception) {}

        // 4) Live TV Settings (short, clean label)
        items.add(Triple("⚙", AppLang.t(ctx, "live_tv_settings")) {
            ctx.startActivity(Intent(ctx, SettingsActivity::class.java))
        })

        // Sleek Quick-Settings-style dark-blue card
        val dialog = android.app.Dialog(ctx)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            setDimAmount(0.25f)
            val lp = attributes
            lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
            lp.x = dp(28)
            lp.y = dp(64)
            attributes = lp
        }

        val card = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#F20E1F3A"))
                setStroke(dp(2), android.graphics.Color.parseColor("#38BDF8"))
                cornerRadius = dp(18).toFloat()
            }
        }

        val header = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(12))
        }
        val titleTv = android.widget.TextView(ctx).apply {
            text = "📺  ${AppLang.t(ctx, "tv_input")}"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeTv = android.widget.TextView(ctx).apply {
            text = AppLang.t(ctx, "close")
            setTextColor(android.graphics.Color.parseColor("#CBD5E1"))
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(5), dp(10), dp(5))
            isFocusable = true
            isClickable = true
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#22FFFFFF"))
                cornerRadius = dp(8).toFloat()
            }
            setOnFocusChangeListener { v, has ->
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(android.graphics.Color.parseColor(if (has) "#0284C7" else "#22FFFFFF"))
                    if (has) setStroke(dp(1), android.graphics.Color.parseColor("#7DD3FC"))
                    cornerRadius = dp(8).toFloat()
                }
            }
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(titleTv)
        header.addView(closeTv)
        card.addView(header)

        val scroll = android.widget.ScrollView(ctx).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(360), android.widget.LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val list = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        scroll.addView(list)
        card.addView(scroll)

        items.forEachIndexed { idx, (icon, label, action) ->
            val row = android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isFocusable = true
                isClickable = true
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(android.graphics.Color.parseColor("#2238BDF8"))
                    setStroke(dp(1), android.graphics.Color.parseColor("#3338BDF8"))
                    cornerRadius = dp(12).toFloat()
                }
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp(8)
                }
                setOnFocusChangeListener { v, has ->
                    v.background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(android.graphics.Color.parseColor(if (has) "#0284C7" else "#2238BDF8"))
                        setStroke(dp(if (has) 2 else 1), android.graphics.Color.parseColor(if (has) "#7DD3FC" else "#3338BDF8"))
                        cornerRadius = dp(12).toFloat()
                    }
                }
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
            row.addView(android.widget.TextView(ctx).apply {
                text = icon
                textSize = 18f
                setPadding(0, 0, dp(12), 0)
            })
            row.addView(android.widget.TextView(ctx).apply {
                text = label
                setTextColor(android.graphics.Color.WHITE)
                textSize = 15f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            list.addView(row)
        }

        dialog.setContentView(card)
        dialog.show()
    }

    private fun showOfflineCard(ctx: Context, onRetry: () -> Unit) {
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val dialog = android.app.Dialog(ctx)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        val card = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#F20E1F3A"))
                setStroke(dp(2), android.graphics.Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
        }
        card.addView(android.widget.TextView(ctx).apply {
            text = "⚠ ${AppLang.t(ctx, "no_internet_title")}"
            setTextColor(android.graphics.Color.parseColor("#FDE047"))
            textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(android.widget.TextView(ctx).apply {
            text = AppLang.t(ctx, "no_internet_msg")
            setTextColor(android.graphics.Color.parseColor("#E2E8F0"))
            textSize = 14f
            setPadding(0, dp(8), 0, dp(16))
        })
        val btnRow = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        fun mkBtn(lbl: String, onClick: () -> Unit) = android.widget.TextView(ctx).apply {
            text = lbl
            setTextColor(android.graphics.Color.WHITE)
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isFocusable = true
            isClickable = true
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#2238BDF8"))
                setStroke(dp(1), android.graphics.Color.parseColor("#38BDF8"))
                cornerRadius = dp(10).toFloat()
            }
            setOnFocusChangeListener { v, has ->
                (v.background as? android.graphics.drawable.GradientDrawable)
                    ?.setColor(android.graphics.Color.parseColor(if (has) "#0284C7" else "#2238BDF8"))
            }
            setOnClickListener { onClick() }
        }
        btnRow.addView(mkBtn(AppLang.t(ctx, "network_settings")) {
            dialog.dismiss()
            try { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        })
        btnRow.addView(mkBtn(AppLang.t(ctx, "retry")) {
            dialog.dismiss()
            onRetry()
        }.apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(10) }
        })
        card.addView(btnRow)
        dialog.setContentView(card)
        dialog.show()
    } 
}
