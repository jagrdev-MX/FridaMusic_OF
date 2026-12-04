// turning one audio file into a song in the library with tags, artwork, artist, album, lyrics and format row, used by the local import for files picked or found on the phone and by audio files shared into mochy from other apps

package com.mochyy.mochymusic.importer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.MetadataRetriever
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.AlbumArtistMap
import com.mochyy.mochymusic.db.entities.AlbumEntity
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.FormatEntity
import com.mochyy.mochymusic.db.entities.SongAlbumMap
import com.mochyy.mochymusic.db.entities.SongArtistMap
import com.mochyy.mochymusic.db.entities.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val AlacProbeTimeoutSeconds = 5L

/** adds one audio file to the library as a local song and returns its id, the file stays where it is and uri has to stay readable (importSharedAudio finds a link that does) */
suspend fun importLocalAudio(
    context: Context,
    database: MusicDatabase,
    uri: Uri,
    lyricsFile: Uri? = null,
    coverFile: Uri? = null,
): String {
    val metadata = withContext(Dispatchers.IO) {
        extractAudioMetadata(context, uri)
    }

    // the file's own lyrics or the lyrics file beside it, saved with the song so they work offline from the first play
    val embeddedLyrics = withContext(Dispatchers.IO) {
        LocalSidecars.betterLyrics(
            embedded = com.mochyy.mochymusic.lyrics.readEmbeddedLyrics(context, uri),
            beside = lyricsFile?.let { LocalSidecars.readLyrics(context, it) },
        )
    }

    val isAlac = withContext(Dispatchers.IO) { isMp4(metadata.mimeType) && holdsAlac(context, uri) }

    val songId = "LOCAL_${UUID.randomUUID()}"
    // the picture inside the file, else the one beside it
    val thumbnailUrl = withContext(Dispatchers.IO) {
        (metadata.embeddedArtwork ?: coverFile?.let { LocalSidecars.readCover(context, it) })
            ?.let { LocalArtwork.save(context, it) }
    }
    val albumTitle = metadata.album?.trim()?.takeIf { it.isNotEmpty() }
    val albumArtist = metadata.albumArtist?.trim()?.takeIf { it.isNotEmpty() } ?: metadata.artist

    withContext(Dispatchers.IO) {
        database.transaction {
            insert(
                SongEntity(
                    id = songId,
                    title = metadata.title,
                    duration = metadata.durationSeconds,
                    thumbnailUrl = thumbnailUrl,
                    albumName = metadata.album,
                    isLocal = true,
                    inLibrary = LocalDateTime.now(),
                    localUri = uri.toString(),
                    genre = metadata.genre.orEmpty(),
                ),
            )

            // a tag naming several artists gives the song to each of them, in the tag's order
            LocalArtistNames.split(metadata.artist, metadata.albumArtist) { artistByName(it) != null }
                .forEachIndexed { position, artistName ->
                    val artistId = artistByName(artistName)?.id
                        ?: ArtistEntity.generateArtistId()
                    insert(
                        ArtistEntity(
                            id = artistId,
                            name = artistName,
                            isLocal = true,
                        ),
                    )
                    insert(
                        SongArtistMap(
                            songId = songId,
                            artistId = artistId,
                            position = position,
                        ),
                    )
                }

            if (albumTitle != null) {
                linkLocalAlbum(songId, albumTitle, albumArtist, metadata.year, metadata.discNumber, metadata.trackNumber, thumbnailUrl)
            }

            embeddedLyrics?.let { lyrics ->
                upsert(
                    com.mochyy.mochymusic.db.entities.LyricsEntity(
                        id = songId,
                        lyrics = lyrics,
                        provider = com.mochyy.mochymusic.lyrics.EmbeddedLyrics.Provider,
                    ),
                )
            }

            val mimeType = metadata.mimeType ?: "audio/mpeg"
            val codecs = when {
                mimeType.contains("flac") -> "flac"
                isAlac -> "alac"
                mimeType.contains("opus") || mimeType.contains("ogg") -> "opus"
                isMp4(mimeType) || mimeType.contains("aac") -> "mp4a.40.2"
                mimeType.contains("wav") -> "pcm"
                else -> "mp3"
            }
            upsert(
                FormatEntity(
                    id = songId,
                    itag = -1,
                    mimeType = mimeType,
                    codecs = codecs,
                    bitrate = metadata.bitrate ?: 0,
                    sampleRate = metadata.sampleRate,
                    contentLength = 0L,
                    loudnessDb = null,
                    perceptualLoudnessDb = null,
                    playbackUrl = null,
                ),
            )
        }
    }
    return songId
}

