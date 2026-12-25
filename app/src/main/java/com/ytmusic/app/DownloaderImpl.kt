package com.ytmusic.app

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NPRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

class DownloaderImpl(context: Context) : Downloader() {
    private val client = OkHttpClient()

    override fun execute(request: NPRequest): Response {
        val reqBuilder = Request.Builder().url(request.url())

        // NewPipeExtractor envía Map<String, List<String>>
        request.headers().forEach { (key, values) ->
            values.forEach { value ->
                reqBuilder.addHeader(key, value)
            }
        }

        if (request.httpMethod() == "POST") {
            val body = okhttp3.RequestBody.create(null, request.dataToSend() ?: ByteArray(0))
            reqBuilder.post(body)
        }

        val response = client.newCall(reqBuilder.build()).execute()
        val body = response.body?.string() ?: ""

        if (response.code == 429) {
            throw ReCaptchaException("Rate limited", request.url())
        }

        // toMultimap() ya devuelve Map<String, List<String>>
        return Response(
            response.code,
            response.message,
            response.headers.toMultimap(),
            body,
            request.url()
        )
    }
}
