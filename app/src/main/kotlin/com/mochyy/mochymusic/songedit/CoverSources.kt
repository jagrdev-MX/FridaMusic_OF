// cover lookup delegates only to installed .mochypck cover providers and metadata modules; zero built-in online cover sources

package com.mochyy.mochymusic.songedit

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.backend.CoverBackend
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.modules.ModuleMetadata
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

@Immutable
data class CoverOption(val source: String, val url: String)

object CoverSources {
    private const val ModuleBudgetMs = 12_000L

    /** streams cover candidates from installed cover packs and metadata modules; emits nothing in pure offline mode */
    fun search(title: String, artist: String, album: String?, durationMs: Long?): Flow<CoverOption> = channelFlow {
        if (title.isBlank() || OfflineMode.isOn) return@channelFlow
        val query = TrackQuery(
            title = title,
            artists = listOf(artist).filter { it.isNotBlank() },
            album = album,
            durationMs = durationMs?.takeIf { it > 0 },
        )
        launch {
            CoverBackend.searchCovers(query).forEach { candidate ->
                if (candidate.url.isNotBlank()) send(CoverOption(candidate.source, candidate.url))
            }
        }
        for (module in ModuleMetadata.sources) {
            launch {
                val cover = withTimeoutOrNull(ModuleBudgetMs) { safely { module.metadata(query)?.coverUrl } }
                if (!cover.isNullOrBlank()) send(CoverOption(module.info.name, cover))
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag("CoverSources").w(e, "A cover source failed")
        null
    }
}
