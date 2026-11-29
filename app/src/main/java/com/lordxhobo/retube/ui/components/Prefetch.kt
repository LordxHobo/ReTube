package com.lordxhobo.retube.ui.components

import com.lordxhobo.retube.data.VideoItem
import com.lordxhobo.retube.player.StreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * When a video card stays focused for a moment, start looking the video up so it plays the
 * instant it's pressed. Skipping quickly past cards doesn't trigger anything.
 */
object Prefetch {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pending: Job? = null

    fun onFocus(item: VideoItem) {
        if (!item.isPlayable) return
        pending?.cancel()
        pending = scope.launch {
            delay(450)
            StreamResolver.prefetch(item.id)
        }
    }
}
