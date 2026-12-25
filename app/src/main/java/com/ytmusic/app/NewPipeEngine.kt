package com.ytmusic.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo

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

object NewPipeEngine {
    private var initialized = false
    private lateinit var appContext: Context

    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        NewPipe.init(DownloaderImpl(appContext))
        initialized = true
    }

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val extractor = ServiceList.YouTube.getSearchExtractor(query)
            extractor.fetchPage()
            val items = extractor.initialPage.items
            items.mapNotNull { item ->
                val url = item.url
                if (!url.contains("watch?v=")) return@mapNotNull null
                val vid = url.substringAfter("watch?v=").substringBefore("&")
                Track(
                    videoId = vid,
                    title = item.name ?: "Sin título",
                    uploader = "",
                    thumbnail = item.thumbnails.firstOrNull()?.url ?: "",
                    duration = 0
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getStreams(videoId: String): StreamData? = withContext(Dispatchers.IO) {
        try {
            val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
            val audio = info.audioStreams
                .filter { it.content != null }
                .maxByOrNull { it.bitrate }
                ?.content

            val video = info.videoStreams
                .filter { it.content != null && !it.isVideoOnly }
                .maxByOrNull { it.resolution?.let { res -> res.split("p").firstOrNull()?.toIntOrNull() ?: 0 } ?: 0 }
                ?.content
                ?: info.videoStreams.filter { it.content != null }.firstOrNull()?.content

            if (audio == null && video == null) return@withContext null

            StreamData(
                audioUrl = audio,
                videoUrl = video,
                title = info.name ?: "Desconocido",
                uploader = info.uploaderName ?: "",
                thumbnail = info.thumbnails.firstOrNull()?.url ?: "",
                duration = info.duration.toInt()
            )
        } catch (e: Exception) {
            null
        }
    }
}
