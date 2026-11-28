// frees ui caches and asks active backend packs to release idle memory when hidden or low on ram

package com.mochyy.mochymusic.utils

import android.content.ComponentCallbacks2
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import coil3.SingletonImageLoader
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.ui.component.BlurEffectCache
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
                imageCache?.clear()
                BlurEffectCache.clear()
                YouTubeVideoSessions.releaseIdle()
                LyricsUtils.releaseKuromoji()
                ArtistPageCache.clear()
                ArtistImageResolver.clearCache()
                SongVersions.trimMemory()
                com.mochyy.mochymusic.ui.player.info.SongAboutLoader.trimMemory()
                CanvasBackend.trimMemory()
                PlaybackLogManager.trimMemory()
                scope.launch(Dispatchers.Main) {
                    CatalogBackend.releaseWebViews()
                }
                scope.launch(Dispatchers.IO) {
                    runCatching { CatalogBackend.trimMemory() }
                    runCatching { AppProxy.connectionPool.evictAll() }
                    runCatching { SQLiteDatabase.releaseMemory() }
                }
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
}
