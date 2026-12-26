package com.example.fasttvlauncher

import android.text.Html
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class NewsItem(
    val title: String,
    val snippet: String,
    val source: String,
    val pubDate: String
)

object WeatherNewsHelper {
    private val pool = Executors.newSingleThreadExecutor()

    private const val WEATHER_URL =
        "https://api.open-meteo.com/v1/forecast?latitude=19.3504&longitude=75.2194&current=temperature_2m,weather_code,is_day"

    private const val NEWS_RSS_MARATHI =
        "https://news.google.com/rss/search?q=Shevgaon+OR+Ahilyanagar+OR+Maharashtra+News&hl=mr&gl=IN&ceid=IN:mr"

    @Volatile var lastTempC: Int? = null
    @Volatile var lastCode: Int = 2
    @Volatile var lastNews: String = "ताज्या बातम्या लोड होत आहेत… • OK दाबून संक्षिप्त बातमी वाचा"
    @Volatile var lastNewsItems: List<NewsItem> = emptyList()

    fun weatherIcon(code: Int): String = when (code) {
        0 -> "☀️"
        1, 2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 95..99 -> "⛈️"
        else -> "🌤️"
    }

    fun weatherLabel(code: Int, marathi: Boolean): String {
        val m = when (code) {
            0 -> "स्वच्छ"
            1, 2 -> "अंशतः ढगाळ"
            3 -> "ढगाळ"
            in 51..67, in 80..82 -> "पाऊस"
            in 95..99 -> "वादळी पाऊस"
            else -> "स्वच्छ"
        }
        val e = when (code) {
            0 -> "Clear"
            1, 2 -> "Partly Cloudy"
            3 -> "Cloudy"
            in 51..67, in 80..82 -> "Rain"
            in 95..99 -> "Storm"
            else -> "Clear"
        }
        return if (marathi) m else e
    }

    fun fetchWeather(onDone: (String) -> Unit) {
        pool.execute {
            try {
                val body = httpGet(WEATHER_URL)
                val cur = JSONObject(body).getJSONObject("current")
                lastTempC = cur.getDouble("temperature_2m").toInt()
                lastCode = cur.optInt("weather_code", 2)
                onDone("${weatherIcon(lastCode)} ${lastTempC}°C Shevgaon")
            } catch (_: Exception) {
                val fallback = if (lastTempC != null) "${weatherIcon(lastCode)} ${lastTempC}°C Shevgaon" else "Shevgaon"
                onDone(fallback)
            }
        }
    }

    fun fetchNews(onDone: (String) -> Unit) {
        pool.execute {
            try {
                val xml = httpGet(NEWS_RSS_MARATHI)
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(StringReader(xml))

                val items = mutableListOf<NewsItem>()
                var inItem = false
                var curTitle = ""
                var curDesc = ""
                var curSource = ""
                var curDate = ""

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && items.size < 8) {
                    if (event == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "item" -> {
                                inItem = true
                                curTitle = ""
                                curDesc = ""
                                curSource = ""
                                curDate = ""
                            }
                            "title" -> if (inItem) curTitle = parser.nextText().trim()
                            "description" -> if (inItem) curDesc = parser.nextText().trim()
                            "source" -> if (inItem) curSource = parser.nextText().trim()
                            "pubDate" -> if (inItem) curDate = parser.nextText().trim()
                        }
                    } else if (event == XmlPullParser.END_TAG && parser.name == "item") {
                        inItem = false
                        val cleanTitle = cleanHeadline(curTitle)
                        val src = curSource.ifEmpty { extractSource(curTitle) }
                        val plainDesc = stripHtml(curDesc)
                        val snippet = if (plainDesc.length > 20 && !plainDesc.equals(cleanTitle, ignoreCase = true)) {
                            plainDesc
                        } else {
                            if (src.isNotEmpty()) "$src कडील ताजी बातमी — सविस्तर पाहण्यासाठी Live News उघडा."
                            else "ताजी मराठी बातमी — सविस्तर पाहण्यासाठी Live News उघडा."
                        }
                        if (cleanTitle.isNotEmpty()) {
                            items.add(
                                NewsItem(
                                    title = cleanTitle,
                                    snippet = snippet,
                                    source = src,
                                    pubDate = shortDate(curDate)
                                )
                            )
                        }
                    }
                    event = parser.next()
                }

                if (items.isNotEmpty()) {
                    lastNewsItems = items
                    lastNews = items.joinToString("   •   ") { it.title }
                }
                onDone(lastNews)
            } catch (_: Exception) {
                onDone(lastNews)
            }
        }
    }

    private fun cleanHeadline(raw: String): String {
        val idx = raw.lastIndexOf(" - ")
        return if (idx > 12) raw.substring(0, idx).trim() else raw.trim()
    }

    private fun extractSource(raw: String): String {
        val idx = raw.lastIndexOf(" - ")
        return if (idx > 12 && idx + 3 < raw.length) raw.substring(idx + 3).trim() else ""
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        val decoded = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
        return decoded
            .replace("\u00A0", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun shortDate(raw: String): String {
        // e.g. "Sat, 26 Dec 2026 17:30:00 GMT" -> "26 Dec"
        val parts = raw.split(" ")
        return if (parts.size >= 3) "${parts[1]} ${parts[2]}" else raw
    }

    fun httpGet(urlStr: String, timeoutMs: Int = 9000): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android TV)")
        return try {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
