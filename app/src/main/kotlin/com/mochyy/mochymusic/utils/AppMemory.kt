// frees ui caches and asks active backend packs to release idle memory when hidden or low on ram

package com.mochyy.mochymusic.utils

import android.content.ComponentCallbacks2
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import coil3.SingletonImageLoader
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.ui.component.GlFallbackEngine
import com.mochyy.mochymusic.ui.player.video.YouTubeVideoSessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object AppMemory {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(Int) -> Unit>()

    fun register(listener: (Int) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    @Suppress("DEPRECATION")
    fun onTrimMemory(context: Context, level: Int, scope: CoroutineScope) {
        val imageCache = SingletonImageLoader.get(context).memoryCache
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                // Keep the bounded working set when the UI is hidden; clearing every cover
                // forces the active song to vanish during the next foreground frame.
                imageCache?.trimToSize(imageCache.maxSize / 4)
                GlFallbackEngine.trimMemory(releasePrograms = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
                releaseHiddenUi(scope)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                imageCache?.trimToSize(imageCache.size / 2)
                LyricsUtils.releaseKuromoji()
                scope.launch(Dispatchers.IO) {
                    runCatching { SQLiteDatabase.releaseMemory() }
                }
            }
        }
        listeners.forEach { runCatching { it(level) } }
    }

    // miui never sends the ui-hidden trim while music keeps the service in front, so the activity calls this when it stops; covers only drop to a quarter so coming back doesn't fade every picture in again
    fun onWindowHidden(context: Context, scope: CoroutineScope) {
        val imageCache = SingletonImageLoader.get(context).memoryCache
        imageCache?.trimToSize(imageCache.maxSize / 4)
        releaseHiddenUi(scope)
        listeners.forEach { runCatching { it(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) } }
    }

    // the engines and caches only the visible ui needs, freed once nothing is on screen
    private fun releaseHiddenUi(scope: CoroutineScope) {
        BlurEffectCache.clear()
        GlFallbackEngine.trimMemory(releasePrograms = false)
        YouTubeVideoSessions.releaseIdle()
        LyricsUtils.releaseKuromoji()
        ArtistPageCache.clear()
        ArtistImageResolver.clearCache()
        SongVersions.trimMemory()
        com.mochyy.mochymusic.ui.player.info.SongAboutLoader.trimMemory()
        CanvasBackend.trimMemory()
        ServiceIntegrationBackend.trimMemory()
        com.mochyy.mochymusic.playback.YouTubePlayReporter.trimMemory()
        com.mochyy.mochymusic.ui.player.CanvasLookupStore.trimMemory()
        PlaybackLogManager.trimMemory()
        com.music.shazamkit.Shazam.clearCache()
        scope.launch(Dispatchers.Main) {
            CatalogBackend.releaseWebViews()
        }
        scope.launch(Dispatchers.IO) {
            // closing idle tls sockets writes close_notify; keep socket/http teardown off the main thread
            runCatching { CatalogBackend.trimMemory() }
            runCatching { AppProxy.connectionPool.evictAll() }
            runCatching { com.mochyy.mochymusic.modules.security.ModuleUrlGuard.trimMemory() }
            runCatching { com.mochyy.mochymusic.modules.pack.sandbox.PackSandbox.unbindIfIdle() }
            runCatching { SQLiteDatabase.releaseMemory() }
        }
    }
}
