package com.lordxhobo.retube

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.data.FeedStore
import com.lordxhobo.retube.data.History
import com.lordxhobo.retube.data.Http
import com.lordxhobo.retube.data.NewPipeDownloader
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.player.JsSolver
import com.lordxhobo.retube.player.StreamResolver
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

class ReTubeApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        FeedStore.init(this)
        History.init(this)
        JsSolver.init(this)
        val locale = Locale.getDefault()
        val country = locale.country.ifBlank { "US" }
        NewPipe.init(
            NewPipeDownloader(Http.client),
            Localization(locale.language.ifBlank { "en" }, country),
            ContentCountry(country)
        )
        Account.load()
        // Nothing heavy on the main thread at launch: Chrome's network stack, warm connections
        // and YouTube's player prep all start in the background, so the first screen comes up first.
        Thread {
            Http.warmUp()
            Http.initVideo(this)
        }.start()
        StreamResolver.warmUp()
    }

    /** Thumbnails: shared connections, a big memory cache and a 300 MB disk cache. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(Http.client)
        .crossfade(false)
        // Thumbnails have no transparency: half the memory and faster to decode, like SmartTube's.
        .allowRgb565(true)
        .respectCacheHeaders(false)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("thumbs"))
                .maxSizeBytes(300L * 1024 * 1024)
                .build()
        }
        .build()
}
