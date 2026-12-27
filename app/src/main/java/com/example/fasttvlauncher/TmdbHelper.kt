package com.example.fasttvlauncher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class FeaturedItem(
    val badge: String,
    val title: String,
    val meta: String,
    val providerName: String,
    val backdropUrl: String,
    val ottKey: String
)

object TmdbHelper {
    private val pool = Executors.newSingleThreadExecutor()

    // Family-safe mainstream Indian OTT provider IDs on TMDB:
    // 8=Netflix, 119=Prime Video, 122=Hotstar, 2336=JioHotstar, 232=ZEE5, 237=SonyLIV, 220=JioCinema
    private const val SAFE_IN_PROVIDERS = "8|119|122|2336|232|237|220"

    // Strict 18+ / adult / softcore keyword blocklist (checked on title, original_title, overview, provider)
    private val BLOCKED_KEYWORDS = listOf(
        "ullu", "charmsukh", "altbalaji", "altt", "kooku", "primeshots", "prime shots",
        "fliz", "hunters", "besharams", "moodx", "mastram", "gandii baat", "gandi baat",
        "palang", "bhabhi", "erotic", "uncut", "xxx", "porn", "nsfw", "softcore",
        "adult", "18+", "seduct", "lust", "steamy", "sex ", "sexy", "nude", "nudity",
        "kama", "kamasutra", "hot web", "bold", "intimate", "escort", "brothel", "stripper",
        "playboy", "hentai", "r-rated", "nc-17"
    )

    // Blocked TMDB TV/Movie genres (10767=Talk not needed, etc. - keep core entertainment only)
    private val BLOCKED_NETWORK_NAMES = listOf(
        "ullu", "altbalaji", "altt", "kooku", "primeshots", "fliz", "hunters",
        "besharams", "moodx", "nuefliks", "wow originals", "rabbit", "cineprime", "voovi"
    )

    private val FALLBACK_SLIDES = listOf(
        FeaturedItem(
            badge = "NEW • UPCOMING",
            title = "नवीन मराठी व हिंदी चित्रपट",
            meta = "ZEE5  •  JioHotstar  •  Netflix  •  Prime Video",
            providerName = "ZEE5",
            backdropUrl = "",
            ottKey = "ZEE5"
        ),
        FeaturedItem(
            badge = "WEB SERIES • OTT",
            title = "लोकप्रिय फॅमिली वेब सिरीज",
            meta = "Press OK to open OTT / Live TV",
            providerName = "JioHotstar",
            backdropUrl = "",
            ottKey = "JioHotstar"
        ),
        FeaturedItem(
            badge = "LIVE TV • HD",
            title = "मराठी व हिंदी लाइव्ह टीव्ही",
            meta = "★ Favorites  •  Zero Ads  •  Press OK",
            providerName = "Live TV",
            backdropUrl = "",
            ottKey = "LiveTV"
        )
    )

    private fun isFamilySafe(obj: JSONObject, providerName: String = ""): Boolean {
        if (obj.optBoolean("adult", false)) return false

        val text = listOf(
            obj.optString("title", ""),
            obj.optString("name", ""),
            obj.optString("original_title", ""),
            obj.optString("original_name", ""),
            obj.optString("overview", ""),
            providerName
        ).joinToString(" ").lowercase()

        for (kw in BLOCKED_KEYWORDS) {
            if (text.contains(kw)) return false
        }
        val provLow = providerName.lowercase()
        for (net in BLOCKED_NETWORK_NAMES) {
            if (provLow.contains(net)) return false
        }
        return true
    }

    private fun isSafeProviderName(providerName: String): Boolean {
        if (providerName.isBlank()) return false
        val low = providerName.lowercase()
        for (net in BLOCKED_NETWORK_NAMES) {
            if (low.contains(net)) return false
        }
        return true
    }

    private fun mapOttKey(provider: String): String = when {
        provider.contains("Zee", true) -> "ZEE5"
        provider.contains("Hotstar", true) || provider.contains("Jio", true) -> "JioHotstar"
        provider.contains("Netflix", true) -> "Netflix"
        provider.contains("Prime", true) || provider.contains("Amazon", true) -> "Prime Video"
        else -> "LiveTV"
    }

