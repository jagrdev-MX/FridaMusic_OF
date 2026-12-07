// song about facts loader: pure local library tags offline; merges installed .mochypck metadata and catalog modules when present

package com.mochyy.mochymusic.ui.player.info

import android.content.Context
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ExtendedMetadataBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.TrackMetadata
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.SongSourceDetail
import com.mochyy.mochymusic.modules.ModuleMetadata
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.youtubeIdOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.ConcurrentHashMap

data class SongAbout(
    val artist: String? = null,
    val lengthSeconds: Int? = null,
    val libraryYear: Int? = null,
    val libraryAlbum: String? = null,
    val musixmatchDone: Boolean = false,
    val musixmatch: SongSourceDetail? = null,
    val musixmatchPageDone: Boolean = false,
    val geniusDone: Boolean = false,
    val genius: SongSourceDetail? = null,
    val wikiDone: Boolean = false,
    val wiki: SongSourceDetail? = null,
    val youtubeDone: Boolean = false,
    val youtubeDescription: String? = null,
    val moduleDone: Boolean = false,
    val module: TrackMetadata? = null,
    val moduleName: String? = null,
    val artists: List<AboutArtist> = emptyList(),
    val links: List<StoreLink> = emptyList(),
) {
    val factsDone: Boolean get() = musixmatchDone && geniusDone && wikiDone && moduleDone

    val genre: String?
        get() = listOf(module?.genres, musixmatch?.genres, wiki?.genres, genius?.genres)
            .firstOrNull { !it.isNullOrEmpty() }
            ?.take(2)?.joinToString(", ") { it.replaceFirstChar(Char::titlecase) }

    val released: String?
        get() = (module?.releaseDate ?: musixmatch?.releaseDate ?: wiki?.releaseDate ?: genius?.releaseDate)
            ?.let(::readableDate) ?: libraryYear?.toString()

    val album: String? get() = libraryAlbum ?: module?.album ?: musixmatch?.album ?: genius?.album

    val writtenBy: String?
        get() = module?.writers.orEmpty().ifEmpty { genius?.writers.orEmpty() }.ifEmpty { wiki?.writers.orEmpty() }
            .joinToString(", ").ifBlank { null }

    val producedBy: String?
        get() = module?.producers.orEmpty().ifEmpty { genius?.producers.orEmpty() }.ifEmpty { wiki?.producers.orEmpty() }
            .joinToString(", ").ifBlank { null }

    val label: String? get() = module?.label ?: wiki?.label
}

data class AboutArtist(val id: String?, val name: String, val imageUrl: String?)

data class StoreLink(val service: AccountService, val url: String)

object SongAboutLoader {
    private val cache = ConcurrentHashMap<String, SongAbout>()

    fun trimMemory() {
        cache.clear()
    }

