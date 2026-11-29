package com.lordxhobo.retube.player

import com.grack.nanojson.JsonObject
import com.lordxhobo.retube.data.NewPipeRepo
import com.lordxhobo.retube.data.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.YoutubeStreamHelper
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** One downloadable track (video-only or audio-only) of a video. */
data class Format(
    val itag: Int,
    val url: String,
    val mime: String,
    val codecs: String,
    val bitrate: Int,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val initRange: String,
    val indexRange: String,
    val hdr: Boolean = false,
    val sampleRate: Int = 0,
    val channels: Int = 2,
    val isAudio: Boolean
) {
    val label: String
        get() = "${height}p" + (if (fps > 30) "$fps" else "") + (if (hdr) " HDR" else "")
}

/** Everything the player needs for one video. */
class Resolved(
    val videoId: String,
    val title: String,
    val channel: String,
    val channelUrl: String?,
    val viewCount: Long,
    val isLive: Boolean,
    val liveUrl: String?,
    val durationSec: Long,
    val formats: List<Format>,
    /** URL YouTube uses to count a view / add to watch history. */
    val trackingUrl: String?,
    /** How long the lookup took, for the stats overlay. */
    val loadMs: Long,
    val source: String,
    /** Parts of [loadMs]: asking YouTube, and solving its JavaScript challenges. */
    val requestMs: Long = 0,
    val solveMs: Long = 0
)

/** Slower extra details (related videos, backup formats), loaded after playback starts. */
class Details(val related: List<VideoItem>, val fallbackFormats: List<Format>)

object StreamResolver {
    private const val TTL = 20 * 60 * 1000L // stream URLs stay valid for hours; stay well inside that

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Background look-ups for focused cards get their own two threads, so they never delay
    // the video you actually pressed play on.
    private val prefetchScope = CoroutineScope(SupervisorJob() + Executors.newFixedThreadPool(2).asCoroutineDispatcher())

    private val jobs = ConcurrentHashMap<String, Pair<Long, Deferred<Resolved>>>()
    private val details = ConcurrentHashMap<String, Deferred<Details>>()

    private fun job(videoId: String, priority: Boolean): Deferred<Resolved> {
        val now = System.currentTimeMillis()
        val existing = jobs[videoId]
        if (existing != null && now - existing.first < TTL && !existing.second.isCancelled) return existing.second
        val d = (if (priority) ioScope else prefetchScope).async { load(videoId) }
        jobs[videoId] = now to d
        return d
    }

    /** Starts looking up a video in the background, so pressing play is instant. */
    fun prefetch(videoId: String) {
        job(videoId, priority = false)
    }

    suspend fun resolve(videoId: String): Resolved = job(videoId, priority = true).await()

    /** Forget a lookup (e.g. its URLs stopped working). */
    fun invalidate(videoId: String) {
        jobs.remove(videoId)
    }

    suspend fun details(videoId: String): Details {
        val existing = details[videoId]
        val d = if (existing != null && !existing.isCancelled) existing
        else ioScope.async { loadDetails(videoId) }.also { details[videoId] = it }
        return d.await()
    }

    /** Gets YouTube's player code ready at launch, so the first video doesn't wait for it. */
    fun warmUp() {
        JsSolver.warmUp()
    }

    // region Fast path: one player request

    private fun load(videoId: String): Resolved {
        val started = System.currentTimeMillis()
        return runCatching { loadFast(videoId, started) }
            .getOrElse { fastError ->
                runCatching { loadViaNewPipe(videoId, started) }.getOrElse { throw fastError }
            }
    }

    /** A format straight from YouTube, before its URL challenges are solved. */
    private class RawFormat(val json: JsonObject, val baseUrl: String, val n: String?, val s: String?, val sp: String)

    private val N_PARAM = Regex("([?&])n=([^&]+)")

    private fun loadFast(videoId: String, started: Long): Resolved {
        val cpn = YoutubeParsingHelper.generateContentPlaybackNonce()
        val res = YoutubeStreamHelper.getVisionOsPlayerResponse(
            NewPipe.getPreferredContentCountry(),
            NewPipe.getPreferredLocalization(),
            videoId,
            cpn
        )
        val requestMs = System.currentTimeMillis() - started
        val status = res.getObject("playabilityStatus")
        if (status.getString("status", "OK") != "OK") {
            throw IllegalStateException(status.getString("reason") ?: "This video is unavailable")
        }
        val vd = res.getObject("videoDetails")
        val sd = res.getObject("streamingData")
        val isLive = vd.getBoolean("isLive", false)
        val hls = sd.getString("hlsManifestUrl")

        val solveStarted = System.currentTimeMillis()
        val formats = if (isLive) emptyList() else {
            val raw = sd.getArray("adaptiveFormats").filterIsInstance<JsonObject>().mapNotNull(::rawFormat)
            // Solve every challenge of the video in one go, in V8.
            val (nSolved, sigSolved) = JsSolver.solve(raw.mapNotNull { it.n }, raw.mapNotNull { it.s })
            raw.mapNotNull { r ->
                var url = r.baseUrl
                if (r.s != null) url += "&" + r.sp + "=" + (sigSolved[r.s] ?: return@mapNotNull null)
                if (r.n != null) url = url.replace(N_PARAM) { m -> m.groupValues[1] + "n=" + (nSolved[r.n] ?: r.n) }
                buildFormat(r.json, "$url&cpn=$cpn")
            }
        }
        val solveMs = System.currentTimeMillis() - solveStarted
        if (isLive && hls == null) throw IllegalStateException("No live stream URL")
        if (!isLive && formats.none { !it.isAudio }) throw IllegalStateException("No video formats")
        val channelId = vd.getString("channelId")
        return Resolved(
            videoId = videoId,
            title = vd.getString("title") ?: "",
            channel = vd.getString("author") ?: "",
            channelUrl = channelId?.let { "https://www.youtube.com/channel/$it" },
            viewCount = vd.getString("viewCount")?.toLongOrNull() ?: -1,
            isLive = isLive,
            liveUrl = hls,
            durationSec = vd.getString("lengthSeconds")?.toLongOrNull() ?: 0,
            formats = formats,
            trackingUrl = res.getObject("playbackTracking").getObject("videostatsPlaybackUrl").getString("baseUrl"),
            loadMs = System.currentTimeMillis() - started,
            source = "visionOS",
            requestMs = requestMs,
            solveMs = solveMs
        )
    }