    fun fetchFeatured(langPref: String, onDone: (List<FeaturedItem>) -> Unit) {
        val key = BuildConfig.TMDB_API_KEY.trim()
        if (key.isEmpty()) {
            onDone(FALLBACK_SLIDES)
            return
        }
        pool.execute {
            try {
                val origLang = when (langPref) {
                    "Marathi" -> "mr"
                    "Hindi" -> "hi"
                    "EN" -> "en"
                    else -> "hi|mr"
                }

                val list = mutableListOf<FeaturedItem>()
                val seenTitles = mutableSetOf<String>()

                // 1) Top 5 Family-Safe Indian Web Series (ONLY mainstream OTT providers)
                try {
                    val tvUrl = "https://api.themoviedb.org/3/discover/tv" +
                        "?api_key=$key&include_adult=false&watch_region=IN" +
                        "&with_watch_providers=$SAFE_IN_PROVIDERS" +
                        "&with_original_language=$origLang" +
                        "&sort_by=popularity.desc&vote_count.gte=5&page=1"
                    val tvResults = JSONObject(WeatherNewsHelper.httpGet(tvUrl, 9_000)).optJSONArray("results")
                    if (tvResults != null) {
                        var added = 0
                        for (i in 0 until tvResults.length()) {
                            if (added >= 5) break
                            val obj = tvResults.getJSONObject(i)
                            val title = obj.optString("name"); if (title.isEmpty()) continue
                            val backdrop = obj.optString("backdrop_path", "")
                            if (backdrop.isEmpty() || !isFamilySafe(obj)) continue
                            if (!seenTitles.add(title.lowercase())) continue

                            val id = obj.optInt("id", -1)
                            val provider = if (id > 0) fetchInProvider(id, key, isTv = true) else "OTT"
                            if (!isSafeProviderName(provider)) continue

                            val airDate = obj.optString("first_air_date", "")
                            val rating = obj.optDouble("vote_average", 0.0)
                            val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)} • " else ""
                            list.add(
                                FeaturedItem(
                                    badge = "WEB SERIES #${added + 1}",
                                    title = title,
                                    meta = "$ratingStr${airDate.ifEmpty { "Series" }} • $provider",
                                    providerName = provider,
                                    backdropUrl = "https://image.tmdb.org/t/p/w780$backdrop",
                                    ottKey = mapOttKey(provider)
                                )
                            )
                            added++
                        }
                    }
                } catch (_: Exception) {
                }

                // 2) Trending on OTT (movies from mainstream providers, U/UA safe)
                try {
                    val trendUrl = "https://api.themoviedb.org/3/discover/movie" +
                        "?api_key=$key&include_adult=false&watch_region=IN" +
                        "&with_watch_providers=$SAFE_IN_PROVIDERS" +
                        "&certification_country=IN&certification.lte=UA" +
                        "&with_original_language=$origLang" +
                        "&sort_by=popularity.desc&vote_count.gte=5&page=1"
                    val results = JSONObject(WeatherNewsHelper.httpGet(trendUrl, 9_000)).optJSONArray("results")
                    if (results != null) {
                        var added = 0
                        for (i in 0 until results.length()) {
                            if (added >= 4) break
                            val obj = results.getJSONObject(i)
                            val title = obj.optString("title"); if (title.isEmpty()) continue
                            val backdrop = obj.optString("backdrop_path", "")
                            if (backdrop.isEmpty() || !isFamilySafe(obj)) continue
                            if (!seenTitles.add(title.lowercase())) continue

                            val id = obj.optInt("id", -1)
                            val provider = if (id > 0) fetchInProvider(id, key, isTv = false) else "OTT"
                            if (!isSafeProviderName(provider)) continue

                            val release = obj.optString("release_date", "")
                            val rating = obj.optDouble("vote_average", 0.0)
                            val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)} • " else ""
                            list.add(
                                FeaturedItem(
                                    badge = "TRENDING ON OTT",
                                    title = title,
                                    meta = "$ratingStr${release.ifEmpty { "Movie" }} • $provider",
                                    providerName = provider,
                                    backdropUrl = "https://image.tmdb.org/t/p/w780$backdrop",
                                    ottKey = mapOttKey(provider)
                                )
                            )
                            added++
                        }
                    }
                } catch (_: Exception) {
                }

                // 3) New / Upcoming Family-Safe Movies (U/UA certification)
                try {
                    val newUrl = "https://api.themoviedb.org/3/discover/movie" +
                        "?api_key=$key&include_adult=false&region=IN" +
                        "&certification_country=IN&certification.lte=UA" +
                        "&with_original_language=$origLang" +
                        "&sort_by=primary_release_date.desc&page=1"
                    val results = JSONObject(WeatherNewsHelper.httpGet(newUrl, 9_000)).optJSONArray("results")
                    if (results != null) {
                        var added = 0
                        for (i in 0 until results.length()) {
                            if (added >= 3) break
                            val obj = results.getJSONObject(i)
                            val title = obj.optString("title"); if (title.isEmpty()) continue
                            val backdrop = obj.optString("backdrop_path", "")
                            if (backdrop.isEmpty() || !isFamilySafe(obj)) continue
                            if (!seenTitles.add(title.lowercase())) continue

                            val id = obj.optInt("id", -1)
                            val provider = if (id > 0) fetchInProvider(id, key, isTv = false) else "Coming Soon"
                            if (!isSafeProviderName(provider)) continue

                            val release = obj.optString("release_date", "")
                            val rating = obj.optDouble("vote_average", 0.0)
                            val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)} • " else ""
                            list.add(
                                FeaturedItem(
                                    badge = "NEW MOVIE",
                                    title = title,
                                    meta = "$ratingStr${release.ifEmpty { "2026" }} • $provider",
                                    providerName = provider,
                                    backdropUrl = "https://image.tmdb.org/t/p/w780$backdrop",
                                    ottKey = mapOttKey(provider)
                                )
                            )
                            added++
                        }
                    }
                } catch (_: Exception) {
                }

                onDone(if (list.isNotEmpty()) list else FALLBACK_SLIDES)
            } catch (_: Exception) {
                onDone(FALLBACK_SLIDES)
            }
        }
    }

    fun fetchOttPosters(onDone: (Map<String, String>) -> Unit) {
        val key = BuildConfig.TMDB_API_KEY.trim()
        if (key.isEmpty()) {
            onDone(emptyMap())
            return
        }
        pool.execute {
            val map = mutableMapOf<String, String>()
            val usedBackdrops = mutableSetOf<String>()

            val specs = listOf(
                "ZEE5" to listOf("232"),
                "Hotstar" to listOf("122", "2336", "337"),
                "Netflix" to listOf("8"),
                "Prime" to listOf("119")
            )

            for ((label, ids) in specs) {
                val found = findPosterForProviders(key, ids, usedBackdrops)
                if (found.isNotEmpty()) {
                    map[label] = found
                    usedBackdrops.add(found)
                }
            }

            // Fill ALL missing cards (Hotstar, SmartTube, Live News, etc.) with unique family-safe HD backdrops
            val allKeys = listOf("ZEE5", "Hotstar", "Netflix", "Prime", "SmartTube", "Live News")
            val missing = allKeys.filter { !map.containsKey(it) }
            if (missing.isNotEmpty()) {
                val fallbackEndpoints = listOf(
                    "https://api.themoviedb.org/3/trending/all/week?api_key=$key&include_adult=false",
                    "https://api.themoviedb.org/3/discover/movie?api_key=$key&include_adult=false&region=IN&with_original_language=hi|mr&sort_by=popularity.desc&page=1",
                    "https://api.themoviedb.org/3/discover/tv?api_key=$key&include_adult=false&watch_region=IN&with_watch_providers=$SAFE_IN_PROVIDERS&sort_by=popularity.desc&page=1"
                )
                var mi = 0
                for (ep in fallbackEndpoints) {
                    if (mi >= missing.size) break
                    try {
                        val arr = JSONObject(WeatherNewsHelper.httpGet(ep, 7_000)).optJSONArray("results") ?: continue
                        for (i in 0 until arr.length()) {
                            if (mi >= missing.size) break
                            val obj = arr.getJSONObject(i)
                            if (!isFamilySafe(obj)) continue
                            val bp = obj.optString("backdrop_path", "")
                            if (bp.isEmpty()) continue
                            val full = "https://image.tmdb.org/t/p/w500$bp"
                            if (usedBackdrops.contains(full)) continue
                            map[missing[mi]] = full
                            usedBackdrops.add(full)
                            mi++
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            // Mirror keys so alternate names always resolve
            map["Hotstar"]?.let { map["JioHotstar"] = it }
            map["Prime"]?.let { map["Prime Video"] = it }
            map["Live News"]?.let { map["LiveNews"] = it }

            onDone(map)
        }
    }
    private fun findPosterForProviders(
        key: String,
        providerIds: List<String>,
        used: Set<String>
    ): String {
        for (pid in providerIds) {
            for (kind in listOf("movie", "tv")) {
                try {
                    val url = "https://api.themoviedb.org/3/discover/$kind" +
                        "?api_key=$key&include_adult=false&watch_region=IN" +
                        "&with_watch_providers=$pid&sort_by=popularity.desc&page=1"
                    val arr = JSONObject(WeatherNewsHelper.httpGet(url, 7_000)).optJSONArray("results") ?: continue
                    val limit = minOf(arr.length(), 10)
                    for (i in 0 until limit) {
                        val obj = arr.getJSONObject(i)
                        if (!isFamilySafe(obj)) continue
                        val bp = obj.optString("backdrop_path", "")
                        if (bp.isEmpty()) continue
                        val full = "https://image.tmdb.org/t/p/w500$bp"
                        if (!used.contains(full)) return full
                    }
                } catch (_: Exception) {
                }
            }
        }
        return ""
    }

    private fun fetchInProvider(id: Int, apiKey: String, isTv: Boolean): String {
        return try {
            val type = if (isTv) "tv" else "movie"
            val url = "https://api.themoviedb.org/3/$type/$id/watch/providers?api_key=$apiKey"
            val inObj = JSONObject(WeatherNewsHelper.httpGet(url, 6_000))
                .optJSONObject("results")?.optJSONObject("IN")
            val flat = inObj?.optJSONArray("flatrate")
            if (flat != null && flat.length() > 0) {
                flat.getJSONObject(0).optString("provider_name", "Coming Soon")
            } else {
                "Coming Soon"
            }
        } catch (_: Exception) {
            "Coming Soon"
        }
    }

    fun loadBitmap(urlStr: String, onDone: (Bitmap?) -> Unit) {
        if (urlStr.isEmpty()) {
            onDone(null)
            return
        }
        pool.execute {
            try {
                val conn = URL(urlStr).openConnection() as HttpURLConnection
                conn.connectTimeout = 7000
                conn.readTimeout = 7000
                val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                conn.disconnect()
                onDone(bmp)
            } catch (_: Exception) {
                onDone(null)
            }
        }
    }
}
