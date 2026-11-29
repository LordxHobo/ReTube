package com.lordxhobo.retube.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import com.lordxhobo.retube.data.FeedStore
import com.lordxhobo.retube.data.Shelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class Load<out T> {
    data object Loading : Load<Nothing>()
    data class Done<T>(val value: T) : Load<T>()
    data class Failed(val error: String) : Load<Nothing>()
}

/** Results kept for a while, so switching tabs doesn't reload everything. */
object MemCache {
    private class Entry(val value: Any?, val at: Long)
    private val map = HashMap<String, Entry>()
    private const val TTL = 15 * 60 * 1000L

    @Suppress("UNCHECKED_CAST")
    @Synchronized
    fun <T> get(key: String): T? {
        val e = map[key] ?: return null
        if (System.currentTimeMillis() - e.at > TTL) { map.remove(key); return null }
        return e.value as T?
    }

    @Synchronized
    fun put(key: String, value: Any?) { map[key] = Entry(value, System.currentTimeMillis()) }

    @Synchronized
    fun clear() = map.clear()
}

/**
 * Runs [block] off the main thread and returns its state. [refresh] > 0 forces a reload.
 * Successful results are cached under [key].
 */
@Composable
fun <T> rememberLoad(key: String, refresh: Int = 0, block: () -> T): Load<T> {
    val cached = remember(key, refresh) { if (refresh == 0) MemCache.get<T>(key) else null }
    val state = remember(key, refresh) {
        mutableStateOf<Load<T>>(if (cached != null) Load.Done(cached) else Load.Loading)
    }
    LaunchedEffect(key, refresh) {
        if (cached != null) return@LaunchedEffect
        state.value = try {
            val v = withContext(Dispatchers.IO) { block() }
            MemCache.put(key, v)
            Load.Done(v)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return state.value
}

/**
 * Like [rememberLoad] for rows of videos, but also kept on disk: the last copy shows instantly
 * (even right after launch) while a fresh one loads, and thumbnails start downloading early.
 */
@Composable
fun rememberFeed(key: String, refresh: Int = 0, block: () -> List<Shelf>): Load<List<Shelf>> {
    val context = LocalContext.current
    val cached = remember(key, refresh) { if (refresh == 0) MemCache.get<List<Shelf>>(key) else null }
    val state = remember(key, refresh) {
        mutableStateOf<Load<List<Shelf>>>(if (cached != null) Load.Done(cached) else Load.Loading)
    }
    LaunchedEffect(key, refresh) {
        if (cached != null) return@LaunchedEffect
        if (refresh == 0) {
            val disk = withContext(Dispatchers.IO) { FeedStore.load(key) }
            if (disk != null && disk.isNotEmpty() && state.value is Load.Loading) {
                state.value = Load.Done(disk)
                prefetchThumbnails(context, disk)
            }
        }
        try {
            val fresh = withContext(Dispatchers.IO) { block() }
            MemCache.put(key, fresh)
            withContext(Dispatchers.IO) { FeedStore.save(key, fresh) }
            state.value = Load.Done(fresh)
            prefetchThumbnails(context, fresh)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (state.value !is Load.Done<*>) state.value = Load.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return state.value
}

/** Starts downloading the first thumbnails of each row before they scroll into view. */
fun prefetchThumbnails(context: Context, shelves: List<Shelf>) {
    val loader = context.imageLoader
    shelves.take(6).flatMap { it.items.take(8) }.mapNotNull { it.image }.forEach { url ->
        loader.enqueue(ImageRequest.Builder(context).data(url).build())
    }
}
