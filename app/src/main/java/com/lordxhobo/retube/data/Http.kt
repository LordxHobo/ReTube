package com.lordxhobo.retube.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse

object Http {
    /** Desktop Firefox, the same kind of user agent NewPipe uses for its requests. */
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json".toMediaType()

    /**
     * Client for the video itself. Like SmartTube, it runs on Chrome's network stack (Cronet),
     * which speaks QUIC/HTTP3 to YouTube's video servers and downloads noticeably faster.
     * Falls back to plain OkHttp if Cronet can't start.
     */
    @Volatile var videoClient: OkHttpClient = client
        private set

    var videoEngine = "OkHttp"
        private set

    /** Opens connections to YouTube early, so the first real requests skip the handshakes. */
    fun warmUp() {
        for (url in listOf("https://www.youtube.com/generate_204", "https://i.ytimg.com/generate_204")) {
            runCatching { client.newCall(Request.Builder().url(url).head().build()).execute().close() }
        }
    }

    fun initVideo(context: android.content.Context) {
        runCatching {
            val engine = org.chromium.net.CronetEngine.Builder(context.applicationContext)
                .enableHttp2(true)
                .enableQuic(true)
                .enableBrotli(true)
                .build()
            videoClient = client.newBuilder()
                .addInterceptor(com.google.net.cronet.okhttptransport.CronetInterceptor.newBuilder(engine).build())
                .build()
            videoEngine = "Cronet"
        }
    }

    fun getText(url: String, headers: Map<String, String> = emptyMap()): String {
        val req = Request.Builder().url(url).apply {
            header("User-Agent", DESKTOP_UA)
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code} for $url")
            return res.body?.string() ?: ""
        }
    }

    /** Returns the HTTP code together with the body, so callers can read API error bodies. */
    fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val req = Request.Builder().url(url)
            .post(json.toRequestBody(JSON))
            .apply {
                header("User-Agent", DESKTOP_UA)
                headers.forEach { (k, v) -> header(k, v) }
            }.build()
        client.newCall(req).execute().use { res ->
            return res.code to (res.body?.string() ?: "")
        }
    }
}

/** Bridges NewPipeExtractor's network calls to OkHttp. */
class NewPipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: NpRequest): NpResponse {
        val body = request.dataToSend()?.toRequestBody()
        val builder = Request.Builder()
            .method(request.httpMethod(), body)
            .url(request.url())
            .header("User-Agent", Http.DESKTOP_UA)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { res ->
            if (res.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            val text = res.body?.let(ResponseBody::string)
            return NpResponse(
                res.code,
                res.message,
                res.headers.toMultimap(),
                text,
                res.request.url.toString()
            )
        }
    }
}
