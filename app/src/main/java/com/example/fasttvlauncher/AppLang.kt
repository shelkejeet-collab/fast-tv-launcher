package com.example.fasttvlauncher

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject

object AppLang {
    const val MR = "mr"
    const val HI = "hi"
    const val EN = "en"

    private const val PREF_FILE = "fast_tv_prefs"
    private const val KEY_APP_LANG = "app_lang"

    fun get(ctx: Context): String {
        val sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
        return when (sp.getString(KEY_APP_LANG, MR)) {
            HI -> HI
            EN -> EN
            else -> MR
        }
    }

    fun set(ctx: Context, lang: String) {
        val safe = when (lang) {
            HI -> HI
            EN -> EN
            else -> MR
        }
        ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LANG, safe)
            .commit()
    }

    fun label(lang: String): String = when (lang) {
        HI -> "हिन्दी"
        EN -> "English"
        else -> "मराठी"
    }

    fun t(ctx: Context, key: String): String = t(get(ctx), key)

    fun t(lang: String, key: String): String {
        val triple = STRINGS[key] ?: return key
        return when (lang) {
            HI -> triple.second
            EN -> triple.third
            else -> triple.first
        }
    }

    /**
     * Picks localized field from wishes.json (e.g. "title_mr", "title_hi", "title_en"),
     * falling back cleanly to the default field ("title") if not provided.
     */
    fun wishText(obj: JSONObject, baseKey: String, ctx: Context): String {
        val lang = get(ctx)
        val loc = obj.optString("${baseKey}_$lang", "")
        if (loc.isNotBlank()) return loc
        return obj.optString(baseKey, "")
    }

    fun isOnline(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
    }

    // Triple(Marathi, Hindi, English)
    private val STRINGS: Map<String, Triple<String, String, String>> = mapOf(
        // TV / Input & Quick Settings
        "tv_input" to Triple("TV / Input", "TV / Input", "TV / Input"),
        "live_tv" to Triple("लाईव्ह टीव्ही", "लाइव टीवी", "Live TV"),
        "live_tv_settings" to Triple("लाईव्ह टीव्ही सेटिंग्ज", "लाइव टीवी सेटिंग्स", "Live TV Settings"),
        "quick_settings" to Triple("क्विक सेटिंग्ज", "क्विक सेटिंग्स", "Quick Settings"),
        "launcher_settings" to Triple("लाँचर सेटिंग्ज", "लॉन्चर सेटिंग्स", "Launcher Settings"),
        "android_settings" to Triple("अँड्रॉइड सेटिंग्ज", "एंड्रॉइड सेटिंग्स", "Android Settings"),
        "close" to Triple("बंद करा", "बंद करें", "Close"),
        "back" to Triple("मागे", "वापस", "Back"),
        "save" to Triple("सेव्ह करा", "सेव करें", "Save"),
        "cancel" to Triple("रद्द करा", "रद्द करें", "Cancel"),
        "retry" to Triple("पुन्हा प्रयत्न करा", "फिर प्रयास करें", "Retry"),
        "on" to Triple("चालू", "चालू", "ON"),
        "off" to Triple("बंद", "बंद", "OFF"),

        // Offline / Internet alert
        "no_internet_title" to Triple("इंटरनेट नाही", "इंटरनेट नहीं", "No Internet"),
        "no_internet_msg" to Triple(
            "इंटरनेट कनेक्ट करा आणि पुन्हा प्रयत्न करा.",
            "इंटरनेट कनेक्ट करें और फिर प्रयास करें।",
            "Connect Internet and try again."
        ),
        "network_settings" to Triple("नेटवर्क सेटिंग्ज", "नेटवर्क सेटिंग्स", "Network Settings"),

        // Language
        "app_language" to Triple("अ‍ॅप भाषा", "ऐप भाषा", "App Language"),
        "language_saved" to Triple("भाषा बदलली", "भाषा बदली गई", "Language updated"),

        // Now Playing / Queue
        "now_playing" to Triple("आता वाजत आहे", "अभी चल रहा है", "Now Playing"),
        "paused" to Triple("थांबवले", "रुका हुआ", "Paused"),
        "queue_title" to Triple("पुढील गाणी", "अगले गाने", "Up Next"),
        "no_queue" to Triple("या अ‍ॅपने Queue दिलेली नाही", "इस ऐप ने Queue नहीं दी", "No queue available"),
        "pin_song" to Triple("पिन करा", "पिन करें", "Pin"),
        "unpin_song" to Triple("पिन काढा", "पिन हटाएं", "Unpin"),
        "pinned_only" to Triple("★ फक्त पिन केलेली", "★ केवल पिन किए गए", "★ Pinned Only"),
        "all_songs" to Triple("सर्व गाणी", "सभी गाने", "All Songs"),
        "hold_ok_close" to Triple("OK दाबून धरा: बंद (✕)", "OK दबाकर रखें: बंद (✕)", "Hold OK: Close (✕)"),

        // Wishes card
        "wish_today" to Triple("आजच्या शुभेच्छा", "आज की शुभकामनाएँ", "Today's Wish"),
        "wish_play_audio" to Triple("▶ ऐका", "▶ सुनें", "▶ Play"),
        "wish_stop_audio" to Triple("⏹ थांबवा", "⏹ रोकें", "⏹ Stop"),
        "wish_details" to Triple("तपशील पहा", "विवरण देखें", "View Details"),

        // Weather & Overlay
        "weather" to Triple("हवामान", "मौसम", "Weather"),
        "weather_details" to Triple("हवामान माहिती", "मौसम विवरण", "Weather Details"),
        "search_city_pin" to Triple("शहर नाव किंवा PIN / ZIP कोड शोधा", "शहर का नाम या PIN / ZIP कोड खोजें", "Search City Name or PIN / ZIP"),
        "search" to Triple("शोधा", "खोजें", "Search"),
        "searching" to Triple("शोधत आहे...", "खोज रहा है...", "Searching..."),
        "city_not_found" to Triple("ठिकाण सापडले नाही", "स्थान नहीं मिला", "Location not found"),
        "hide_city_name" to Triple("शहराचे नाव लपवा", "शहर का नाम छुपाएं", "Hide City Name"),
        "home_display" to Triple("होम स्क्रीन (Time / Date / City / Weather)", "होम स्क्रीन (Time / Date / City / Weather)", "Home Screen (Time / Date / City / Weather)"),
        "overlay_display" to Triple("इतर अ‍ॅप चालू असताना (Overlay)", "अन्य ऐप चलते समय (Overlay)", "While Other Apps Open (Overlay)"),
        "show_time" to Triple("वेळ (Time)", "समय (Time)", "Time"),
        "show_date" to Triple("तारीख (Date)", "तारीख (Date)", "Date"),
        "show_city" to Triple("शहर (City)", "शहर (City)", "City"),
        "show_weather" to Triple("हवामान (Weather)", "मौसम (Weather)", "Weather"),
        "feels_like" to Triple("जाणवणारे तापमान", "महसूस तापमान", "Feels Like"),
        "humidity" to Triple("आर्द्रता", "नमी", "Humidity"),
        "wind" to Triple("वारा", "हवा", "Wind"),
        "min_max" to Triple("किमान / कमाल", "न्यूनतम / अधिकतम", "Min / Max"),

        // Remote Mapping
        "remote_mapping" to Triple("रिमोट मॅपिंग", "रिमोट मैपिंग", "Remote Mapping"),
        "enable_accessibility" to Triple("Accessibility चालू करा", "Accessibility चालू करें", "Enable Accessibility"),
        "home_button_override" to Triple("HOME बटण → Fast TV Launcher", "HOME बटन → Fast TV Launcher", "HOME Button → Fast TV Launcher"),
        "hotkey_slot" to Triple("हॉटकी बटण", "हॉटकी बटन", "Hotkey"),
        "learn_key" to Triple("बटण ओळखा", "बटन सीखें", "Learn Key"),
        "press_remote_key" to Triple("रिमोटवरील बटण दाबा...", "रिमोट का बटन दबाएं...", "Press the remote button..."),
        "select_app" to Triple("अ‍ॅप निवडा", "ऐप चुनें", "Select App"),
        "clear_mapping" to Triple("काढून टाका", "हटाएं", "Clear")
    )
}
