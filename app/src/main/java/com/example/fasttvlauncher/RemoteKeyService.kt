package com.example.fasttvlauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class RemoteKeyService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Key-only service; no screen content reading needed.
    }

    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.repeatCount > 0) return false

        val kc = event.keyCode
        val sc = event.scanCode

        // 1) Learn Key mode (triggered from Settings -> Remote Mapping)
        val learningSlot = Prefs.getLearningSlot(this)
        if (learningSlot in 1..4) {
            if (isProtectedNavKey(kc)) return false
            Prefs.setHotkeyKey(this, learningSlot, kc, sc)
            Prefs.setLearningSlot(this, 0)
            Toast.makeText(
                this,
                "${AppLang.t(this, "hotkey_slot")} $learningSlot saved (KC:$kc SC:$sc)",
                Toast.LENGTH_SHORT
            ).show()
            return true
        }

        // 2) Optional HOME button override -> Fast TV Launcher
        if (Prefs.isRemoteHomeOverride(this) && kc == KeyEvent.KEYCODE_HOME) {
            launchMain()
            return true
        }

        // 3) Check 4 custom hotkey slots
        for (slot in 1..4) {
            val savedKc = Prefs.getHotkeyKeyCode(this, slot)
            val savedSc = Prefs.getHotkeyScanCode(this, slot)
            val pkg = Prefs.getHotkeyPkg(this, slot)
            if (pkg.isBlank() || (savedKc == 0 && savedSc == 0)) continue

            val matched = (savedSc != 0 && sc == savedSc) || (savedKc != 0 && kc == savedKc)
            if (matched) {
                launchMappedTarget(pkg)
                return true
            }
        }

        return false
    }

    private fun isProtectedNavKey(kc: Int): Boolean {
        return kc == KeyEvent.KEYCODE_DPAD_UP ||
            kc == KeyEvent.KEYCODE_DPAD_DOWN ||
            kc == KeyEvent.KEYCODE_DPAD_LEFT ||
            kc == KeyEvent.KEYCODE_DPAD_RIGHT ||
            kc == KeyEvent.KEYCODE_DPAD_CENTER ||
            kc == KeyEvent.KEYCODE_ENTER ||
            kc == KeyEvent.KEYCODE_BACK
    }

    private fun launchMain() {
        try {
            val i = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(i)
        } catch (_: Exception) {}
    }

    private fun launchMappedTarget(pkg: String) {
        try {
            when (pkg) {
                packageName -> launchMain()
                "__LIVE_TV__" -> {
                    val i = Intent(this, IptvActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(i)
                }
                else -> {
                    val intent = packageManager.getLeanbackLaunchIntentForPackage(pkg)
                        ?: packageManager.getLaunchIntentForPackage(pkg)
                    if (intent != null) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                    }
                }
            }
        } catch (_: Exception) {}
    }
}
