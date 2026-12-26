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

    private fun fallbackSlides(reason: String = ""): List<FeaturedItem> {
        val hint = if (reason.isNotBlank()) reason else "ZEE5  •  JioHotstar  •  Netflix  •  Prime Video"
        return listOf(
            FeaturedItem(
                badge = "TOP 5 • WEB SERIES",
                title = "नवीन वेब सिरीज व शो",
                meta = hint,
                providerName = "JioHotstar",
                backdropUrl = "",
                ottKey = "JioHotstar"
            ),
            FeaturedItem(
                badge = "TRENDING ON OTT",
                title = "नवीन मराठी व हिंदी चित्रपट",
                meta = if (reason.isNotBlank()) reason else "Press OK to open OTT / Live TV",
                providerName = "Netflix",
                backdropUrl = "",
                ottKey = "Netflix"
            ),
            FeaturedItem(
                badge = "LIVE TV • SD FULL",
                title = "मराठी व हिंदी लाइव्ह टीव्ही",
                meta = "★ Favorites  •  Zero Ads  •  Press OK",
                providerName = "Live TV",
                backdropUrl = "",
                ottKey = "LiveTV"
            )
        )
    }

    fun fetchFeatured(langPref: String, onDone: (List<FeaturedItem>) -> Unit) {
        val key = BuildConfig.TMDB_API_KEY.trim()
        if (key.isEmpty()) {
            onDone(fallbackSlides("TMDB_API_KEY empty (len=0) — GitHub Secret तपासा"))
            return
        }
        pool.execute {
            try {
                val origLang = when (langPref) {
                    "Marathi" -> "mr"
                    "Hindi" -> "hi"
                    "EN" -> "en"
                    else -> "hi%7Cmr"
                }

                val list = mutableListOf<FeaturedItem>()
                val seenTitles = mutableSetOf<String>()

                // 1) Top 5 New / Popular Web Series (India / Hindi + Marathi + fallback Trending TV)
                val tvList = fetchTopWebSeries(key, origLang, seenTitles, maxCount = 5)
                list.addAll(tvList)

                // 2) Trending on OTT (movies & shows trending this week)
                val trendingList = fetchTrendingOnOtt(key, seenTitles, maxCount = 4)
                list.addAll(trendingList)

                // 3) New / Popular Marathi & Hindi Movies
                val movieList = fetchNewMovies(key, origLang, seenTitles, maxCount = 3)
                list.addAll(movieList)

                onDone(if (list.isNotEmpty()) list else fallbackSlides("TMDB मधून स्लाईड्स आल्या नाहीत"))
            } catch (e: Exception) {
                onDone(fallbackSlides("TMDB error: ${e.javaClass.simpleName}"))
            }
        }
    }

    private fun fetchTopWebSeries(
        key: String,
        origLang: String,
        seen: MutableSet<String>,
        maxCount: Int
    ): List<FeaturedItem> {
        val out = mutableListOf<FeaturedItem>()
        val urls = listOf(
            "https://api.themoviedb.org/3/discover/tv?api_key=$key&watch_region=IN&sort_by=popularity.desc&with_original_language=$origLang&page=1",
            "https://api.themoviedb.org/3/trending/tv/week?api_key=$key&region=IN"
        )
        for (url in urls) {
            if (out.size >= maxCount) break
            try {
                val results = JSONObject(WeatherNewsHelper.httpGet(url, 9000)).optJSONArray("results") ?: continue
                for (i in 0 until results.length()) {
                    if (out.size >= maxCount) break
                    val obj = results.getJSONObject(i)
                    val title = obj.optString("name").ifEmpty { obj.optString("original_name") }.trim()
                    if (title.isEmpty() || !seen.add(title.lowercase())) continue
                    val backdrop = obj.optString("backdrop_path", "")
                    if (backdrop.isEmpty()) continue
                    val date = obj.optString("first_air_date", "")
                    val rating = obj.optDouble("vote_average", 0.0)
                    val id = obj.optInt("id", -1)
                    val provider = if (id > 0) fetchInProvider(id, "tv", key) else "OTT"
                    val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)}  •  " else ""
                    val rank = out.size + 1
                    out.add(
                        FeaturedItem(
                            badge = "WEB SERIES #$rank",
                            title = title,
                            meta = "$ratingStr${date.ifEmpty { "2026" }}  •  $provider",
                            providerName = provider,
                            backdropUrl = "https://image.tmdb.org/t/p/w780$backdrop",
                            ottKey = mapOttKey(provider)
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    private fun fetchTrendingOnOtt(
        key: String,
        seen: MutableSet<String>,
        maxCount: Int
    ): List<FeaturedItem> {
        val out = mutableListOf<FeaturedItem>()
        try {
            val url = "https://api.themoviedb.org/3/trending/all/week?api_key=$key&region=IN"
            val results = JSONObject(WeatherNewsHelper.httpGet(url, 9000)).optJSONArray("results") ?: return out
            for (i in 0 until results.length()) {
                if (out.size >= maxCount) break
                val obj = results.getJSONObject(i)
                val mediaType = obj.optString("media_type", "movie")
                if (mediaType != "movie" && mediaType != "tv") continue
                val title = (if (mediaType == "tv") obj.optString("name") else obj.optString("title")).trim()
                if (title.isEmpty() || !seen.add(title.lowercase())) continue
                val backdrop = obj.optString("backdrop_path", "")
                if (backdrop.isEmpty()) continue
                val date = if (mediaType == "tv") obj.optString("first_air_date", "") else obj.optString("release_date", "")
                val rating = obj.optDouble("vote_average", 0.0)
                val id = obj.optInt("id", -1)
                val provider = if (id > 0) fetchInProvider(id, mediaType, key) else "OTT"
                val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)}  •  " else ""
                val kind = if (mediaType == "tv") "Web Series" else "Movie"
                out.add(
                    FeaturedItem(
                        badge = "TRENDING ON OTT",
                        title = title,
                        meta = "$ratingStr$kind  •  ${date.ifEmpty { "2026" }}  •  $provider",
                        providerName = provider,
                        backdropUrl = "https://image.tmdb.org/t/p/w780$backdrop",
                        ottKey = mapOttKey(provider)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun fetchNewMovies(
        key: String,
        origLang: String,
        seen: MutableSet<String>,
        maxCount: Int
    ): List<FeaturedItem> {
        val out = mutableListOf<FeaturedItem>()
        try {
            val url = "https://api.themoviedb.org/3/discover/movie" +
                "?api_key=$key&region=IN&sort_by=popularity.desc" +
                "&with_original_language=$origLang&page=1"
            val results = JSONObject(WeatherNewsHelper.httpGet(url, 9000)).optJSONArray("results") ?: return out
            for (i in 0 until results.length()) {
                if (out.size >= maxCount) break
                val obj = results.getJSONObject(i)
                val title = obj.optString("title").trim()
                if (title.isEmpty() || !seen.add(title.lowercase())) continue
                val backdrop = obj.optString("backdrop_path", "")
                if (backdrop.isEmpty()) continue
                val release = obj.optString("release_date", "")
                val rating = obj.optDouble("vote_average", 0.0)
                val id = obj.optInt("id", -1)
                val provider = if (id > 0) fetchInProvider(id, "movie", key) else "OTT"
                val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)}  •  " else ""
                val badge = if (release > "2026-12-26") "UPCOMING MOVIE" else "NEW RELEASE"
                out.add(
                    FeaturedItem(
                        badge = badge,
                        title = title,
                        meta = "$ratingStr${release.ifEmpty { "2026" }}",
                        providerName = provider,
                        backdropUrl = "https://image.tmdb.org/t/p/w780$backdrop",
                        ottKey = mapOttKey(provider)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun fetchOttPosters(onDone: (Map<String, String>) -> Unit) {
        val key = BuildConfig.TMDB_API_KEY.trim()
        if (key.isEmpty()) {
            onDone(emptyMap())
            return
        }
        pool.execute {
            val map = mutableMapOf<String, String>()
            val providers = listOf(
                "ZEE5" to listOf("232"),
                "Hotstar" to listOf("122", "2336", "337"),
                "Netflix" to listOf("8"),
                "Prime" to listOf("119")
            )
            for ((name, pids) in providers) {
                var found = ""
                for (pid in pids) {
                    if (found.isNotEmpty()) break
                    for (type in listOf("movie", "tv")) {
                        if (found.isNotEmpty()) break
                        try {
                            val url = "https://api.themoviedb.org/3/discover/$type" +
                                "?api_key=$key&watch_region=IN&with_watch_providers=$pid&sort_by=popularity.desc&page=1"
                            val results = JSONObject(WeatherNewsHelper.httpGet(url, 8000)).optJSONArray("results") ?: continue
                            for (i in 0 until minOf(results.length(), 10)) {
                                val b = results.getJSONObject(i).optString("backdrop_path", "")
                                if (b.isNotEmpty()) {
                                    found = "https://image.tmdb.org/t/p/w500$b"
                                    break
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
                if (found.isNotEmpty()) map[name] = found
            }
            try {
                val url = "https://api.themoviedb.org/3/trending/all/week?api_key=$key&region=IN"
                val results = JSONObject(WeatherNewsHelper.httpGet(url, 8000)).optJSONArray("results")
                if (results != null) {
                    val paths = mutableListOf<String>()
                    for (i in 0 until minOf(results.length(), 12)) {
                        val b = results.getJSONObject(i).optString("backdrop_path", "")
                        if (b.isNotEmpty()) paths.add("https://image.tmdb.org/t/p/w500$b")
                    }
                    if (paths.size >= 1) map["SmartTube"] = paths[0]
                    if (paths.size >= 2) map["Live News"] = paths[1]
                    if (!map.containsKey("Hotstar") && paths.size >= 3) map["Hotstar"] = paths[2]
                }
            } catch (_: Exception) {
            }
            onDone(map)
        }
    }

    private fun fetchInProvider(id: Int, mediaType: String, apiKey: String): String {
        return try {
            val url = "https://api.themoviedb.org/3/$mediaType/$id/watch/providers?api_key=$apiKey"
            val inObj = JSONObject(WeatherNewsHelper.httpGet(url, 6000))
                .optJSONObject("results")?.optJSONObject("IN")
            val flat = inObj?.optJSONArray("flatrate")
            if (flat != null && flat.length() > 0) {
                flat.getJSONObject(0).optString("provider_name", "OTT")
            } else {
                "Coming Soon"
            }
        } catch (_: Exception) {
            "Coming Soon"
        }
    }

    private fun mapOttKey(provider: String): String = when {
        provider.contains("Zee", true) -> "ZEE5"
        provider.contains("Hotstar", true) || provider.contains("Jio", true) -> "JioHotstar"
        provider.contains("Netflix", true) -> "Netflix"
        provider.contains("Prime", true) || provider.contains("Amazon", true) -> "Prime Video"
        else -> "LiveTV"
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
