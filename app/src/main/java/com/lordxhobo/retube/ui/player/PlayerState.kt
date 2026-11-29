package com.lordxhobo.retube.ui.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.data.History
import com.lordxhobo.retube.data.Http
import com.lordxhobo.retube.data.InnerTube
import com.lordxhobo.retube.data.ItemKind
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.data.Segment
import com.lordxhobo.retube.data.SkipMode
import com.lordxhobo.retube.data.SponsorBlock
import com.lordxhobo.retube.data.VideoItem
import com.lordxhobo.retube.player.Details
import com.lordxhobo.retube.player.PlayerController
import com.lordxhobo.retube.player.QualityOption
import com.lordxhobo.retube.player.Resolved
import com.lordxhobo.retube.player.StreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** UI-facing state of one player, shared by both looks. */
@OptIn(UnstableApi::class)
class PlayerState(context: Context, private val scope: CoroutineScope) {
    val controller = PlayerController(context)
    val player: Player get() = controller.player

    var item by mutableStateOf<VideoItem?>(null)
    var resolved by mutableStateOf<Resolved?>(null)
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(true)

    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var buffered by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
    var qualityLabel by mutableStateOf<String?>(null)

    var segments by mutableStateOf<List<Segment>>(emptyList())
    /** Segment the viewer is inside, when the skip mode asks first. */
    var askSegment by mutableStateOf<Segment?>(null)
    /** Short note shown for a few seconds ("Skipped Sponsors"). */
    var toast by mutableStateOf<String?>(null)
    var toastAt by mutableLongStateOf(0L)
    private val handled = mutableSetOf<Segment>()
    var lastSkip: Segment? = null
        private set

