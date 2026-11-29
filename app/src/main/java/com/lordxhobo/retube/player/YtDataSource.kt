package com.lordxhobo.retube.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.lordxhobo.retube.data.Http
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * Loads YouTube media the way YouTube's own players do: byte ranges go in a `range=` URL
 * parameter, each request is numbered (`rn=`), and videoplayback requests are POSTs.
 * Without this, YouTube throttles or refuses (HTTP 403) the requests.
 */
@UnstableApi
class YtDataSource(
    private val client: OkHttpClient,
    /** Live streams (HLS) are plain GET requests, like NewPipe does them. */
    private val live: Boolean
) : BaseDataSource(true) {

    class Factory(private val live: Boolean) : DataSource.Factory {
        override fun createDataSource(): DataSource = YtDataSource(Http.videoClient, live)
    }

    private var dataSpec: DataSpec? = null
    private var response: Response? = null
    private var input: InputStream? = null
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)

        val position = dataSpec.position
        val length = dataSpec.length
        val unbounded = length == C.LENGTH_UNSET.toLong()
        var url = dataSpec.uri.toString()
        val isPlayback = !live && dataSpec.uri.path?.startsWith("/videoplayback") == true
        val builder = Request.Builder()
        var rangeInUrl = false

        if (isPlayback) {
            if (!url.contains("&rn=")) url += "&rn=" + requestNumber.incrementAndGet()
            if (!(position == 0L && unbounded)) {
                url += "&range=$position-" + (if (unbounded) "" else (position + length - 1).toString())
                rangeInUrl = true
            }
            builder.post(POST_BODY.toRequestBody(FORM))
        } else {
            builder.get()
        }
        if (!rangeInUrl && !(position == 0L && unbounded)) {
            builder.header("Range", "bytes=$position-" + (if (unbounded) "" else (position + length - 1).toString()))
        }

        if (!live && YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            builder.header("User-Agent", YoutubeParsingHelper.getVisionOsUserAgent(null))
        } else {
            builder.header("User-Agent", Http.DESKTOP_UA)
        }
        builder.header("Accept-Encoding", "identity")
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            builder.header("Origin", "https://www.youtube.com")
            builder.header("Referer", "https://www.youtube.com")
        }
        dataSpec.httpRequestHeaders.forEach { (k, v) -> builder.header(k, v) }

        val res = try {
            client.newCall(builder.url(url).build()).execute()
        } catch (e: IOException) {
            throw IOException("Network error: ${e.message}", e)
        }
        if (!res.isSuccessful) {
            val code = res.code
            val headers = res.headers.toMultimap()
            res.close()
            // A typed error makes ExoPlayer give up on a dead URL right away instead of retrying.
            throw HttpDataSource.InvalidResponseCodeException(
                code, "HTTP $code while loading video data", null, headers, dataSpec, ByteArray(0)
            )
        }
        response = res
        val body = res.body ?: throw IOException("Empty response")
        val stream = body.byteStream()
        input = stream

        // If the server ignored a Range header and sent the whole file, skip to where we need to be.
        if (!rangeInUrl && position > 0 && res.code == 200) {
            var toSkip = position
            val buf = ByteArray(8192)
            while (toSkip > 0) {
                val n = stream.read(buf, 0, minOf(buf.size.toLong(), toSkip).toInt())
                if (n < 0) throw IOException("Stream ended before position $position")
                toSkip -= n
            }
        }

        val contentLength = body.contentLength()
        bytesRemaining = when {
            !unbounded -> length
            contentLength >= 0 && !rangeInUrl && res.code == 200 -> contentLength - position
            contentLength >= 0 -> contentLength
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), bytesRemaining).toInt()
        val n = input?.read(buffer, offset, toRead) ?: return C.RESULT_END_OF_INPUT
        if (n == -1) return C.RESULT_END_OF_INPUT
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? =
        response?.request?.url?.toString()?.let(Uri::parse) ?: dataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        response?.headers?.toMultimap() ?: emptyMap()

    override fun close() {
        try {
            input?.close()
            response?.close()
        } catch (_: IOException) {
        } finally {
            input = null
            response = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    companion object {
        private val POST_BODY = byteArrayOf(0x78, 0)
        private val FORM = "application/x-www-form-urlencoded".toMediaType()
        private val requestNumber = AtomicLong(0)
    }
}
