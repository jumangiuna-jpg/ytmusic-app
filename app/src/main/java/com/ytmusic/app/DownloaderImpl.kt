package com.ytmusic.app

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NPRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

class DownloaderImpl(context: Context) : Downloader() {
    private val client = OkHttpClient()
    override fun execute(request: NPRequest): Response {
        val reqBuilder = Request.Builder().url(request.url())
        request.headers().forEach { (k, v) -> reqBuilder.addHeader(k, v) }
        if (request.httpMethod() == "POST") {
            val body = okhttp3.RequestBody.create(null, request.dataToSend() ?: ByteArray(0))
            reqBuilder.post(body)
        }
        val response = client.newCall(reqBuilder.build()).execute()
        val body = response.body?.string() ?: ""
        val headers = response.headers.toMultimap().mapValues { it.value.joinToString(",") }
        if (response.code == 429) throw ReCaptchaException("Rate limited", request.url())
        return Response(response.code, response.message, headers, body, request.url())
    }
}
