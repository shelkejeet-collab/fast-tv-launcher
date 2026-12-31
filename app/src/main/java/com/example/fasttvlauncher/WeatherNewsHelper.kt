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
        // --- v2.9: All-City / Indian PIN / Global ZIP Search + Detailed Weather ---
    data class CityResult(
        val displayName: String,
        val shortName: String,
        val lat: Double,
        val lon: Double
    )

    data class DetailedWeather(
        val city: String,
        val tempC: Int,
        val feelsLikeC: Int,
        val humidity: Int,
        val windKmh: Int,
        val minC: Int,
        val maxC: Int,
        val icon: String,
        val desc: String
    )

    fun searchCitiesOrPin(rawQuery: String, cb: (List<CityResult>) -> Unit) {
        val q = rawQuery.trim()
        if (q.isEmpty()) {
            cb(emptyList())
            return
        }
        Thread {
            val out = mutableListOf<CityResult>()
            try {
                if (Regex("^\\d{6}$").matches(q)) {
                    // 1) Indian 6-digit PIN code via India Post API -> geocode via Open-Meteo
                    val pinBody = httpGet("https://api.postalpincode.in/pincode/$q")
                    val arr = org.json.JSONArray(pinBody)
                    val poArr = arr.optJSONObject(0)?.optJSONArray("PostOffice")
                    if (poArr != null && poArr.length() > 0) {
                        val po = poArr.optJSONObject(0)
                        val poName = po?.optString("Name", "") ?: ""
                        val block = po?.optString("Block", "") ?: ""
                        val dist = po?.optString("District", "") ?: ""
                        val state = po?.optString("State", "") ?: ""
                        val lookup = when {
                            block.isNotBlank() && !block.equals("NA", true) -> block
                            dist.isNotBlank() -> dist
                            else -> poName
                        }
                        val found = geocodeOpenMeteo(lookup, 3)
                            .ifEmpty { geocodeOpenMeteo(dist, 3) }
                        if (found.isNotEmpty()) {
                            val first = found.first()
                            val label = listOf(poName, dist, state).filter { it.isNotBlank() }.joinToString(", ")
                            out.add(CityResult("$label ($q)", poName.ifBlank { first.shortName }, first.lat, first.lon))
                        }
                    }
                }

                // 2) Global ZIP/postal code fallback via Nominatim
                if (out.isEmpty() && q.any { it.isDigit() } && q.length in 3..10) {
                    val enc = java.net.URLEncoder.encode(q, "UTF-8")
                    val body = httpGet("https://nominatim.openstreetmap.org/search?postalcode=$enc&format=json&limit=5")
                    val arr = org.json.JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val disp = o.optString("display_name", "")
                        val lat = o.optString("lat").toDoubleOrNull() ?: continue
                        val lon = o.optString("lon").toDoubleOrNull() ?: continue
                        val short = disp.substringBefore(",").trim().ifBlank { q }
                        out.add(CityResult(disp, short, lat, lon))
                    }
                }

                // 3) Standard city / town / village name search via Open-Meteo
                if (out.isEmpty()) {
                    out.addAll(geocodeOpenMeteo(q, 8))
                }
            } catch (_: Exception) {}
            cb(out)
        }.start()
    }

    private fun geocodeOpenMeteo(name: String, count: Int): List<CityResult> {
        val out = mutableListOf<CityResult>()
        if (name.isBlank()) return out
        return try {
            val enc = java.net.URLEncoder.encode(name, "UTF-8")
            val body = httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$enc&count=$count&language=en&format=json")
            val results = org.json.JSONObject(body).optJSONArray("results") ?: return out
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                val n = o.optString("name", "")
                val a1 = o.optString("admin1", "")
                val c = o.optString("country", "")
                val lat = o.optDouble("latitude", Double.NaN)
                val lon = o.optDouble("longitude", Double.NaN)
                if (n.isBlank() || lat.isNaN() || lon.isNaN()) continue
                val disp = listOf(n, a1, c).filter { it.isNotBlank() }.joinToString(", ")
                out.add(CityResult(disp, n, lat, lon))
            }
            out
        } catch (_: Exception) {
            out
        }
    }

    fun fetchDetailedWeather(
        cityName: String,
        lat: Double,
        lon: Double,
        lang: String,
        cb: (DetailedWeather?) -> Unit
    ) {
        Thread {
            val result = try {
                val url = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
                val obj = org.json.JSONObject(httpGet(url))
                val cur = obj.optJSONObject("current") ?: return@Thread cb(null)
                val daily = obj.optJSONObject("daily")
                val code = cur.optInt("weather_code", 0)
                val (ico, d) = wmoIconDesc(code, lang)
                DetailedWeather(
                    city = cityName,
                    tempC = Math.round(cur.optDouble("temperature_2m", 0.0)).toInt(),
                    feelsLikeC = Math.round(cur.optDouble("apparent_temperature", 0.0)).toInt(),
                    humidity = cur.optInt("relative_humidity_2m", 0),
                    windKmh = Math.round(cur.optDouble("wind_speed_10m", 0.0)).toInt(),
                    minC = Math.round(daily?.optJSONArray("temperature_2m_min")?.optDouble(0, 0.0) ?: 0.0).toInt(),
                    maxC = Math.round(daily?.optJSONArray("temperature_2m_max")?.optDouble(0, 0.0) ?: 0.0).toInt(),
                    icon = ico,
                    desc = d
                )
            } catch (_: Exception) {
                null
            }
            cb(result)
        }.start()
    }

    private fun wmoIconDesc(code: Int, lang: String): Pair<String, String> {
        fun pick(mr: String, hi: String, en: String) = when (lang) {
            AppLang.HI -> hi
            AppLang.EN -> en
            else -> mr
        }
        return when (code) {
            0 -> "☀️" to pick("स्वच्छ आकाश", "साफ आसमान", "Clear Sky")
            1, 2 -> "🌤️" to pick("अंशतः ढगाळ", "आंशिक बादल", "Partly Cloudy")
            3 -> "☁️" to pick("ढगाळ वातावरण", "घने बादल", "Overcast")
            45, 48 -> "🌫️" to pick("धुके", "कोहरा", "Foggy")
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> "🌧️" to pick("पाऊस", "बारिश", "Rain")
            71, 73, 75, 85, 86 -> "❄️" to pick("हिमवर्षाव", "बर्फबारी", "Snow")
            95, 96, 99 -> "⛈️" to pick("वादळी पाऊस", "आंधी-तूफान", "Thunderstorm")
            else -> "🌡️" to pick("सामान्य", "सामान्य", "Normal")
        }
    }
   
   
}
