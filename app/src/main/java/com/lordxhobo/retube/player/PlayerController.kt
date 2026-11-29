package com.lordxhobo.retube.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.lordxhobo.retube.data.Prefs
import java.io.ByteArrayInputStream

/** A quality the viewer can pick. height 0 = Auto. */
data class QualityOption(val height: Int, val fps: Int, val hdr: Boolean, val label: String)

@UnstableApi
class PlayerController(private val context: Context) {

    private val trackSelector = DefaultTrackSelector(context)

    /** Starts at a ~1080p guess instead of ExoPlayer's cautious default, so it doesn't open blurry. */
    val bandwidthMeter: DefaultBandwidthMeter = DefaultBandwidthMeter.Builder(context)
        .setInitialBitrateEstimate(8_000_000L)
        .build()

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setTrackSelector(trackSelector)
        .setBandwidthMeter(bandwidthMeter)
        .setLoadControl(
            DefaultLoadControl.Builder()
                // Start after 1 s of video (default 2.5 s) and keep up to a minute ahead.
                .setBufferDurationsMs(20_000, 60_000, 1_000, 2_000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        )
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()

    private var resolved: Resolved? = null
    private var triedFallback = false
    var onFatalError: ((String) -> Unit)? = null

    /** Asked when our formats fail; should call [playFormats] with backup ones, or return false. */
    var onNeedFallback: ((positionMs: Long) -> Boolean)? = null

    var qualities: List<QualityOption> = emptyList()
        private set
    var currentQuality: QualityOption? = null
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val r = resolved
                if (r != null && !r.isLive && !triedFallback) {
                    triedFallback = true
                    StreamResolver.invalidate(r.videoId)
                    if (onNeedFallback?.invoke(player.currentPosition) == true) return
                }
                onFatalError?.invoke(error.errorCodeName + (error.cause?.message?.let { ": $it" } ?: ""))
            }
        })
    }

    private fun displaySupportsHdr(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        val display = wm.defaultDisplay ?: return false
        return display.isHdr
    }

    fun play(r: Resolved, startMs: Long = 0L) {
        resolved = r
        triedFallback = false
        val params = trackSelector.buildUponParameters()
            .setPreferredVideoMimeTypes(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_H264)
            .clearOverrides()
        if (Prefs.maxQuality > 0) params.setMaxVideoSize(Int.MAX_VALUE, Prefs.maxQuality) else params.clearVideoSizeConstraints()
        trackSelector.setParameters(params.build())

        if (r.isLive) {
            val url = r.liveUrl ?: run { onFatalError?.invoke("This live stream can't be played"); return }
            val source = HlsMediaSource.Factory(YtDataSource.Factory(live = true))
                .setAllowChunklessPreparation(true)
                .createMediaSource(MediaItem.Builder()
                    .setUri(url)
                    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build())
                    .build())
            qualities = emptyList()
            currentQuality = null
            player.setMediaSource(source)
            player.prepare()
            player.playWhenReady = true
            return
        }
        playFormats(r, r.formats, startMs)
    }

    fun playFormats(r: Resolved, all: List<Format>, startMs: Long) {
        resolved = r
        if (all.none { !it.isAudio }) {
            onFatalError?.invoke("No playable formats found")
            return
        }
        val hdrOk = Prefs.preferHdr && displaySupportsHdr()
        val anyHdr = all.any { !it.isAudio && it.hdr }
        // On an HDR TV with HDR on, offer only the HDR versions so the player can't pick SDR ones.
        val video = all.filter { !it.isAudio }.filter { if (hdrOk && anyHdr) it.hdr else !it.hdr }
        val audio = all.filter { it.isAudio }

        qualities = listOf(QualityOption(0, 0, false, "Auto")) + video
            .distinctBy { Triple(it.height, if (it.fps > 30) 60 else 30, it.hdr) }
            .sortedWith(compareByDescending<Format> { it.height }.thenByDescending { it.fps })
            .map { QualityOption(it.height, it.fps, it.hdr, it.label) }
        currentQuality = qualities.first()

        val mpd = DashManifest.build(r.durationSec, video + audio)
        val manifest = DashManifestParser().parse(
            Uri.parse("https://www.youtube.com/"),
            ByteArrayInputStream(mpd.toByteArray(Charsets.UTF_8))
        )
        val factory = YtDataSource.Factory(live = false)
        val source: MediaSource = DashMediaSource.Factory(DefaultDashChunkSource.Factory(factory), factory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(2))
            .createMediaSource(
                manifest,
                MediaItem.Builder()
                    .setUri("https://www.youtube.com/watch?v=${r.videoId}")
                    .setMimeType(MimeTypes.APPLICATION_MPD)
                    .build()
            )
        player.setMediaSource(source, startMs)
        player.prepare()
        player.playWhenReady = true
    }

    /** Pins a quality, or goes back to Auto with height 0. */
    fun selectQuality(option: QualityOption) {
        currentQuality = option
        val builder = trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (option.height == 0) {
            if (Prefs.maxQuality > 0) builder.setMaxVideoSize(Int.MAX_VALUE, Prefs.maxQuality)
            else builder.clearVideoSizeConstraints()
            trackSelector.setParameters(builder.build())
            return
        }
        builder.clearVideoSizeConstraints()
        val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        // Prefer the codec group that's playing now, then any group the device can decode.
        val ordered = groups.sortedByDescending { if (it.isSelected) 2 else if (it.isSupported) 1 else 0 }
        for (g in ordered) {
            for (i in 0 until g.length) {
                val f = g.getTrackFormat(i)
                val fps = if (f.frameRate > 31f) 60 else 30
                val wantFps = if (option.fps > 30) 60 else 30
                if (f.height == option.height && fps == wantFps && g.isTrackSupported(i)) {
                    builder.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                    trackSelector.setParameters(builder.build())
                    return
                }
            }
        }
        // Not found as an exact track: cap the size instead.
        builder.setMaxVideoSize(Int.MAX_VALUE, option.height)
        trackSelector.setParameters(builder.build())
    }

    /** Text like "2160p60 · HDR · VP9" for what's actually playing. */
    fun playingLabel(): String? {
        val f = player.videoFormat ?: return null
        val fps = if (f.frameRate > 31f) "60" else ""
        val hdr = f.colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG }
        val codec = when (f.sampleMimeType) {
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_H264 -> "H.264"
            else -> null
        }
        return listOfNotNull("${f.height}p$fps", if (hdr) "HDR" else null, codec).joinToString(" · ")
    }

    fun release() {
        player.release()
    }
}
