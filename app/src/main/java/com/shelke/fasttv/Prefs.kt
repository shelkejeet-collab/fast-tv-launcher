package com.shelke.fasttv

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val NAME = "fast_tv_prefs"

    const val DEFAULT_CONFIG_URL =
        "https://raw.githubusercontent.com/shelkejeet-collab/fast-tv-launcher/main/launcher_config.json"
    const val DEFAULT_M3U_URL =
        "https://raw.githubusercontent.com/shelkejeet-collab/fast-tv-launcher/main/my_channels.m3u"
    const val FALLBACK_M3U_URL =
        "https://iptv-org.github.io/iptv/languages/mar.m3u"

    private fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun isOverlayEnabled(ctx: Context) = sp(ctx).getBoolean("overlay_enabled", true)
    fun setOverlayEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("overlay_enabled", v).apply()

    fun getOverlayCorner(ctx: Context) = sp(ctx).getString("overlay_corner", "TOP_RIGHT") ?: "TOP_RIGHT"
    fun setOverlayCorner(ctx: Context, v: String) = sp(ctx).edit().putString("overlay_corner", v).apply()

    fun getOverlayFontSize(ctx: Context) = sp(ctx).getFloat("overlay_font_size", 18f)
    fun setOverlayFontSize(ctx: Context, v: Float) =
        sp(ctx).edit().putFloat("overlay_font_size", v.coerceIn(12f, 40f)).apply()

    fun getOverlayLang(ctx: Context) = sp(ctx).getString("overlay_lang", "MR") ?: "MR"
    fun setOverlayLang(ctx: Context, v: String) = sp(ctx).edit().putString("overlay_lang", v).apply()

    fun getFilterLang(ctx: Context) = sp(ctx).getString("filter_lang", "ALL") ?: "ALL"
    fun setFilterLang(ctx: Context, v: String) = sp(ctx).edit().putString("filter_lang", v).apply()

    fun getCustomM3uUrl(ctx: Context) = sp(ctx).getString("custom_m3u_url", "") ?: ""
    fun setCustomM3uUrl(ctx: Context, v: String) = sp(ctx).edit().putString("custom_m3u_url", v.trim()).apply()

    fun getLocalM3uUri(ctx: Context) = sp(ctx).getString("local_m3u_uri", "") ?: ""
    fun setLocalM3uUri(ctx: Context, v: String) = sp(ctx).edit().putString("local_m3u_uri", v).apply()

    fun getIptvShortcuts(ctx: Context): Set<String> =
        sp(ctx).getStringSet("iptv_shortcuts", emptySet())?.toSet() ?: emptySet()

    fun setIptvShortcuts(ctx: Context, pkgs: Set<String>) =
        sp(ctx).edit().putStringSet("iptv_shortcuts", pkgs).apply()

    fun getCachedConfigJson(ctx: Context) = sp(ctx).getString("cached_config", "") ?: ""
    fun setCachedConfigJson(ctx: Context, v: String) =
        sp(ctx).edit()
            .putString("cached_config", v)
            .putLong("config_ts", System.currentTimeMillis())
            .apply()

    fun getConfigTimestamp(ctx: Context) = sp(ctx).getLong("config_ts", 0L)

    fun getCachedM3u(ctx: Context) = sp(ctx).getString("cached_m3u", "") ?: ""
    fun setCachedM3u(ctx: Context, v: String) = sp(ctx).edit().putString("cached_m3u", v).apply()

    fun getLastWeather(ctx: Context) = sp(ctx).getString("last_weather", "28°C • Shevgaon") ?: "28°C • Shevgaon"
    fun setLastWeather(ctx: Context, v: String) = sp(ctx).edit().putString("last_weather", v).apply()
}
