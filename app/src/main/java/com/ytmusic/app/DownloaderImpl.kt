package com.ytmusic.app

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NPRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit

class DownloaderImpl(context: Context) : Downloader() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    override fun execute(request: NPRequest): Response {
        val reqBuilder = Request.Builder().url(request.url())
        request.headers().forEach { (key, values) ->
            values.forEach { value -> reqBuilder.addHeader(key, value) }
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
        return Response(
            response.code,
            response.message,
            response.headers.toMultimap(),
            body,
            request.url()
        )
    }
}
