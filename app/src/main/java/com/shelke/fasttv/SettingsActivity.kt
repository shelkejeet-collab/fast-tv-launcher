package com.shelke.fasttv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class SettingsActivity : AppCompatActivity() {

    private val PICK_M3U_CODE = 101

    private lateinit var overlayBtn: TextView
    private lateinit var cornerBtn: TextView
    private lateinit var fontBtn: TextView
    private lateinit var langBtn: TextView
    private lateinit var m3uStatusTv: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        refreshLabels()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0A0F1A"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), dp(26), dp(36), dp(26))
        }

        val title = TextView(this).apply {
            text = "Fast TV Launcher — Settings"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(16))
        }
        col.addView(title)

        // ---- OVERLAY SECTION ----
        col.addView(sectionTitle("Corner Clock & Weather Overlay"))

        overlayBtn = actionBtn("Overlay: ON") {
            val next = !Prefs.isOverlayEnabled(this)
            Prefs.setOverlayEnabled(this, next)
            if (next && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Please grant Display Over Other Apps permission", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
            OverlayService.send(this, if (next) OverlayService.ACTION_REFRESH else OverlayService.ACTION_HIDE)
            refreshLabels()
        }
        col.addView(overlayBtn)

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        cornerBtn = actionBtn("Corner: TOP_RIGHT") {
            val corners = listOf("TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT")
            val nextIdx = (corners.indexOf(Prefs.getOverlayCorner(this)) + 1) % corners.size
            Prefs.setOverlayCorner(this, corners[nextIdx])
            OverlayService.send(this, OverlayService.ACTION_REFRESH)
            refreshLabels()
        }
        val aMinus = actionBtn("A-") {
            Prefs.setOverlayFontSize(this, Prefs.getOverlayFontSize(this) - 2f)
            OverlayService.send(this, OverlayService.ACTION_REFRESH)
            refreshLabels()
        }
        val aPlus = actionBtn("A+") {
            Prefs.setOverlayFontSize(this, Prefs.getOverlayFontSize(this) + 2f)
            OverlayService.send(this, OverlayService.ACTION_REFRESH)
            refreshLabels()
        }
        fontBtn = actionBtn("Size: 18sp") {}
        langBtn = actionBtn("Lang: Marathi") {
            val next = if (Prefs.getOverlayLang(this) == "MR") "EN" else "MR"
            Prefs.setOverlayLang(this, next)
            OverlayService.send(this, OverlayService.ACTION_REFRESH)
            refreshLabels()
        }
        row1.addView(cornerBtn)
        row1.addView(aMinus)
        row1.addView(fontBtn)
        row1.addView(aPlus)
        row1.addView(langBtn)
        col.addView(row1)

        // ---- M3U PLAYLIST SECTION ----
        col.addView(sectionTitle("Live TV M3U / M3U8 Source"))

        m3uStatusTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(dp(4), 0, 0, dp(8))
        }
        col.addView(m3uStatusTv)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(actionBtn("Set Custom M3U URL") { showCustomUrlDialog() })
        row2.addView(actionBtn("Pick Local .M3U File") { pickLocalM3u() })
        row2.addView(actionBtn("Reset to Default Free M3U") {
            Prefs.setCustomM3uUrl(this, "")
            Prefs.setLocalM3uUri(this, "")
            Prefs.setCachedM3u(this, "")
            Toast.makeText(this, "Reset to auto-updated free M3U", Toast.LENGTH_SHORT).show()
            refreshLabels()
        })
        col.addView(row2)

        // ---- IPTV APP SHORTCUTS ----
        col.addView(sectionTitle("TV / Input — Custom IPTV App Shortcuts"))
        col.addView(actionBtn("Add / Remove IPTV App Shortcuts") { showIptvShortcutPicker() })

        // ---- BACK ----
        col.addView(actionBtn("Back to Launcher") { finish() })

        scroll.addView(col)
        return scroll
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(Color.parseColor("#94A3B8"))
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(4), dp(20), 0, dp(8))
    }

    private fun actionBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_pill)
        isFocusable = true
        isClickable = true
        setPadding(dp(18), dp(10), dp(18), dp(10))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginEnd = dp(10)
            bottomMargin = dp(10)
        }
        setOnClickListener { onClick() }
    }

    private fun refreshLabels() {
        overlayBtn.text = "Overlay: ${if (Prefs.isOverlayEnabled(this)) "ON" else "OFF"}"
        cornerBtn.text = "Corner: ${Prefs.getOverlayCorner(this)}"
        fontBtn.text = "Size: ${Prefs.getOverlayFontSize(this).toInt()}sp"
        langBtn.text = "Lang: ${if (Prefs.getOverlayLang(this) == "MR") "Marathi" else "English"}"

        val local = Prefs.getLocalM3uUri(this)
        val custom = Prefs.getCustomM3uUrl(this)
        m3uStatusTv.text = when {
            local.isNotBlank() -> "Active: Local File ($local)"
            custom.isNotBlank() -> "Active: Custom URL ($custom)"
            else -> "Active: Default Free Auto-Updated M3U (my_channels.m3u)"
        }
    }

    private fun showCustomUrlDialog() {
        val input = EditText(this).apply {
            hint = "https://example.com/playlist.m3u"
            setText(Prefs.getCustomM3uUrl(this@SettingsActivity))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        AlertDialog.Builder(this)
            .setTitle("Custom M3U / M3U8 URL")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                Prefs.setCustomM3uUrl(this, input.text.toString())
                Prefs.setLocalM3uUri(this, "")
                Prefs.setCachedM3u(this, "")
                refreshLabels()
                Toast.makeText(this, "Custom M3U URL saved", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickLocalM3u() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, PICK_M3U_CODE)
        } catch (_: Exception) {
            Toast.makeText(this, "No file picker available on this TV", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_M3U_CODE && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            Prefs.setLocalM3uUri(this, uri.toString())
            Prefs.setCustomM3uUrl(this, "")
            refreshLabels()
            Toast.makeText(this, "Local M3U file saved", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showIptvShortcutPicker() {
        val pm: PackageManager = packageManager
        val all = pm.getInstalledApplications(0)
            .filter { it.packageName != packageName && (pm.getLaunchIntentForPackage(it.packageName) != null || pm.getLeanbackLaunchIntentForPackage(it.packageName) != null) }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }

        val saved = Prefs.getIptvShortcuts(this).toMutableSet()
        val names = all.map { "${pm.getApplicationLabel(it)}" }.toTypedArray()
        val checked = BooleanArray(all.size) { saved.contains(all[it].packageName) }

        AlertDialog.Builder(this)
            .setTitle("Select IPTV Apps for TV / Input Menu")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                val pkg = all[which].packageName
                if (isChecked) saved.add(pkg) else saved.remove(pkg)
            }
            .setPositiveButton("Save") { _, _ ->
                Prefs.setIptvShortcuts(this, saved)
                Toast.makeText(this, "Saved ${saved.size} IPTV shortcuts", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