    private fun rawFormat(f: JsonObject): RawFormat? {
        val init = f.getObject("initRange")
        val index = f.getObject("indexRange")
        if (init.getString("start") == null || index.getString("start") == null) return null // not on-demand
        if (f.getBoolean("isDrc", false)) return null
        val audioTrack = f.getObject("audioTrack")
        if (audioTrack.isNotEmpty() && !audioTrack.getBoolean("audioIsDefault", false)) return null // dubs

        var url = f.getString("url")
        var s: String? = null
        var sp = "signature"
        if (url == null) {
            val cipher = f.getString("signatureCipher") ?: f.getString("cipher") ?: return null
            val params = cipher.split("&").associate {
                val i = it.indexOf('=')
                if (i < 0) it to "" else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }
            url = params["url"] ?: return null
            s = params["s"] ?: return null
            sp = params["sp"] ?: "signature"
        }
        val n = N_PARAM.find(url)?.groupValues?.get(2)?.let { URLDecoder.decode(it, "UTF-8") }
        return RawFormat(f, url, n, s, sp)
    }

    private fun buildFormat(f: JsonObject, url: String): Format? {
        val init = f.getObject("initRange")
        val index = f.getObject("indexRange")
        val mimeType = f.getString("mimeType") ?: return null // e.g. video/webm; codecs="vp9"
        val mime = mimeType.substringBefore(";").trim()
        val codecs = mimeType.substringAfter("codecs=\"", "").substringBefore("\"")
        val transfer = f.getObject("colorInfo").getString("transferCharacteristics") ?: ""
        return Format(
            itag = f.getInt("itag"),
            url = url,
            mime = mime,
            codecs = codecs,
            bitrate = f.getInt("bitrate"),
            width = f.getInt("width"),
            height = f.getInt("height"),
            fps = f.getInt("fps"),
            initRange = "${init.getString("start")}-${init.getString("end")}",
            indexRange = "${index.getString("start")}-${index.getString("end")}",
            hdr = transfer.contains("SMPTEST2084") || transfer.contains("ARIB_STD_B67") ||
                (f.getString("qualityLabel") ?: "").contains("HDR"),
            sampleRate = f.getString("audioSampleRate")?.toIntOrNull() ?: 0,
            channels = f.getInt("audioChannels", 2),
            isAudio = mime.startsWith("audio/")
        )
    }
    // endregion

    // region Slow path: NewPipe's full extraction

    private fun streamInfo(videoId: String): StreamInfo =
        StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")

    private fun loadViaNewPipe(videoId: String, started: Long): Resolved {
        val info = streamInfo(videoId)
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        details[videoId] = ioScope.async { Details(info.relatedItems.mapNotNull(NewPipeRepo::toItem), newPipeFormats(info)) }
        return Resolved(
            videoId = videoId,
            title = info.name ?: "",
            channel = info.uploaderName ?: "",
            channelUrl = info.uploaderUrl,
            viewCount = info.viewCount,
            isLive = live,
            liveUrl = if (live) info.hlsUrl.ifEmpty { null } else null,
            durationSec = info.duration,
            formats = if (live) emptyList() else newPipeFormats(info),
            trackingUrl = null,
            loadMs = System.currentTimeMillis() - started,
            source = "NewPipe"
        )
    }

    private fun loadDetails(videoId: String): Details {
        val info = streamInfo(videoId)
        return Details(info.relatedItems.mapNotNull(NewPipeRepo::toItem), newPipeFormats(info))
    }

    /** NewPipe's own formats, used if ours fail to play. */
    private fun newPipeFormats(info: StreamInfo): List<Format> {
        val video = info.videoOnlyStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.itagItem != null }
            .mapNotNull { s ->
                val i = s.itagItem!!
                if (i.initStart < 0 || i.indexStart < 0) return@mapNotNull null
                Format(
                    itag = s.itag, url = s.content, mime = s.format?.mimeType ?: return@mapNotNull null,
                    codecs = s.codec ?: "", bitrate = s.bitrate, width = s.width, height = s.height,
                    fps = s.fps, initRange = "${i.initStart}-${i.initEnd}",
                    indexRange = "${i.indexStart}-${i.indexEnd}", isAudio = false
                )
            }
        val audio = info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.itagItem != null }
            .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
            .mapNotNull { s ->
                val i = s.itagItem!!
                if (i.initStart < 0 || i.indexStart < 0) return@mapNotNull null
                Format(
                    itag = s.itag, url = s.content, mime = s.format?.mimeType ?: return@mapNotNull null,
                    codecs = s.codec ?: "", bitrate = s.bitrate.takeIf { it > 0 } ?: (s.averageBitrate * 1000),
                    initRange = "${i.initStart}-${i.initEnd}", indexRange = "${i.indexStart}-${i.indexEnd}",
                    sampleRate = i.sampleRate, channels = i.audioChannels.takeIf { it > 0 } ?: 2, isAudio = true
                )
            }
        return video + audio
    }
    // endregion
}
