package com.lordxhobo.retube.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