    fun load(song: MediaMetadata, database: MusicDatabase, @Suppress("UNUSED_PARAMETER") context: Context): Flow<SongAbout> = channelFlow {
        val cached = cache[song.id]
        if (cached != null && cached.factsDone && cached.youtubeDone && cached.musixmatchPageDone) {
            send(cached)
            return@channelFlow
        }
        val state = MutableStateFlow(cached ?: fromLibrary(song, database))
        send(state.value)

        val hasExtMeta = ExtendedMetadataBackend.providers.isNotEmpty()
        val hasCatalog = CatalogBackend.isAvailable.value
        val hasModuleMeta = ModuleMetadata.sources.isNotEmpty()

        fun publish(change: (SongAbout) -> SongAbout) {
            state.update(change)
            cache[song.id] = state.value.let {
                it.copy(
                    musixmatchDone = it.musixmatch != null || !hasExtMeta,
                    musixmatchPageDone = it.musixmatch?.about != null || !hasExtMeta,
                    geniusDone = it.genius != null || !hasExtMeta,
                    wikiDone = it.wiki != null || !hasExtMeta,
                    youtubeDone = it.youtubeDescription != null || !hasCatalog,
                    moduleDone = it.module != null || !hasModuleMeta,
                )
            }
            trySend(state.value)
        }

        val track = TrackQuery(
            title = song.title,
            artists = song.artists.map { it.name },
            album = song.album?.title,
            durationMs = song.duration.takeIf { it > 0 }?.times(1000L),
            videoId = youtubeIdOrNull(song.id),
        )

        launch {
            val description = if (song.id.startsWith("LOCAL_") || !hasCatalog) null
            else CatalogBackend.getMediaInfo(song.id).getOrNull()?.description?.trim()?.takeIf { it.isNotEmpty() }
            publish { it.copy(youtubeDone = true, youtubeDescription = description) }
        }

        launch {
            if (!hasExtMeta) {
                publish {
                    it.copy(musixmatchDone = true, musixmatchPageDone = true, geniusDone = true, wikiDone = true)
                }
            } else {
                val bundle = ExtendedMetadataBackend.songDetailBundle(track)
                val byId = bundle?.sources.orEmpty().associateBy { it.sourceId.lowercase() }
                val mx = byId["musixmatch"]
                val gn = byId["genius"]
                val wk = byId["wikipedia"]
                publish { about ->
                    var updated = about.copy(
                        musixmatchDone = true,
                        musixmatchPageDone = true,
                        musixmatch = mx,
                        geniusDone = true,
                        genius = gn,
                        wikiDone = true,
                        wiki = wk,
                    )
                    val extraPhotos = buildMap {
                        mx?.artistPhotos?.forEach { (k, v) -> put(k.lowercase(), v) }
                        gn?.artistPhotos?.forEach { (k, v) -> putIfAbsent(k.lowercase(), v) }
                    }
                    updated = updated.copy(
                        artists = updated.artists.mapIndexed { idx, a ->
                            val photo = a.imageUrl
                                ?: extraPhotos[a.name.lowercase()]
                                ?: if (idx == 0) gn?.artistImageUrl else null
                            a.copy(imageUrl = photo)
                        },
                    )
                    updated.withLinks(song)
                }
            }
        }

        launch {
            val facts = if (hasModuleMeta) ModuleMetadata.lookup(track) else null
            publish { it.copy(moduleDone = true, module = facts?.metadata, moduleName = facts?.aboutFrom) }
        }

        launch {
            val photos = artistPhotos(song, database)
            if (photos.isNotEmpty()) {
                publish { about -> about.copy(artists = about.artists.map { a -> a.copy(imageUrl = photos[a.name] ?: a.imageUrl) }) }
            }
        }

        // Resolve exact canonical track links from installed Spotify / Apple Music packs when metadata lacks IDs
        launch {
            val spUrl = if (ServiceIntegrationBackend.isInstalled(ServiceIds.SPOTIFY)) {
                ServiceLinkResolver.resolveLinkFor(ServiceIds.SPOTIFY, song)
            } else null
            val amUrl = if (ServiceIntegrationBackend.isInstalled(ServiceIds.APPLE_MUSIC)) {
                ServiceLinkResolver.resolveLinkFor(ServiceIds.APPLE_MUSIC, song)
            } else null
            if (spUrl != null || amUrl != null) {
                publish { about ->
                    val updatedLinks = about.links.map { link ->
                        when {
                            link.service == AccountService.SPOTIFY && spUrl != null -> link.copy(url = spUrl)
                            link.service == AccountService.APPLE_MUSIC && amUrl != null -> link.copy(url = amUrl)
                            else -> link
                        }
                    }
                    about.copy(links = updatedLinks)
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun fromLibrary(song: MediaMetadata, database: MusicDatabase): SongAbout {
        val stored = database.song(song.id).first()
        return SongAbout(
            artist = song.artists.joinToString(", ") { it.name }.ifBlank { null },
            lengthSeconds = song.duration.takeIf { it > 0 },
            libraryYear = stored?.song?.year ?: stored?.album?.year,
            libraryAlbum = song.album?.title ?: stored?.song?.albumName,
            artists = song.artists.map { AboutArtist(it.id, it.name, null) },
        ).withLinks(song)
    }

    private fun SongAbout.withLinks(song: MediaMetadata): SongAbout = copy(
        links = linksFor(song, musixmatch?.spotifyId ?: genius?.spotifyId, musixmatch?.appleMusicId ?: genius?.appleMusicId),
    )

    private suspend fun artistPhotos(song: MediaMetadata, database: MusicDatabase): Map<String, String> = coroutineScope {
        song.artists.filter { !it.id.isNullOrBlank() }.map { artist ->
            async {
                val id = artist.id!!
                val url = runCatching {
                    database.artist(id).first()?.artist?.thumbnailUrl
                        ?: if (CatalogBackend.isAvailable.value) CatalogBackend.artist(id).getOrNull()?.artist?.thumbnail else null
                }.getOrNull()?.resize(240, 240)
                url?.let { artist.name to it }
            }
        }.mapNotNull { it.await() }.toMap()
    }

    private fun linksFor(song: MediaMetadata, spotifyId: String?, appleMusicId: String?): List<StoreLink> {
        val query = URLEncoder.encode("${song.title} ${song.artists.firstOrNull()?.name.orEmpty()}".trim(), "UTF-8")
        return listOfNotNull(
            StoreLink(
                AccountService.SPOTIFY,
                spotifyId?.let { "https://open.spotify.com/track/$it" } ?: "https://open.spotify.com/search/$query",
            ),
            StoreLink(AccountService.YOUTUBE_MUSIC, "https://music.youtube.com/watch?v=${song.id}").takeIf { !song.id.startsWith("LOCAL_") },
            StoreLink(
                AccountService.APPLE_MUSIC,
                appleMusicId?.let { "https://music.apple.com/song/$it" } ?: "https://music.apple.com/search?term=$query",
            ),
            StoreLink(AccountService.TIDAL, "https://listen.tidal.com/search?q=$query"),
        )
    }
}

private fun readableDate(iso: String): String? = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}.recoverCatching {
    YearMonth.parse(iso).format(DateTimeFormatter.ofPattern("MMM yyyy"))
}.getOrNull() ?: iso.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
