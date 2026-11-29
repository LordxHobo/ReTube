package com.lordxhobo.retube.player

import com.grack.nanojson.JsonObject
import com.lordxhobo.retube.data.NewPipeRepo
import com.lordxhobo.retube.data.VideoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.YoutubeStreamHelper
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import java.net.URLDecoder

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
    val info: StreamInfo,
    val isLive: Boolean,
    val liveUrl: String?,
    /** Formats read with our own player request (includes HDR). */
    val formats: List<Format>,
    /** Backup formats from NewPipe's own extraction. */
    val fallbackFormats: List<Format>,
    val related: List<VideoItem>
) {
    val durationSec get() = info.duration
}

object StreamResolver {

    fun resolve(videoId: String): Resolved {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val related = info.relatedItems.mapNotNull(NewPipeRepo::toItem)
        val type = info.streamType
        val live = type == StreamType.LIVE_STREAM || type == StreamType.AUDIO_LIVE_STREAM
        if (live) {
            val url = info.hlsUrl.ifEmpty { null } ?: info.dashMpdUrl.ifEmpty { null }
            return Resolved(info, true, url, emptyList(), emptyList(), related)
        }
        val own = runCatching { ownFormats(videoId) }.getOrDefault(emptyList())
        val fallback = runCatching { newPipeFormats(info) }.getOrDefault(emptyList())
        return Resolved(info, false, null, own, fallback, related)
    }

    /**
     * Asks YouTube for the formats ourselves (same visionOS client NewPipe uses) so we also get
     * the HDR versions, which NewPipe's format list leaves out.
     */
    private fun ownFormats(videoId: String): List<Format> {
        val cpn = YoutubeParsingHelper.generateContentPlaybackNonce()
        val res = YoutubeStreamHelper.getVisionOsPlayerResponse(
            NewPipe.getPreferredContentCountry(),
            NewPipe.getPreferredLocalization(),
            videoId,
            cpn
        )
        val formats = res.getObject("streamingData").getArray("adaptiveFormats")
        return formats.filterIsInstance<JsonObject>().mapNotNull { f -> parseFormat(videoId, f, cpn) }
    }

    private fun parseFormat(videoId: String, f: JsonObject, cpn: String): Format? {
        val init = f.getObject("initRange")
        val index = f.getObject("indexRange")
        if (init.getString("start") == null || index.getString("start") == null) return null // not on-demand
        if (f.getBoolean("isDrc", false)) return null
        val audioTrack = f.getObject("audioTrack")
        if (audioTrack.isNotEmpty() && !audioTrack.getBoolean("audioIsDefault", false)) return null // dubs

        var url = f.getString("url")
        if (url == null) {
            val cipher = f.getString("signatureCipher") ?: f.getString("cipher") ?: return null
            val params = cipher.split("&").associate {
                val i = it.indexOf('=')
                if (i < 0) it to "" else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }
            val sig = YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, params["s"] ?: return null)
            url = params["url"] + "&" + (params["sp"] ?: "signature") + "=" + sig
        }
        url = YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, url) + "&cpn=$cpn"

        val mimeType = f.getString("mimeType") ?: return null // e.g. video/webm; codecs="vp9"
        val mime = mimeType.substringBefore(";").trim()
        val codecs = mimeType.substringAfter("codecs=\"", "").substringBefore("\"")
        val transfer = f.getObject("colorInfo").getString("transferCharacteristics") ?: ""
        val isAudio = mime.startsWith("audio/")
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
            isAudio = isAudio
        )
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
            .filter { it.audioTrackType == null || it.audioTrackType == org.schabi.newpipe.extractor.stream.AudioTrackType.ORIGINAL }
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
}
