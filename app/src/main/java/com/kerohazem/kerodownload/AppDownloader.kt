package com.kerohazem.kerodownload

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

class AppDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: NpRequest): NpResponse {
        val b = okhttp3.Request.Builder().url(request.url())
        val data = request.dataToSend()
        val method = request.httpMethod()
        when (method) {
            "GET" -> b.get()
            "HEAD" -> b.head()
            else -> b.method(method, (data ?: ByteArray(0)).toRequestBody(null))
        }
        b.header("User-Agent", App.UA)
        for ((k, vs) in request.headers()) {
            b.removeHeader(k)
            for (v in vs) b.addHeader(k, v)
        }
        client.newCall(b.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("429", request.url())
            val text = r.body?.string()
            return NpResponse(r.code, r.message, r.headers.toMultimap(), text, r.request.url.toString())
        }
    }
}
