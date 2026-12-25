package com.ytmusic.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class LyricsFetcher {
    private val client = OkHttpClient()

    suspend fun fetchLyrics(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        try {
            val cleanTitle = title.replace(Regex("\\(.*?\\)|\\[.*?\\]"), "").trim()
            val qTitle = URLEncoder.encode(cleanTitle, "UTF-8")
            val qArtist = URLEncoder.encode(artist, "UTF-8")
            val urls = listOf(
                "https://lrclib.net/api/get?track_name=$qTitle&artist_name=$qArtist",
                "https://lrclib.net/api/search?q=$qTitle%20$qArtist"
            )
            for (u in urls) {
                val req = Request.Builder().url(u).header("User-Agent", "YTMusicNativeApp/3.0").build()
                val resp = client.newCall(req).execute()
                if (!resp.isSuccessful) continue
                val raw = resp.body?.string() ?: continue
                if (u.contains("/api/get")) {
                    val json = JSONObject(raw)
                    val text = json.optString("plainLyrics").ifBlank { json.optString("syncedLyrics") }
                    if (text.isNotBlank()) return@withContext text
                } else {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val text = o.optString("plainLyrics").ifBlank { o.optString("syncedLyrics") }
                        if (text.isNotBlank()) return@withContext text
                    }
                }
            }
        } catch (_: Exception) {}
        null
    }
}
