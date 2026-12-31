package com.example.fasttvlauncher

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val NAME = "fast_tv_launcher_prefs"
    const val DEFAULT_M3U_URL = "https://raw.githubusercontent.com/shelkejeet-collab/fast-tv-launcher/main/my_channels.m3u"

    const val MODE_FILL = 0
    const val MODE_FIT = 1
    const val MODE_ZOOM = 2

    private fun sp(context: Context): SharedPreferences =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun getOverlayEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("overlay_enabled", true)
    fun setOverlayEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("overlay_enabled", v).apply()

    fun getOverlayCorner(ctx: Context): String = sp(ctx).getString("overlay_corner", "TOP_RIGHT") ?: "TOP_RIGHT"
    fun setOverlayCorner(ctx: Context, v: String) = sp(ctx).edit().putString("overlay_corner", v).apply()

    fun getOverlaySizeSp(ctx: Context): Int = sp(ctx).getInt("overlay_size_sp", 16)
    fun setOverlaySizeSp(ctx: Context, v: Int) = sp(ctx).edit().putInt("overlay_size_sp", v.coerceIn(11, 30)).apply()

    fun getOverlayLang(ctx: Context): String = sp(ctx).getString("overlay_lang", "Marathi") ?: "Marathi"
    fun setOverlayLang(ctx: Context, v: String) = sp(ctx).edit().putString("overlay_lang", v).apply()

    fun getFilterLang(ctx: Context): String = sp(ctx).getString("filter_lang", "Marathi") ?: "Marathi"
    fun setFilterLang(ctx: Context, v: String) = sp(ctx).edit().putString("filter_lang", v).apply()

    fun getAutoStartOnBoot(ctx: Context): Boolean = sp(ctx).getBoolean("auto_start_boot", true)
    fun setAutoStartOnBoot(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("auto_start_boot", v).apply()

    fun getM3uUrl(ctx: Context): String = sp(ctx).getString("m3u_url", DEFAULT_M3U_URL) ?: DEFAULT_M3U_URL
    fun setM3uUrl(ctx: Context, v: String) = sp(ctx).edit().putString("m3u_url", v.trim()).putString("m3u_local_uri", "").apply()

    fun getM3uLocalUri(ctx: Context): String = sp(ctx).getString("m3u_local_uri", "") ?: ""
    fun setM3uLocalUri(ctx: Context, v: String) = sp(ctx).edit().putString("m3u_local_uri", v).apply()

    fun getVideoResizeMode(ctx: Context): Int = sp(ctx).getInt("video_resize_mode", MODE_FILL)
    fun setVideoResizeMode(ctx: Context, mode: Int) = sp(ctx).edit().putInt("video_resize_mode", mode).apply()

    fun getFavoriteUrls(ctx: Context): Set<String> =
        sp(ctx).getStringSet("favorite_channel_urls", emptySet())?.toSet() ?: emptySet()

    fun toggleFavorite(ctx: Context, url: String): Boolean {
        val current = getFavoriteUrls(ctx).toMutableSet()
        val added = if (current.contains(url)) {
            current.remove(url)
            false
        } else {
            current.add(url)
            true
        }
        sp(ctx).edit().putStringSet("favorite_channel_urls", current).apply()
        return added
    }

    fun getChannelOrder(ctx: Context): List<String> {
        val raw = sp(ctx).getString("iptv_channel_order", "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split("||").filter { it.isNotBlank() }
    }

    fun setChannelOrder(ctx: Context, urls: List<String>) {
        sp(ctx).edit().putString("iptv_channel_order", urls.joinToString("||")).apply()
    }

    fun getIptvPackages(ctx: Context): Set<String> =
        sp(ctx).getStringSet("iptv_custom_packages", emptySet())?.toSet() ?: emptySet()

    fun setIptvPackages(ctx: Context, pkgs: Set<String>) =
        sp(ctx).edit().putStringSet("iptv_custom_packages", pkgs).apply()

    fun getOttMapping(ctx: Context, key: String): String =
        sp(ctx).getString("ott_map_$key", "") ?: ""

    fun setOttMapping(ctx: Context, key: String, pkg: String) =
        sp(ctx).edit().putString("ott_map_$key", pkg).apply()

    // === v2.2: Hidden Apps, Custom App Order & Wallpaper ===
    fun getHiddenPackages(ctx: Context): Set<String> =
        sp(ctx).getStringSet("hidden_app_packages", emptySet())?.toSet() ?: emptySet()

    fun hidePackage(ctx: Context, pkg: String) {
        val set = getHiddenPackages(ctx).toMutableSet()
        set.add(pkg)
        sp(ctx).edit().putStringSet("hidden_app_packages", set).apply()
    }

    fun unhidePackage(ctx: Context, pkg: String) {
        val set = getHiddenPackages(ctx).toMutableSet()
        set.remove(pkg)
        sp(ctx).edit().putStringSet("hidden_app_packages", set).apply()
    }

    fun getAppOrder(ctx: Context): List<String> {
        val raw = sp(ctx).getString("custom_app_order", "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(",").filter { it.isNotBlank() }
    }

    fun setAppOrder(ctx: Context, pkgs: List<String>) {
        sp(ctx).edit().putString("custom_app_order", pkgs.joinToString(",")).apply()
    }

    fun getWallpaperUri(ctx: Context): String = sp(ctx).getString("custom_wallpaper_uri", "") ?: ""
    fun setWallpaperUri(ctx: Context, uri: String) = sp(ctx).edit().putString("custom_wallpaper_uri", uri).apply()
fun getShowClock(ctx: Context): Boolean = sp(ctx).getBoolean("show_clock", true)
    fun setShowClock(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_clock", v).apply()

    fun getShowDate(ctx: Context): Boolean = sp(ctx).getBoolean("show_date", true)
    fun setShowDate(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_date", v).apply()

    fun getShowWeather(ctx: Context): Boolean = sp(ctx).getBoolean("show_weather", true)
    fun setShowWeather(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_weather", v).apply()

    // === v2.8: Dual IPTV Playlist (Built-in + Custom/Local) ===
    const val DEFAULT_WISHES_URL =
        "https://raw.githubusercontent.com/shelkejeet-collab/fast-tv-launcher/main/wishes.json"

    fun getCustomM3uUrl(ctx: Context): String =
        sp(ctx).getString("custom_m3u_url", "")?.trim() ?: ""

    fun setCustomM3uUrl(ctx: Context, v: String) =
        sp(ctx).edit().putString("custom_m3u_url", v.trim()).commit()

    fun clearCustomM3u(ctx: Context) =
        sp(ctx).edit()
            .putString("custom_m3u_url", "")
            .putString("m3u_local_uri", "")
            .commit()

    // === v2.8: Best Wishes / Panchang Date-Wise Card ===
    fun getWishesEnabled(ctx: Context): Boolean =
        sp(ctx).getBoolean("wishes_enabled", true)

    fun setWishesEnabled(ctx: Context, v: Boolean) =
        sp(ctx).edit().putBoolean("wishes_enabled", v).apply()

    fun getWishesUrl(ctx: Context): String =
        sp(ctx).getString("wishes_url", DEFAULT_WISHES_URL)?.trim().takeUnless { it.isNullOrEmpty() }
            ?: DEFAULT_WISHES_URL

    fun setWishesUrl(ctx: Context, v: String) =
        sp(ctx).edit().putString("wishes_url", v.trim()).apply()

    // === v2.8: Safe Hidden Apps Toggle (fixes SharedPreferences Set bug) ===
    fun getHiddenSetV28(ctx: Context): Set<String> =
        sp(ctx).getStringSet("hidden_apps", emptySet())?.toSet() ?: emptySet()

    fun setAppHiddenV28(ctx: Context, pkg: String, hidden: Boolean) {
        val next = getHiddenSetV28(ctx).toMutableSet()
        if (hidden) next.add(pkg) else next.remove(pkg)
        sp(ctx).edit().putStringSet("hidden_apps", HashSet(next)).commit()
    }
    // === v2.8: Per-channel Category Add / Remove (removed stays safe in All) ===
    private fun keyCatAdd(cat: String) = "cat_add_${cat.lowercase()}"
    private fun keyCatRem(cat: String) = "cat_rem_${cat.lowercase()}"

    fun getCategoryAddedUrls(ctx: Context, cat: String): Set<String> =
        sp(ctx).getStringSet(keyCatAdd(cat), emptySet())?.toSet() ?: emptySet()

    fun getCategoryRemovedUrls(ctx: Context, cat: String): Set<String> =
        sp(ctx).getStringSet(keyCatRem(cat), emptySet())?.toSet() ?: emptySet()

    fun addChannelToCategory(ctx: Context, cat: String, url: String) {
        val addSet = getCategoryAddedUrls(ctx, cat).toMutableSet().apply { add(url) }
        val remSet = getCategoryRemovedUrls(ctx, cat).toMutableSet().apply { remove(url) }
        sp(ctx).edit()
            .putStringSet(keyCatAdd(cat), HashSet(addSet))
            .putStringSet(keyCatRem(cat), HashSet(remSet))
            .commit()
    }

    fun removeChannelFromCategory(ctx: Context, cat: String, url: String) {
        val addSet = getCategoryAddedUrls(ctx, cat).toMutableSet().apply { remove(url) }
        val remSet = getCategoryRemovedUrls(ctx, cat).toMutableSet().apply { add(url) }
        sp(ctx).edit()
            .putStringSet(keyCatAdd(cat), HashSet(addSet))
            .putStringSet(keyCatRem(cat), HashSet(remSet))
            .commit()
    }
    // --- v2.9: Home vs Overlay Display Toggles (Time / Date / City / Weather) ---
    fun isHomeShowTime(ctx: Context): Boolean = sp(ctx).getBoolean("home_show_time", true)
    fun setHomeShowTime(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("home_show_time", v).commit() }

    fun isHomeShowDate(ctx: Context): Boolean = sp(ctx).getBoolean("home_show_date", true)
    fun setHomeShowDate(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("home_show_date", v).commit() }

    fun isHomeShowCity(ctx: Context): Boolean = sp(ctx).getBoolean("home_show_city", true)
    fun setHomeShowCity(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("home_show_city", v).commit() }

    fun isHomeShowWeather(ctx: Context): Boolean = sp(ctx).getBoolean("home_show_weather", true)
    fun setHomeShowWeather(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("home_show_weather", v).commit() }

    fun isOverlayShowTime(ctx: Context): Boolean = sp(ctx).getBoolean("ov_show_time", true)
    fun setOverlayShowTime(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("ov_show_time", v).commit() }

    fun isOverlayShowDate(ctx: Context): Boolean = sp(ctx).getBoolean("ov_show_date", true)
    fun setOverlayShowDate(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("ov_show_date", v).commit() }

    fun isOverlayShowCity(ctx: Context): Boolean = sp(ctx).getBoolean("ov_show_city", false)
    fun setOverlayShowCity(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("ov_show_city", v).commit() }

    fun isOverlayShowWeather(ctx: Context): Boolean = sp(ctx).getBoolean("ov_show_weather", true)
    fun setOverlayShowWeather(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("ov_show_weather", v).commit() }

    fun isHideCityName(ctx: Context): Boolean = sp(ctx).getBoolean("hide_city_name", false)
    fun setHideCityName(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("hide_city_name", v).commit() }

    // --- v2.9: Weather Location (City Name or PIN / ZIP Search) ---
    fun getWeatherCityName(ctx: Context): String = sp(ctx).getString("w_city_name", "Shevgaon") ?: "Shevgaon"
    fun getWeatherLat(ctx: Context): Double = sp(ctx).getString("w_city_lat", "19.3497")?.toDoubleOrNull() ?: 19.3497
    fun getWeatherLon(ctx: Context): Double = sp(ctx).getString("w_city_lon", "75.2179")?.toDoubleOrNull() ?: 75.2179
    fun setWeatherLocation(ctx: Context, name: String, lat: Double, lon: Double) {
        sp(ctx).edit()
            .putString("w_city_name", name)
            .putString("w_city_lat", lat.toString())
            .putString("w_city_lon", lon.toString())
            .commit()
    }

    // --- v2.9: Media Queue Pin / Stick Favorite Songs ---
    fun getPinnedTracks(ctx: Context): Set<String> =
        sp(ctx).getStringSet("pinned_tracks", emptySet())?.toSet() ?: emptySet()

    fun togglePinnedTrack(ctx: Context, trackKey: String): Boolean {
        val next = getPinnedTracks(ctx).toMutableSet()
        val nowPinned = if (next.contains(trackKey)) {
            next.remove(trackKey); false
        } else {
            next.add(trackKey); true
        }
        sp(ctx).edit().putStringSet("pinned_tracks", HashSet(next)).commit()
        return nowPinned
    }

    fun isPinnedOnlyMode(ctx: Context): Boolean = sp(ctx).getBoolean("pinned_only_mode", false)
    fun setPinnedOnlyMode(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("pinned_only_mode", v).commit() }

    // --- v2.9: Remote Mapping (HOME + 4 Hotkeys via AccessibilityService) ---
    fun isRemoteHomeOverride(ctx: Context): Boolean = sp(ctx).getBoolean("rm_home_override", false)
    fun setRemoteHomeOverride(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("rm_home_override", v).commit() }

    fun getHotkeyKeyCode(ctx: Context, slot: Int): Int = sp(ctx).getInt("rm_hk_kc_$slot", 0)
    fun getHotkeyScanCode(ctx: Context, slot: Int): Int = sp(ctx).getInt("rm_hk_sc_$slot", 0)
    fun getHotkeyPkg(ctx: Context, slot: Int): String = sp(ctx).getString("rm_hk_pkg_$slot", "") ?: ""

    fun setHotkeyKey(ctx: Context, slot: Int, keyCode: Int, scanCode: Int) {
        sp(ctx).edit()
            .putInt("rm_hk_kc_$slot", keyCode)
            .putInt("rm_hk_sc_$slot", scanCode)
            .commit()
    }

    fun setHotkeyPkg(ctx: Context, slot: Int, pkg: String) {
        sp(ctx).edit().putString("rm_hk_pkg_$slot", pkg).commit()
    }

    fun clearHotkey(ctx: Context, slot: Int) {
        sp(ctx).edit()
            .remove("rm_hk_kc_$slot")
            .remove("rm_hk_sc_$slot")
            .remove("rm_hk_pkg_$slot")
            .commit()
    }

    fun getLearningSlot(ctx: Context): Int = sp(ctx).getInt("rm_learn_slot", 0)
    fun setLearningSlot(ctx: Context, slot: Int) { sp(ctx).edit().putInt("rm_learn_slot", slot).commit() }
    }
