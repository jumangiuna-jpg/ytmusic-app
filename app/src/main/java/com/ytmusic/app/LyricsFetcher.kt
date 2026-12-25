package com.ytmusic.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

class LyricsFetcher {
    private val client = OkHttpClient()

    suspend fun fetchLyrics(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        try {
            val qTitle = URLEncoder.encode(title, "UTF-8")
            val qArtist = URLEncoder.encode(artist, "UTF-8")
            val url = "https://lrclib.net/api/get?track_name=$qTitle&artist_name=$qArtist"
            val req = Request.Builder().url(url).header("User-Agent", "YTMusicApp/1.0").build()
            val resp = client.newCall(req).execute()
            if (!resp.isSuccessful) return@withContext null
            val json = JSONObject(resp.body?.string() ?: return@withContext null)
            json.optString("plainLyrics").takeIf { it.isNotBlank() }
                ?: json.optString("syncedLyrics").takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }
}
