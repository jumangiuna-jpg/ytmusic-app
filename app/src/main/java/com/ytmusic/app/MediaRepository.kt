package com.ytmusic.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.TimeUnit

data class Track(
    val videoId: String,
    val title: String,
    val uploader: String,
    val thumbnail: String,
    val duration: Int
)

data class StreamData(
    val audioUrl: String?,
    val videoUrl: String?,
    val title: String,
    val uploader: String,
    val thumbnail: String,
    val duration: Int
)

class MediaRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val defaultInstances = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee",
        "https://piped-api.lunar.icu",
        "https://pipedapi.drgns.space",
        "https://pipedapi.reallyaweso.me",
        "https://pipedapi.leptons.xyz"
    )

    init {
        try {
            NewPipe.init(DownloaderImpl(context))
        } catch (_: Exception) {}
    }

    private fun getInstances(): List<String> {
        val prefs = context.getSharedPreferences("extensions", Context.MODE_PRIVATE)
        val custom = prefs.getString("custom_server", "")?.trim().orEmpty()
        return if (custom.startsWith("http")) listOf(custom) + defaultInstances else defaultInstances
    }

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        for (base in getInstances()) {
            try {
                val url = "$base/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}&filter=music_songs"
                val res = client.newCall(Request.Builder().url(url).build()).execute()
                if (!res.isSuccessful) continue
                val json = JSONObject(res.body?.string() ?: continue)
                val items = json.optJSONArray("items") ?: JSONArray()
                val out = mutableListOf<Track>()
                for (i in 0 until items.length()) {
                    val o = items.getJSONObject(i)
                    val rawUrl = o.optString("url", "")
                    if (!rawUrl.contains("watch?v=")) continue
                    val vid = rawUrl.substringAfter("watch?v=").substringBefore("&")
                    out.add(
                        Track(
                            videoId = vid,
                            title = o.optString("title", "Sin título"),
                            uploader = o.optString("uploaderName", "Desconocido"),
                            thumbnail = o.optString("thumbnail", ""),
                            duration = o.optInt("duration", 0)
                        )
                    )
                }
                if (out.isNotEmpty()) return@withContext out
            } catch (_: Exception) {}
        }

        // Respaldo NewPipeExtractor
        try {
            val extractor = ServiceList.YouTube.getSearchExtractor(query)
            extractor.fetchPage()
            return@withContext extractor.initialPage.items.mapNotNull { item ->
                val u = item.url
                if (!u.contains("watch?v=")) null else {
                    val vid = u.substringAfter("watch?v=").substringBefore("&")
                    Track(
                        videoId = vid,
                        title = item.name ?: "Sin título",
                        uploader = "",
                        thumbnail = item.thumbnails.firstOrNull()?.url ?: "",
                        duration = 0
                    )
                }
            }
        } catch (_: Exception) {}
        emptyList()
    }

    suspend fun getStreams(videoId: String): StreamData? = withContext(Dispatchers.IO) {
        for (base in getInstances()) {
            try {
                val res = client.newCall(Request.Builder().url("$base/streams/$videoId").build()).execute()
                if (!res.isSuccessful) continue
                val o = JSONObject(res.body?.string() ?: continue)

                var bestAudio: String? = null
                val audios = o.optJSONArray("audioStreams") ?: JSONArray()
                var bestBitrate = -1
                for (i in 0 until audios.length()) {
                    val a = audios.getJSONObject(i)
                    val u = a.optString("url", "")
                    val mime = a.optString("mimeType", "")
                    val br = a.optInt("bitrate", 0)
                    if (u.isNotBlank() && (mime.contains("mp4") || mime.contains("m4a") || bestAudio == null)) {
                        if (br > bestBitrate || (mime.contains("mp4") && bestBitrate == -1)) {
                            bestBitrate = br
                            bestAudio = u
                        }
                    }
                }

                var bestVideo: String? = null
                val videos = o.optJSONArray("videoStreams") ?: JSONArray()
                var bestScore = -1
                for (i in 0 until videos.length()) {
                    val v = videos.getJSONObject(i)
                    val u = v.optString("url", "")
                    val onlyVideo = v.optBoolean("videoOnly", false)
                    val quality = v.optString("quality", "")
                    if (u.isBlank()) continue
                    var score = if (onlyVideo) 0 else 100
                    if (quality.contains("720")) score += 50
                    else if (quality.contains("480")) score += 30
                    else if (quality.contains("360")) score += 20
                    if (score > bestScore) {
                        bestScore = score
                        bestVideo = u
                    }
                }

                if (bestAudio != null || bestVideo != null) {
                    return@withContext StreamData(
                        audioUrl = bestAudio,
                        videoUrl = bestVideo,
                        title = o.optString("title", "Desconocido"),
                        uploader = o.optString("uploader", ""),
                        thumbnail = o.optString("thumbnailUrl", ""),
                        duration = o.optInt("duration", 0)
                    )
                }
            } catch (_: Exception) {}
        }

        // Respaldo NewPipeExtractor
        try {
            val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
            val audio = info.audioStreams.firstOrNull { it.content != null }?.content
            val video = info.videoStreams.firstOrNull { !it.isVideoOnly && it.content != null }?.content
                ?: info.videoStreams.firstOrNull { it.content != null }?.content
            return@withContext StreamData(
                audioUrl = audio,
                videoUrl = video,
                title = info.name ?: "Desconocido",
                uploader = info.uploaderName ?: "",
                thumbnail = info.thumbnails.firstOrNull()?.url ?: "",
                duration = info.duration.toInt()
            )
        } catch (_: Exception) {}
        null
    }
}
