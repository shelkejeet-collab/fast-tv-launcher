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

    private fun fallbackSlides(reason: String = ""): List<FeaturedItem> = listOf(
        FeaturedItem(
            badge = "NEW • UPCOMING",
            title = "नवीन मराठी व हिंदी चित्रपट",
            meta = if (reason.isNotEmpty()) reason else "ZEE5  •  JioHotstar  •  Netflix  •  Prime Video",
            providerName = "ZEE5",
            backdropUrl = "",
            ottKey = "ZEE5"
        ),
        FeaturedItem(
            badge = "NEW SERIES • OTT",
            title = "नवीन वेब सिरीज व शो",
            meta = if (reason.isNotEmpty()) reason else "Press OK to open OTT / Live TV",
            providerName = "JioHotstar",
            backdropUrl = "",
            ottKey = "JioHotstar"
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
                var list = queryDiscover(key, origLang, 5)
                if (list.size < 3 && origLang != "hi%7Cmr") {
                    val extra = queryDiscover(key, "hi%7Cmr", 5)
                    list = (list + extra).distinctBy { it.title }.take(5)
                }
                if (list.isEmpty()) {
                    list = queryTrending(key, 5)
                }
                if (list.isNotEmpty()) {
                    onDone(list)
                } else {
                    onDone(fallbackSlides("TMDB returned 0 items (key len=${key.length})"))
                }
            } catch (e: Exception) {
                val msg = "${e.javaClass.simpleName}: ${e.message?.take(55) ?: "error"}"
                onDone(fallbackSlides("TMDB $msg"))
            }
        }
    }

    // Fetches real HD posters for all 6 OTT cards using clean trending endpoint
    fun fetchOttPosters(onDone: (Map<String, String>) -> Unit) {
        val key = BuildConfig.TMDB_API_KEY.trim()
        if (key.isEmpty()) {
            onDone(emptyMap())
            return
        }
        pool.execute {
            try {
                val url = "https://api.themoviedb.org/3/trending/all/week?api_key=$key"
                val json = JSONObject(WeatherNewsHelper.httpGet(url, 12_000))
                val results = json.optJSONArray("results")
                val imgs = mutableListOf<String>()
                if (results != null) {
                    for (i in 0 until results.length()) {
                        val obj = results.getJSONObject(i)
                        val bp = obj.optString("backdrop_path", "")
                        val pp = obj.optString("poster_path", "")
                        val picked = when {
                            bp.isNotEmpty() && bp != "null" -> bp
                            pp.isNotEmpty() && pp != "null" -> pp
                            else -> ""
                        }
                        if (picked.isNotEmpty()) {
                            imgs.add("https://image.tmdb.org/t/p/w500$picked")
                        }
                        if (imgs.size >= 15) break
                    }
                }
                val keys = listOf("ZEE5", "Hotstar", "Netflix", "Prime", "SmartTube", "Live News")
                val map = mutableMapOf<String, String>()
                keys.forEachIndexed { idx, cardKey ->
                    val imgUrl = imgs.getOrNull(idx + 5) ?: imgs.getOrNull(idx)
                    if (!imgUrl.isNullOrEmpty()) map[cardKey] = imgUrl
                }
                onDone(map)
            } catch (_: Exception) {
                onDone(emptyMap())
            }
        }
    }

    private fun queryDiscover(key: String, origLangEncoded: String, maxCount: Int): List<FeaturedItem> {
        val url = "https://api.themoviedb.org/3/discover/movie" +
            "?api_key=$key&region=IN&sort_by=popularity.desc" +
            "&primary_release_date.gte=2025-01-01" +
            "&primary_release_date.lte=2027-06-30" +
            "&with_original_language=$origLangEncoded&page=1"
        return parseMovieList(WeatherNewsHelper.httpGet(url, 12_000), key, maxCount)
    }

    private fun queryTrending(key: String, maxCount: Int): List<FeaturedItem> {
        val url = "https://api.themoviedb.org/3/trending/movie/week?api_key=$key"
        return parseMovieList(WeatherNewsHelper.httpGet(url, 12_000), key, maxCount)
    }

    private fun parseMovieList(body: String, key: String, maxCount: Int): List<FeaturedItem> {
        val json = JSONObject(body)
        val results = json.optJSONArray("results") ?: return emptyList()
        val list = mutableListOf<FeaturedItem>()
        for (i in 0 until results.length()) {
            if (list.size >= maxCount) break
            val obj = results.getJSONObject(i)
            val title = obj.optString("title").ifEmpty { obj.optString("name") }
            if (title.isEmpty()) continue
            val backdrop = obj.optString("backdrop_path", "")
            val poster = obj.optString("poster_path", "")
            val imagePath = when {
                backdrop.isNotEmpty() && backdrop != "null" -> backdrop
                poster.isNotEmpty() && poster != "null" -> poster
                else -> ""
            }
            if (imagePath.isEmpty()) continue

            val release = obj.optString("release_date", obj.optString("first_air_date", ""))
            val rating = obj.optDouble("vote_average", 0.0)
            val id = obj.optInt("id", -1)
            val provider = if (id > 0) fetchInProvider(id, key) else "OTT"
            val ratingStr = if (rating > 0) "★ ${"%.1f".format(rating)}  •  " else ""
            val meta = "$ratingStr${release.ifEmpty { "2026" }}"
            val badge = if (release > "2026-12-26") "UPCOMING" else "NEW RELEASE"
            val ottKey = when {
                provider.contains("Zee", true) -> "ZEE5"
                provider.contains("Hotstar", true) || provider.contains("Jio", true) -> "JioHotstar"
                provider.contains("Netflix", true) -> "Netflix"
                provider.contains("Prime", true) || provider.contains("Amazon", true) -> "Prime Video"
                else -> "LiveTV"
            }
            list.add(
                FeaturedItem(
                    badge = badge,
                    title = title,
                    meta = meta,
                    providerName = provider,
                    backdropUrl = "https://image.tmdb.org/t/p/w780$imagePath",
                    ottKey = ottKey
                )
            )
        }
        return list
    }

    private fun fetchInProvider(movieId: Int, apiKey: String): String {
        return try {
            val url = "https://api.themoviedb.org/3/movie/$movieId/watch/providers?api_key=$apiKey"
            val inObj = JSONObject(WeatherNewsHelper.httpGet(url, 6000))
                .optJSONObject("results")?.optJSONObject("IN")
            val flat = inObj?.optJSONArray("flatrate")
            if (flat != null && flat.length() > 0) {
                flat.getJSONObject(0).optString("provider_name", "Upcoming")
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
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android TV)")
                val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                conn.disconnect()
                onDone(bmp)
            } catch (_: Exception) {
                onDone(null)
            }
        }
    }
}
