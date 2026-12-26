package com.shelke.fasttv

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL

data class LauncherConfig(
    val refreshHours: Int = 24,
    val m3uUrl: String = Prefs.DEFAULT_M3U_URL,
    val fallbackM3uUrl: String = Prefs.FALLBACK_M3U_URL,
    val rssShevgaon: String =
        "https://news.google.com/rss/search?q=Shevgaon+OR+Ahilyanagar+Maharashtra&hl=mr&gl=IN&ceid=IN:mr",
    val rssMaharashtra: String =
        "https://news.google.com/rss/search?q=Maharashtra+breaking+news&hl=mr&gl=IN&ceid=IN:mr",
    val heroBadge: String = "FAST • AD-FREE",
    val heroTitle: String = "Fast TV Launcher",
    val heroSubtitle: String = "Live Marathi & Hindi Free-to-Air Channels",
    val weatherCity: String = "Shevgaon",
    val lat: Double = 19.3504,
    val lon: Double = 75.2194
)

data class TvChannel(
    val name: String,
    val url: String,
    val group: String,
    val lang: String
)

data class NewsItem(
    val title: String,
    val link: String
)

object Repo {

    private fun httpGet(urlStr: String, timeoutMs: Int = 9000): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", "FastTVLauncher/1.0")
        conn.instanceFollowRedirects = true
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    suspend fun loadConfig(ctx: Context, force: Boolean = false): LauncherConfig =
        withContext(Dispatchers.IO) {
            val cached = Prefs.getCachedConfigJson(ctx)
            val ageMs = System.currentTimeMillis() - Prefs.getConfigTimestamp(ctx)
            val maxAgeMs = 24L * 3600L * 1000L

            var raw = cached
            if (force || cached.isBlank() || ageMs > maxAgeMs) {
                try {
                    val fetched = httpGet(Prefs.DEFAULT_CONFIG_URL)
                    if (fetched.contains("{")) {
                        raw = fetched
                        Prefs.setCachedConfigJson(ctx, fetched)
                    }
                } catch (_: Exception) {
                    // Use cached/default config silently
                }
            }
            parseConfig(raw)
        }

    private fun parseConfig(raw: String): LauncherConfig {
        if (raw.isBlank()) return LauncherConfig()
        return try {
            val o = JSONObject(raw)
            val rss = o.optJSONObject("rss_urls")
            val hero = o.optJSONObject("hero_banner")
            val weather = o.optJSONObject("weather")
            LauncherConfig(
                refreshHours = o.optInt("refresh_hours", 24),
                m3uUrl = o.optString("m3u_url", Prefs.DEFAULT_M3U_URL),
                fallbackM3uUrl = o.optString("fallback_m3u_url", Prefs.FALLBACK_M3U_URL),
                rssShevgaon = rss?.optString("shevgaon", LauncherConfig().rssShevgaon)
                    ?: LauncherConfig().rssShevgaon,
                rssMaharashtra = rss?.optString("maharashtra", LauncherConfig().rssMaharashtra)
                    ?: LauncherConfig().rssMaharashtra,
                heroBadge = hero?.optString("badge", "FAST • AD-FREE") ?: "FAST • AD-FREE",
                heroTitle = hero?.optString("title", "Fast TV Launcher") ?: "Fast TV Launcher",
                heroSubtitle = hero?.optString("subtitle", "Live Marathi & Hindi Free-to-Air")
                    ?: "Live Marathi & Hindi Free-to-Air",
                weatherCity = weather?.optString("city", "Shevgaon") ?: "Shevgaon",
                lat = weather?.optDouble("lat", 19.3504) ?: 19.3504,
                lon = weather?.optDouble("lon", 75.2194) ?: 75.2194
            )
        } catch (_: Exception) {
            LauncherConfig()
        }
    }

    suspend fun fetchWeather(ctx: Context, cfg: LauncherConfig): String =
        withContext(Dispatchers.IO) {
            try {
                val url =
                    "https://api.open-meteo.com/v1/forecast?latitude=${cfg.lat}&longitude=${cfg.lon}&current=temperature_2m,weather_code&timezone=auto"
                val obj = JSONObject(httpGet(url))
                val cur = obj.getJSONObject("current")
                val temp = cur.optDouble("temperature_2m", Double.NaN)
                val code = cur.optInt("weather_code", 0)
                val cond = when (code) {
                    0 -> "Clear"
                    in 1..3 -> "Cloudy"
                    in 45..48 -> "Fog"
                    in 51..67, in 80..82 -> "Rain"
                    in 95..99 -> "Storm"
                    else -> "Fair"
                }
                val txt = if (!temp.isNaN()) "${temp.toInt()}°C • $cond • ${cfg.weatherCity}"
                else Prefs.getLastWeather(ctx)
                Prefs.setLastWeather(ctx, txt)
                txt
            } catch (_: Exception) {
                Prefs.getLastWeather(ctx)
            }
        }