    init {
        controller.onFatalError = { msg -> error = msg }
        controller.player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                playing = player.isPlaying
                buffering = player.playbackState == Player.STATE_BUFFERING
                ended = player.playbackState == Player.STATE_ENDED
                qualityLabel = controller.playingLabel()
            }
        })
    }

    val qualities: List<QualityOption> get() = controller.qualities
    val currentQuality: QualityOption? get() = controller.currentQuality

    var related by mutableStateOf<List<VideoItem>>(emptyList())
    private var details: Details? = null
    private var lastSaved = 0L

    suspend fun load(newItem: VideoItem): Unit = coroutineScope {
        saveProgress()
        item = newItem
        resolved = null
        loading = true
        error = null
        segments = emptyList()
        related = emptyList()
        details = null
        handled.clear()
        askSegment = null
        ended = false
        val id = newItem.id
        val sponsor = async(Dispatchers.IO) {
            if (Prefs.skipMode == SkipMode.Off) emptyList()
            else runCatching { SponsorBlock.segments(id, Prefs.enabledCategories) }.getOrDefault(emptyList())
        }
        var r: Resolved? = null
        try {
            val res = StreamResolver.resolve(id)
            r = res
            resolved = res
            val resume = if (newItem.kind == ItemKind.Video) History.resumePosition(id) else 0L
            controller.onNeedFallback = { pos -> fallback(res, pos) }
            controller.play(res, resume)
            player.setPlaybackSpeed(speed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "This video can't be played"
        }
        loading = false
        segments = sponsor.await()

        val ok = r ?: return@coroutineScope
        // Extras that don't block playback: related videos, backup formats, watch history.
        launch(Dispatchers.IO) {
            delay(2500)
            runCatching { StreamResolver.details(id) }.onSuccess { d ->
                details = d
                related = d.related
                History.setRelated(id, d.related)
            }
        }
        if (Account.signedIn && ok.trackingUrl != null) {
            launch(Dispatchers.IO) { runCatching { InnerTube.markWatched(ok.trackingUrl) } }
        }
    }

    /** Our formats failed: play NewPipe's instead, from where we were. */
    private fun fallback(r: Resolved, positionMs: Long): Boolean {
        scope.launch {
            val d = details ?: runCatching { withContext(Dispatchers.IO) { StreamResolver.details(r.videoId) } }.getOrNull()
            if (d == null || d.fallbackFormats.none { !it.isAudio }) {
                error = "This video can't be played right now"
            } else {
                details = d
                controller.playFormats(r, d.fallbackFormats, positionMs)
            }
        }
        return true
    }

    /** Saves the resume point (every few seconds while playing, and on leaving). */
    fun saveProgress(force: Boolean = true) {
        val cur = item ?: return
        val r = resolved ?: return
        if (r.isLive) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSaved < 10_000) return
        lastSaved = now
        val pos = player.currentPosition
        val dur = player.duration.takeIf { d -> d > 0 } ?: (r.durationSec * 1000)
        if (pos < 5_000) return
        History.record(
            cur.copy(
                title = cur.title.ifBlank { r.title },
                channel = cur.channel.ifBlank { r.channel },
                channelUrl = cur.channelUrl ?: r.channelUrl
            ),
            pos, dur
        )
    }

    /** One line for the stats overlay. */
    fun stats(): String {
        val r = resolved ?: return "Loading…"
        val ahead = ((player.bufferedPosition - player.currentPosition) / 1000).coerceAtLeast(0)
        val mbps = controller.bandwidthMeter.bitrateEstimate / 1_000_000.0
        return "Lookup ${r.loadMs} ms (${r.source}: request ${r.requestMs}, solve ${r.solveMs}, " +
            "player prep ${com.lordxhobo.retube.player.JsSolver.lastPrepareMs}) · " +
            "${qualityLabel ?: "-"} · %.1f Mbps (${Http.videoEngine}) · %d s buffered".format(mbps, ahead)
    }

    /** Called a few times a second. */
    fun tick() {
        position = player.currentPosition
        duration = player.duration.coerceAtLeast(0)
        if (player.isPlaying) saveProgress(force = false)
        buffered = player.bufferedPosition
        if (toast != null && System.currentTimeMillis() - toastAt > 4000) toast = null

        val inside = segments.firstOrNull { position >= it.startMs && position < it.endMs - 500 }
        when {
            inside == null -> askSegment = null
            inside in handled -> {}
            Prefs.skipMode == SkipMode.Auto -> {
                handled += inside
                lastSkip = inside
                player.seekTo(inside.endMs)
                showToast("Skipped ${inside.label}")
            }
            Prefs.skipMode == SkipMode.Ask -> askSegment = inside
        }
    }

    fun skipAsked() {
        val s = askSegment ?: return
        handled += s
        lastSkip = s
        askSegment = null
        player.seekTo(s.endMs)
        showToast("Skipped ${s.label}")
    }

    fun undoSkip() {
        val s = lastSkip ?: return
        player.seekTo(s.startMs)
        lastSkip = null
        toast = null
    }

    fun showToast(text: String) {
        toast = text
        toastAt = System.currentTimeMillis()
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    fun seekBy(ms: Long) {
        val d = player.duration
        val target = (player.currentPosition + ms).coerceAtLeast(0).let { if (d > 0) it.coerceAtMost(d - 1000) else it }
        player.seekTo(target)
        position = target
    }

    fun changeSpeed(v: Float) {
        speed = v
        player.setPlaybackSpeed(v)
    }

    fun selectQuality(q: QualityOption) {
        controller.selectQuality(q)
        qualityLabel = controller.playingLabel()
    }

    fun release() {
        saveProgress()
        controller.release()
    }
}

@Composable
fun rememberPlayerState(): PlayerState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { PlayerState(context, scope) }
    DisposableEffect(Unit) { onDispose { state.release() } }
    return state
}

/** The video surface. Never takes focus; the overlay handles the remote. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(state: PlayerState, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                player = state.player
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                keepScreenOn = true
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
        },
        modifier = modifier
    )
}

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
