package com.ytmusic.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo

class NewPipeRepository(context: Context) {
    init { NewPipe.init(DownloaderImpl(context)) }

    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val extractor = ServiceList.YouTube.getSearchExtractor(query)
        extractor.fetchPage()
        extractor.initialPage.items.mapNotNull { item ->
            val url = item.url
            if (url.contains("watch?v=")) {
                val id = url.substringAfter("watch?v=").substringBefore("&")
                SearchResult(item.name, url, item.thumbnails.firstOrNull()?.url ?: "", id)
            } else null
        }
    }

    suspend fun getStreamInfo(videoId: String): StreamInfo = withContext(Dispatchers.IO) {
        StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
    }

    data class SearchResult(val title: String, val url: String, val thumbnail: String, val videoId: String)
}