/** gives files imported before local albums existed their album, reading the tags again while the file still opens */
suspend fun groupLocalAlbums(context: Context, database: MusicDatabase) {
    database.localSongsWithoutAlbum().forEach { song ->
        val tags = song.song.localUri?.let { uri ->
            withContext(Dispatchers.IO) { extractAudioMetadata(context, Uri.parse(uri)) }
        }
        val title = (tags?.album ?: song.song.albumName)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
        val albumArtist = tags?.albumArtist?.trim()?.takeIf { it.isNotEmpty() }
            ?: song.artists.firstOrNull()?.name
            ?: tags?.artist
            ?: return@forEach
        database.transaction {
            linkLocalAlbum(song.id, title, albumArtist, tags?.year, tags?.discNumber, tags?.trackNumber, song.song.thumbnailUrl)
        }
    }
}

/** reads the genre of local files imported before genres were kept, once each; a file with none is marked so it isn't read again */
suspend fun readLocalGenres(context: Context, database: MusicDatabase) {
    database.localSongsWithoutGenre().forEach { song ->
        val genre = withContext(Dispatchers.IO) { readGenreTag(context, Uri.parse(song.localUri)) } ?: return@forEach
        withContext(Dispatchers.IO) { database.setSongGenre(song.id, genre) }
    }
}

// puts a local song on its album, making the album when its first file comes in, the way local players group by album and album artist
private fun MusicDatabase.linkLocalAlbum(
    songId: String,
    title: String,
    albumArtist: String,
    year: Int?,
    disc: Int?,
    track: Int?,
    thumbnailUrl: String?,
) {
    val albumId = localAlbumId(title, albumArtist)
    insert(AlbumEntity(id = albumId, title = title, year = year, thumbnailUrl = thumbnailUrl, songCount = 0, duration = 0, isLocal = true))
    val artistId = artistByName(albumArtist)?.id
        ?: ArtistEntity.generateArtistId().also { insert(ArtistEntity(id = it, name = albumArtist, isLocal = true)) }
    insert(AlbumArtistMap(albumId = albumId, artistId = artistId, order = 0))
    setSongAlbum(songId, albumId)
    insert(SongAlbumMap(songId = songId, albumId = albumId, index = trackOrder(disc, track)))
    refreshLocalAlbum(albumId, thumbnailUrl, year)
}

// the same title by the same album artist is one album, whatever the letter case
private fun localAlbumId(title: String, albumArtist: String): String =
    "LOCAL_ALBUM_" + UUID.nameUUIDFromBytes("${title.lowercase()}\n${albumArtist.lowercase()}".toByteArray())

// disc first, then track, so a two-disc album plays in order; a file with no number goes last on its disc
private fun trackOrder(disc: Int?, track: Int?): Int = (disc ?: 1) * 1000 + (track ?: 999)

/** imports a file another app shared and plays it where it is, copying it into the app's own storage only when no link to the original can be kept */
suspend fun importSharedAudio(
    context: Context,
    database: MusicDatabase,
    shared: Uri,
) {
    val inPlace = withContext(Dispatchers.IO) { linkThatStaysReadable(context, shared) }
    if (inPlace != null) {
        importLocalAudio(context, database, inPlace)
        return
    }
    val name = withContext(Dispatchers.IO) {
        context.contentResolver.query(shared, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }?.replace(Regex("[\\\\/:*?\"<>|]"), "_") ?: "audio"
    val copy = withContext(Dispatchers.IO) {
        val dir = java.io.File(context.filesDir, "shared_audio/${UUID.randomUUID()}").apply { mkdirs() }
        java.io.File(dir, name).also { file ->
            context.contentResolver.openInputStream(shared)!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
        }
    }
    try {
        importLocalAudio(context, database, Uri.fromFile(copy))
    } catch (e: Exception) {
        copy.parentFile?.deleteRecursively()
        throw e
    }
}

// a shared link only works while the sender's grant lasts, so keep access if they allow it, else use the phone's own entry for the file; null means only a copy will do
private fun linkThatStaysReadable(context: Context, shared: Uri): Uri? {
    val keptAccess = runCatching {
        context.contentResolver.takePersistableUriPermission(shared, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }.isSuccess
    if (keptAccess) return shared
    if (!DeviceMusicScanner.hasAccess(context)) return null
    val mediaStoreUri = when {
        shared.authority == MediaStore.AUTHORITY -> shared
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> runCatching { MediaStore.getMediaUri(context, shared) }.getOrNull()
        else -> null
    } ?: return null
    // the entry only counts if it opens with the music permission alone
    val opens = runCatching { context.contentResolver.openFileDescriptor(mediaStoreUri, "r")?.close() != null }.getOrDefault(false)
    return mediaStoreUri.takeIf { opens }
}

private fun isMp4(mimeType: String?) = mimeType != null && (mimeType.contains("mp4") || mimeType.contains("m4a"))

// an m4a holds aac or alac and its tags don't say which, so media3 reads the file's own track list
@OptIn(UnstableApi::class)
private fun holdsAlac(context: Context, uri: Uri): Boolean = runCatching {
    val tracks = MetadataRetriever.retrieveMetadata(context, MediaItem.fromUri(uri)).get(AlacProbeTimeoutSeconds, TimeUnit.SECONDS)
    (0 until tracks.length).any { tracks[it].getFormat(0).sampleMimeType == MimeTypes.AUDIO_ALAC }
}.getOrDefault(false)