    suspend fun loadNews(cfg: LauncherConfig): List<NewsItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<NewsItem>()
        for (rssUrl in listOf(cfg.rssShevgaon, cfg.rssMaharashtra)) {
            try {
                val xml = httpGet(rssUrl, 8000)
                list.addAll(parseRss(xml, 6))
            } catch (_: Exception) {
            }
        }
        if (list.isEmpty()) {
            list.add(NewsItem("Shevgaon & Maharashtra live news ready — press Refresh", ""))
        }
        list.distinctBy { it.title }.take(12)
    }

    private fun parseRss(xml: String, limit: Int): List<NewsItem> {
        val items = mutableListOf<NewsItem>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var inItem = false
        var tag = ""
        var title = ""
        var link = ""
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT && items.size < limit) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name
                    if (tag == "item") {
                        inItem = true
                        title = ""
                        link = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inItem) {
                        when (tag) {
                            "title" -> title += parser.text
                            "link" -> link += parser.text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item" && inItem) {
                        val clean = title.trim()
                        if (clean.isNotEmpty()) items.add(NewsItem(clean, link.trim()))
                        inItem = false
                    }
                    tag = ""
                }
            }
            ev = parser.next()
        }
        return items
    }

    suspend fun loadChannels(ctx: Context, cfg: LauncherConfig, forceNetwork: Boolean = false): List<TvChannel> =
        withContext(Dispatchers.IO) {
            var raw = ""

            // 1) Local M3U file picked via SAF
            val localUri = Prefs.getLocalM3uUri(ctx)
            if (localUri.isNotBlank()) {
                try {
                    raw = ctx.contentResolver.openInputStream(Uri.parse(localUri))
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                } catch (_: Exception) {
                }
            }

            // 2) Custom M3U URL
            if (raw.isBlank()) {
                val customUrl = Prefs.getCustomM3uUrl(ctx)
                if (customUrl.isNotBlank()) {
                    try {
                        raw = httpGet(customUrl, 12000)
                        if (raw.contains("#EXTM3U") || raw.contains("#EXTINF")) {
                            Prefs.setCachedM3u(ctx, raw)
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            // 3) Cached M3U if not forced
            if (raw.isBlank() && !forceNetwork) {
                raw = Prefs.getCachedM3u(ctx)
            }

            // 4) Remote auto-updated free M3U + fallback
            if (raw.isBlank()) {
                try {
                    raw = httpGet(cfg.m3uUrl, 12000)
                    if (raw.contains("#EXTINF")) Prefs.setCachedM3u(ctx, raw)
                } catch (_: Exception) {
                    try {
                        raw = httpGet(cfg.fallbackM3uUrl, 12000)
                        if (raw.contains("#EXTINF")) Prefs.setCachedM3u(ctx, raw)
                    } catch (_: Exception) {
                    }
                }
            }

            parseM3u(raw)
        }

    fun parseM3u(raw: String): List<TvChannel> {
        val out = mutableListOf<TvChannel>()
        if (raw.isBlank()) return out
        val grpRegex = Regex("group-title=\"([^\"]*)\"")
        val lines = raw.lines()
        var pendingName = ""
        var pendingGroup = "General"

        for (lineRaw in lines) {
            val line = lineRaw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF")) {
                pendingGroup = grpRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    .ifEmpty { "General" }
                val commaIdx = line.lastIndexOf(',')
                pendingName = if (commaIdx >= 0 && commaIdx < line.length - 1) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    "Live Channel"
                }
            } else if (line.startsWith("http://") || line.startsWith("https://")) {
                val combined = "$pendingName $pendingGroup".lowercase()
                val lang = when {
                    combined.contains("marathi") || combined.contains("mar") || combined.contains("lokshahi") ||
                        combined.contains("saam") || combined.contains("tv9 marathi") || combined.contains("abp majha") ||
                        combined.contains("zee 24 taas") || combined.contains("pudhari") -> "MARATHI"
                    combined.contains("hindi") || combined.contains("hin") || combined.contains("aaj tak") ||
                        combined.contains("ndtv") || combined.contains("dd ") || combined.contains("bharat") -> "HINDI"
                    combined.contains("english") || combined.contains("eng") || combined.contains("bbc") ||
                        combined.contains("cnn") || combined.contains("wion") -> "EN"
                    else -> "OTHER"
                }
                if (pendingName.isNotEmpty()) {
                    out.add(TvChannel(pendingName, line, pendingGroup, lang))
                }
                pendingName = ""
                pendingGroup = "General"
            }
        }
        return out
    }
}
