package com.mochyy.mochymusic.db

import com.jagr.fridamusic.db.entities.NotificationHistoryEntity
import com.jagr.fridamusic.db.entities.KnownNotificationRelease
import com.jagr.fridamusic.db.entities.NotificationArtistScan
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.RoomWarnings
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.AlbumPage
import com.mochyy.mochymusic.module.catalog.ArtistPage
import com.mochyy.mochymusic.constants.AlbumSortType
import com.mochyy.mochymusic.constants.ArtistSongSortType
import com.mochyy.mochymusic.constants.ArtistSortType
import com.mochyy.mochymusic.constants.PlaylistSortType
import com.mochyy.mochymusic.constants.SongSortType
import com.mochyy.mochymusic.db.entities.Album
import com.mochyy.mochymusic.db.entities.AlbumArtistMap
import com.mochyy.mochymusic.db.entities.AlbumEntity
import com.mochyy.mochymusic.db.entities.AlbumSongRow
import com.mochyy.mochymusic.db.entities.AlbumWithSongs
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.Event
import com.mochyy.mochymusic.db.entities.EventWithSong
import com.mochyy.mochymusic.db.entities.FormatEntity
import com.mochyy.mochymusic.db.entities.LyricsEntity
import com.mochyy.mochymusic.db.entities.PlayCountEntity
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.ImportSession
import com.mochyy.mochymusic.db.entities.ImportSessionSong
import com.mochyy.mochymusic.db.entities.ImportedPlaylist
import com.mochyy.mochymusic.db.entities.ImportedPlaylistTrack
import com.mochyy.mochymusic.db.entities.ImportedSong
import com.mochyy.mochymusic.db.entities.ImportedAlbumRow
import com.mochyy.mochymusic.db.entities.ImportedLike
import com.mochyy.mochymusic.db.entities.ImportedSourceCount
import com.mochyy.mochymusic.db.entities.PlaylistEvent
import com.mochyy.mochymusic.db.entities.PlaylistSong
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.db.entities.PlaylistTransition
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.db.entities.RelatedSongMap
import com.mochyy.mochymusic.db.entities.SearchHistory
import com.mochyy.mochymusic.db.entities.SetVideoIdEntity
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.db.entities.SongAlbumMap
import com.mochyy.mochymusic.db.entities.SongArtistMap
import com.mochyy.mochymusic.db.entities.SongEdit
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.db.entities.SongWithStats
import com.mochyy.mochymusic.extensions.reversed
import com.mochyy.mochymusic.extensions.toSQLiteQuery
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playlistcover.PlaylistCoverStore
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.text.Collator
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

@Dao
interface DatabaseDao {
    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY rowId")
    fun songsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY inLibrary")
    fun songsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY title")
    fun songsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY totalPlayTime")
    fun songsByPlayTimeAsc(): Flow<List<Song>>

    fun songs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> songsByCreateDateAsc()
        SongSortType.NAME ->
            songsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            songsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.artists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> songsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE isLocal = 1 ORDER BY rowId")
    fun localSongsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isLocal = 1 ORDER BY inLibrary")
    fun localSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isLocal = 1 ORDER BY title")
    fun localSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isLocal = 1 ORDER BY totalPlayTime")
    fun localSongsByPlayTimeAsc(): Flow<List<Song>>

    fun localSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> localSongsByCreateDateAsc()
        SongSortType.NAME ->
            localSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            localSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.artists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> localSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY rowId")
    fun likedSongsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY likedDate")
    fun likedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY title")
    fun likedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY totalPlayTime")
    fun likedSongsByPlayTimeAsc(): Flow<List<Song>>

    fun likedSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> likedSongsByCreateDateAsc()
        SongSortType.NAME ->
            likedSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            likedSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.artists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> likedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT COUNT(1) FROM song WHERE liked")
    fun likedSongsCount(): Flow<Int>

    @Transaction
    @Query("SELECT song.* FROM song JOIN song_album_map ON song.id = song_album_map.songId WHERE song_album_map.albumId = :albumId ORDER BY song_album_map.`index`, song_album_map.rowid")
    fun albumSongs(albumId: String): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position")
    fun playlistSongs(playlistId: String): Flow<List<PlaylistSong>>

    @Query("SELECT DISTINCT playlistId FROM playlist_song_map WHERE songId IN (:songIds)")
    suspend fun playlistIdsContainingSongs(songIds: List<String>): List<String>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND inLibrary IS NOT NULL ORDER BY inLibrary",
    )
    fun artistSongsByCreateDateAsc(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND inLibrary IS NOT NULL ORDER BY title",
    )
    fun artistSongsByNameAsc(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND inLibrary IS NOT NULL ORDER BY totalPlayTime",
    )
    fun artistSongsByPlayTimeAsc(artistId: String): Flow<List<Song>>

    fun artistSongs(
        artistId: String,
        sortType: ArtistSongSortType,
        descending: Boolean,
        fromTimeStamp: Long? = null,
        toTimeStamp: Long? = null,
        limit: Int = -1
    ): Flow<List<Song>> {
        val songsFlow = when (sortType) {
            ArtistSongSortType.CREATE_DATE -> artistSongsByCreateDateAsc(artistId)
            ArtistSongSortType.NAME ->
                artistSongsByNameAsc(artistId).map { artistSongs ->
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    artistSongs.sortedWith(compareBy(collator) { it.song.title })
                }

            ArtistSongSortType.PLAY_TIME -> {
                if (fromTimeStamp != null && toTimeStamp != null) {
                    mostPlayedSongsByArtist(artistId, fromTimeStamp, toTimeStamp)
                } else {
                    artistSongsByPlayTimeAsc(artistId)
                }
            }
        }

        return songsFlow.map { songs ->
            val limitedSongs = if (limit > 0) songs.take(limit) else songs
            limitedSongs.reversed(descending)
        }
    }

    @Transaction
    @RewriteQueriesToDropUnusedColumns
    /** Total time spent listening, in milliseconds, across every recorded play event. */
    @Query("SELECT COALESCE(SUM(playTime), 0) FROM event")
    fun totalListeningTimeMs(): Flow<Long>

    @Query(
        """
        SELECT s.*
        FROM song s
        JOIN (
            SELECT e.songId, SUM(e.playTime) as totalPlayTime
            FROM event e
            JOIN song_artist_map sam ON e.songId = sam.songId
            WHERE sam.artistId = :artistId AND e.timestamp >= :fromTimeStamp AND e.timestamp <= :toTimeStamp
            GROUP BY e.songId
        ) AS play_times ON s.id = play_times.songId
        ORDER BY play_times.totalPlayTime DESC
        """
    )
    @Transaction
    fun mostPlayedSongsByArtist(artistId: String, fromTimeStamp: Long, toTimeStamp: Long): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND inLibrary IS NOT NULL LIMIT :previewSize",
    )
    fun artistSongsPreview(
        artistId: String,
        previewSize: Int = 3,
    ): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT *, COUNT(1) AS referredCount
              FROM related_song_map
              GROUP BY relatedSongId) map
                 JOIN song ON song.id = map.relatedSongId
        WHERE songId IN (SELECT songId
                         FROM (SELECT songId
                               FROM event
                               ORDER BY ROWID DESC
                               LIMIT 5)
                         UNION
                         SELECT songId
                         FROM (SELECT songId
                               FROM event
                               WHERE timestamp > :now - 86400000 * 7
                               GROUP BY songId
                               ORDER BY SUM(playTime) DESC
                               LIMIT 5)
                         UNION
                         SELECT id
                         FROM (SELECT id
                               FROM song
                               ORDER BY totalPlayTime DESC
                               LIMIT 10))
        ORDER BY referredCount DESC
        LIMIT 100
    """,
    )
    fun quickPicks(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT
            song.*
        FROM
            event
        JOIN
            song ON event.songId = song.id
        WHERE
            event.timestamp > (:now - 86400000 * 7 * 2)
        GROUP BY
            song.albumId
        HAVING
            song.albumId IS NOT NULL
        ORDER BY
            sum(event.playTime) DESC
        LIMIT :limit
        OFFSET :offset

        """,
    )
    fun getRecommendationAlbum(
        now: Long = System.currentTimeMillis(),
        limit: Int = 5,
        offset: Int = 0,
    ): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT s.id, s.title, s.thumbnailUrl, s.isVideo,
               (SELECT name FROM artist WHERE id = sam.artistId) as artistName,
               (SELECT COUNT(1)
                FROM event
                WHERE songId = s.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCountListened,
               (SELECT SUM(event.playTime)
                FROM event
                WHERE songId = s.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM song s
        LEFT JOIN song_artist_map sam ON s.id = sam.songId
        JOIN (SELECT songId
              FROM event
              WHERE timestamp > :fromTimeStamp
                AND timestamp <= :toTimeStamp
              GROUP BY songId
              ORDER BY SUM(playTime) DESC
              LIMIT :limit) AS top_songs ON s.id = top_songs.songId
        GROUP BY s.id
        ORDER BY timeListened DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun mostPlayedSongsStats(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<SongWithStats>>

    @Transaction
    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT song.*,
               (SELECT COUNT(1)
                FROM event
                WHERE songId = song.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCountListened,
               (SELECT SUM(event.playTime)
                FROM event
                WHERE songId = song.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM song
        JOIN (SELECT songId
                     FROM event
                     WHERE timestamp > :fromTimeStamp
                     AND timestamp <= :toTimeStamp
                     GROUP BY songId
                     ORDER BY SUM(playTime) DESC
                     LIMIT :limit)
        ON song.id = songId
        LIMIT :limit
        OFFSET :offset
    """,
    )
    fun mostPlayedSongs(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCount,
               (SELECT SUM(event.playTime)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM artist
                 JOIN(SELECT artistId, SUM(songTotalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN (SELECT songId, SUM(playTime) AS songTotalPlayTime
                                     FROM event
                                     WHERE timestamp > :fromTimeStamp
                                     AND timestamp <= :toTimeStamp
                                     GROUP BY songId) AS e
                                    ON song_artist_map.songId = e.songId
                      GROUP BY artistId
                      ORDER BY totalPlayTime DESC
                      LIMIT :limit
                      OFFSET :offset)
                     ON artist.id = artistId
    """,
    )
    fun mostPlayedArtists(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
    SELECT album.*,
           COUNT(DISTINCT song_album_map.songId) as downloadCount,
           (SELECT COUNT(1)
            FROM song_album_map
                     JOIN event e ON song_album_map.songId = e.songId
            WHERE albumId = album.id
              AND e.timestamp > :fromTimeStamp
              AND e.timestamp <= :toTimeStamp) AS songCountListened,
           (SELECT SUM(e.playTime)
            FROM song_album_map
                     JOIN event e ON song_album_map.songId = e.songId
            WHERE albumId = album.id
              AND e.timestamp > :fromTimeStamp
              AND e.timestamp <= :toTimeStamp) AS timeListened
    FROM album
    JOIN song_album_map ON album.id = song_album_map.albumId
    WHERE album.id IN (
        SELECT sam.albumId
        FROM event
                 JOIN song_album_map sam ON event.songId = sam.songId
        WHERE event.timestamp > :fromTimeStamp
          AND event.timestamp <= :toTimeStamp
        GROUP BY sam.albumId
        HAVING sam.albumId IS NOT NULL
    )
    GROUP BY album.id
    ORDER BY timeListened DESC
    LIMIT :limit OFFSET :offset
    """
    )
    fun mostPlayedAlbums(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Album>>

    @Transaction
    @Query(
        """
        SELECT playlist.*, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount
        FROM playlist_event
        JOIN playlist ON playlist_event.playlistId = playlist.id
        WHERE playlist_event.timestamp > :fromTimeStamp AND playlist_event.timestamp <= :toTimeStamp
        GROUP BY playlist_event.playlistId
        ORDER BY count(playlist_event.id) DESC
        LIMIT :limit
        OFFSET :offset
        """
    )
    fun mostPlayedPlaylists(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Playlist>>

    @Transaction
    @Query(
        """
        SELECT song.* FROM song
        JOIN (SELECT songId, MAX(timestamp) AS lastPlayed FROM event GROUP BY songId) e
        ON song.id = e.songId
        ORDER BY e.lastPlayed DESC
        LIMIT :limit
        """
    )
    fun recentlyPlayedSongs(limit: Int = 15): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*,
               (SELECT COUNT(1) FROM song_album_map sam2 JOIN event e2 ON sam2.songId = e2.songId WHERE sam2.albumId = album.id) AS songCountListened,
               (SELECT SUM(e2.playTime) FROM song_album_map sam2 JOIN event e2 ON sam2.songId = e2.songId WHERE sam2.albumId = album.id) AS timeListened
        FROM album
        JOIN (
            SELECT sam.albumId AS albumId, MAX(e.timestamp) AS lastPlayed
            FROM song_album_map sam
            JOIN event e ON sam.songId = e.songId
            GROUP BY sam.albumId
        ) recency ON album.id = recency.albumId
        ORDER BY recency.lastPlayed DESC
        LIMIT :limit
        """
    )
    fun recentlyPlayedAlbums(limit: Int = 15): Flow<List<Album>>

    @Transaction
    @Query(
        """
        SELECT playlist.*, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount
        FROM playlist_event
        JOIN playlist ON playlist_event.playlistId = playlist.id
        GROUP BY playlist_event.playlistId
        ORDER BY MAX(playlist_event.timestamp) DESC
        LIMIT :limit
        """
    )
    fun recentlyPlayedPlaylists(limit: Int = 15): Flow<List<Playlist>>

    @Query("SELECT SUM(playTime) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp")
    fun getTotalPlayTimeInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Long?>

    @Query("SELECT COUNT(DISTINCT songId) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp")
    fun getUniqueSongCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT artistId)
        FROM event
        JOIN song_artist_map ON event.songId = song_artist_map.songId
        WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp
    """
    )
    fun getUniqueArtistCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT albumId)
        FROM event
        JOIN song ON event.songId = song.id
        WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp
    """
    )
    fun getUniqueAlbumCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Int>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*, count(song.dateDownload) downloadCount
        FROM album_artist_map
            JOIN album ON album_artist_map.albumId = album.id
            JOIN song ON album_artist_map.albumId = song.albumId
        WHERE artistId = :artistId
        GROUP BY album.id
        LIMIT :previewSize
    """
    )
    fun artistAlbumsPreview(artistId: String, previewSize: Int = 6): Flow<List<Album>>

    @Query("SELECT sum(count) from playCount WHERE song = :songId")
    fun getLifetimePlayCount(songId: String?): Flow<Int>

    @Query("SELECT sum(count) from playCount WHERE song = :songId AND year = :year")
    fun getPlayCountByYear(songId: String?, year: Int): Flow<Int>

    @Query("SELECT count from playCount WHERE song = :songId AND year = :year AND month = :month")
    fun getPlayCountByMonth(songId: String?, year: Int, month: Int): Flow<Int>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT n.songId      AS eid,
                     SUM(playTime) AS oldPlayTime,
                     newPlayTime
              FROM event
                       JOIN
                   (SELECT songId, SUM(playTime) AS newPlayTime
                    FROM event
                    WHERE timestamp > (:now - 86400000 * 30 * 1)
                    GROUP BY songId
                    ORDER BY newPlayTime) as n
                   ON event.songId = n.songId
              WHERE timestamp < (:now - 86400000 * 30 * 1)
              GROUP BY n.songId
              ORDER BY oldPlayTime) AS t
                 JOIN song on song.id = t.eid
        WHERE 0.2 * t.oldPlayTime > t.newPlayTime
        LIMIT 100
    """
    )
    fun forgottenFavorites(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM event
                 JOIN
             song ON event.songId = song.id
        WHERE event.timestamp > (:now - 86400000 * 7 * 2)
        GROUP BY song.albumId
        HAVING song.albumId IS NOT NULL
        ORDER BY sum(event.playTime) DESC
        LIMIT :limit
        OFFSET :offset
        """,
    )
    fun recommendedAlbum(
        now: Long = System.currentTimeMillis(),
        limit: Int = 5,
        offset: Int = 0,
    ): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId")
    fun song(songId: String?): Flow<Song?>

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): Song?

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    fun getSongByIdBlocking(songId: String): Song?

    @Transaction
    @Query("SELECT * FROM song WHERE id IN (:songIds)")
    suspend fun getSongsByIds(songIds: List<String>): List<Song>

    // just the rows, no artists or album, for checking thousands of likes at once
    @Query("SELECT * FROM song WHERE id IN (:songIds) AND NOT liked")
    fun unlikedSongEntities(songIds: List<String>): List<SongEntity>

    /** [getSongsByIds] that keeps up: a like or a new artist picture shows without asking again. */
    @Transaction
    @Query("SELECT * FROM song WHERE id IN (:songIds)")
    fun songsByIds(songIds: List<String>): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song_artist_map WHERE songId = :songId")
    fun songArtistMap(songId: String): List<SongArtistMap>

    @Transaction
    @Query("SELECT * FROM song")
    fun allSongs(): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT DISTINCT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id) AS songCount
        FROM artist
                 LEFT JOIN(SELECT artistId, SUM(songTotalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN (SELECT songId, SUM(playTime) AS songTotalPlayTime
                                     FROM event
                                     GROUP BY songId) AS e
                                    ON song_artist_map.songId = e.songId
                      GROUP BY artistId
                      ORDER BY totalPlayTime DESC) AS artistTotalPlayTime
                     ON artist.id = artistId
                     OR artist.bookmarkedAt IS NOT NULL
                     ORDER BY
                      CASE
                        WHEN artistTotalPlayTime.artistId IS NULL THEN 1
                        ELSE 0
                      END,
                      artistTotalPlayTime.totalPlayTime DESC
    """,
    )
    fun allArtistsByPlayTime(): Flow<List<Artist>>

    @Query("SELECT * FROM set_video_id WHERE videoId = :videoId")
    suspend fun getSetVideoId(videoId: String): SetVideoIdEntity?

    @Transaction
    @Query("SELECT * FROM format WHERE id = :id")
    fun format(id: String?): Flow<FormatEntity?>

    @Transaction
    @Query("SELECT * FROM lyrics WHERE id = :id")
    fun lyrics(id: String?): Flow<LyricsEntity?>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE songCount > 0 ORDER BY rowId")
    fun artistsByCreateDateAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE songCount > 0 ORDER BY name")
    fun artistsByNameAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE songCount > 0 ORDER BY songCount")
    fun artistsBySongCountAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN song ON song_artist_map.songId = song.id
                WHERE artistId = artist.id
                  AND song.inLibrary IS NOT NULL) AS songCount
        FROM artist
                 JOIN(SELECT artistId, SUM(totalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN song
                                    ON song_artist_map.songId = song.id
                      GROUP BY artistId
                      ORDER BY totalPlayTime)
                     ON artist.id = artistId
        WHERE songCount > 0
    """
    )
    fun artistsByPlayTimeAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt")
    fun artistsBookmarkedByCreateDateAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY name")
    fun artistsBookmarkedByNameAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun artistsBookmarkedBySongCountAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN song ON song_artist_map.songId = song.id
                WHERE artistId = artist.id
                  AND song.inLibrary IS NOT NULL) AS songCount
        FROM artist
                 JOIN(SELECT artistId, SUM(totalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN song
                                    ON song_artist_map.songId = song.id
                      GROUP BY artistId
                      ORDER BY totalPlayTime)
                     ON artist.id = artistId
        WHERE bookmarkedAt IS NOT NULL
    """
    )
    fun artistsBookmarkedByPlayTimeAsc(): Flow<List<Artist>>

    fun artists(sortType: ArtistSortType, descending: Boolean) =
        when (sortType) {
            ArtistSortType.CREATE_DATE -> artistsByCreateDateAsc()
            ArtistSortType.NAME -> artistsByNameAsc()
            ArtistSortType.SONG_COUNT -> artistsBySongCountAsc()
            ArtistSortType.PLAY_TIME -> artistsByPlayTimeAsc()
        }.map { artists ->
            artists
                .filter { it.artist.isYouTubeArtist || it.artist.isLocal }
                .reversed(descending)
        }

    fun artistsBookmarked(sortType: ArtistSortType, descending: Boolean) =
        when (sortType) {
            ArtistSortType.CREATE_DATE -> artistsBookmarkedByCreateDateAsc()
            ArtistSortType.NAME -> artistsBookmarkedByNameAsc()
            ArtistSortType.SONG_COUNT -> artistsBookmarkedBySongCountAsc()
            ArtistSortType.PLAY_TIME -> artistsBookmarkedByPlayTimeAsc()
        }.map { artists ->
            artists
                .filter { it.artist.isYouTubeArtist || it.artist.isLocal }
                .reversed(descending)
        }

    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE id = :id")
    fun artist(id: String): Flow<Artist?>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY rowId")
    fun albumsByCreateDateAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY title")
    fun albumsByNameAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY year")
    fun albumsByYearAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY songCount")
    fun albumsBySongCountAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY duration")
    fun albumsByLengthAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*
        FROM album
                 JOIN song
                      ON song.albumId = album.id
        WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL)
        GROUP BY album.id
        ORDER BY SUM(song.totalPlayTime)
    """,
    )
    fun albumsByPlayTimeAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY rowId")
    fun albumsLikedByCreateDateAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY title")
    fun albumsLikedByNameAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY year")
    fun albumsLikedByYearAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun albumsLikedBySongCountAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY duration")
    fun albumsLikedByLengthAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*
        FROM album
                 JOIN song
                      ON song.albumId = album.id
        WHERE bookmarkedAt IS NOT NULL
        GROUP BY album.id
        ORDER BY SUM(song.totalPlayTime)
    """
    )
    fun albumsLikedByPlayTimeAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY rowId")
    fun albumsUploadedByCreateDateAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY title")
    fun albumsUploadedByNameAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY year")
    fun albumsUploadedByYearAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY songCount")
    fun albumsUploadedBySongCountAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY duration")
    fun albumsUploadedByLengthAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*
        FROM album
                 JOIN song
                      ON song.albumId = album.id
        WHERE album.isUploaded = 1
        GROUP BY album.id
        ORDER BY SUM(song.totalPlayTime)
    """
    )
    fun albumsUploadedByPlayTimeAsc(): Flow<List<Album>>

    fun albums(
        sortType: AlbumSortType,
        descending: Boolean,
    ) = when (sortType) {
        AlbumSortType.CREATE_DATE -> albumsByCreateDateAsc()
        AlbumSortType.NAME ->
            albumsByNameAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { it.album.title })
            }

        AlbumSortType.ARTIST ->
            albumsByCreateDateAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { album -> album.artists.joinToString("") { it.name } })
            }

        AlbumSortType.YEAR -> albumsByYearAsc()
        AlbumSortType.SONG_COUNT -> albumsBySongCountAsc()
        AlbumSortType.LENGTH -> albumsByLengthAsc()
        AlbumSortType.PLAY_TIME -> albumsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    fun albumsLiked(
        sortType: AlbumSortType,
        descending: Boolean,
    ) = when (sortType) {
        AlbumSortType.CREATE_DATE -> albumsLikedByCreateDateAsc()
        AlbumSortType.NAME ->
            albumsLikedByNameAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { it.album.title })
            }

        AlbumSortType.ARTIST ->
            albumsLikedByCreateDateAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { album -> album.artists.joinToString("") { it.name } })
            }

        AlbumSortType.YEAR -> albumsLikedByYearAsc()
        AlbumSortType.SONG_COUNT -> albumsLikedBySongCountAsc()
        AlbumSortType.LENGTH -> albumsLikedByLengthAsc()
        AlbumSortType.PLAY_TIME -> albumsLikedByPlayTimeAsc()
    }.map { it.reversed(descending) }

    fun albumsUploaded(
        sortType: AlbumSortType,
        descending: Boolean,
    ) = when (sortType) {
        AlbumSortType.CREATE_DATE -> albumsUploadedByCreateDateAsc()
        AlbumSortType.NAME ->
            albumsUploadedByNameAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { it.album.title })
            }

        AlbumSortType.ARTIST ->
            albumsUploadedByCreateDateAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { album -> album.artists.joinToString("") { it.name } })
            }

        AlbumSortType.YEAR -> albumsUploadedByYearAsc()
        AlbumSortType.SONG_COUNT -> albumsUploadedBySongCountAsc()
        AlbumSortType.LENGTH -> albumsUploadedByLengthAsc()
        AlbumSortType.PLAY_TIME -> albumsUploadedByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE id = :id")
    fun album(id: String): Flow<Album?>

    // The outer ORDER BY is needed because SQLite can flatten the sorted view's join.
    @Transaction
    @Query("""
        SELECT album.*, song_album_map.songId AS mappedSongId
        FROM album LEFT JOIN song_album_map ON album.id = song_album_map.albumId
        WHERE album.id = :albumId
        ORDER BY song_album_map.`index`, song_album_map.rowid
    """)
    fun albumSongRows(albumId: String): Flow<List<AlbumSongRow>>

    fun albumWithSongs(albumId: String): Flow<AlbumWithSongs?> =
        albumSongRows(albumId).map { rows ->
            rows.firstOrNull()?.let { first ->
                AlbumWithSongs(first.album, first.artists, rows.mapNotNull { it.song })
            }
        }

    @Transaction
    @Query("SELECT * FROM album_artist_map WHERE albumId = :albumId")
    fun albumArtistMaps(albumId: String): List<AlbumArtistMap>

    // the albums your library songs come from, a song that's only in through a like counts when withLiked is on (the old way)
    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT * FROM album WHERE EXISTS(SELECT 1 FROM song WHERE song.albumId = album.id " +
            "AND song.inLibrary IS NOT NULL AND (:withLiked OR NOT song.addedByLike)) ORDER BY rowId DESC"
    )
    fun albumsFromLibrarySongs(withLiked: Boolean): Flow<List<Album>>

    @Query("SELECT COUNT(*) FROM song WHERE inLibrary IS NOT NULL OR liked")
    fun librarySongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM song")
    fun allSongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM playlist WHERE bookmarkedAt IS NOT NULL")
    fun playlistCount(): Flow<Int>

    // an album is only stored once something opens or saves it, so a song's album that was never opened gets a stand-in the album page fills in later
    @Query(
        "INSERT OR IGNORE INTO album (id, title, thumbnailUrl, songCount, duration, lastUpdateTime) " +
            "SELECT albumId, albumName, thumbnailUrl, 0, 0, :now FROM song " +
            "WHERE (inLibrary IS NOT NULL OR liked) AND albumId IS NOT NULL AND albumName IS NOT NULL AND albumName != '' " +
            "GROUP BY albumId"
    )
    fun addMissingAlbumRows(now: LocalDateTime)

    // a stand-in album borrows its song's main artist until its page brings the real ones
    @Query(
        "INSERT OR IGNORE INTO album_artist_map (albumId, artistId, `order`) " +
            "SELECT song.albumId, song_artist_map.artistId, 0 FROM song " +
            "JOIN song_artist_map ON song_artist_map.songId = song.id AND song_artist_map.position = 0 " +
            "JOIN album ON album.id = song.albumId " +
            "WHERE (song.inLibrary IS NOT NULL OR song.liked) " +
            "AND NOT EXISTS(SELECT 1 FROM album_artist_map WHERE album_artist_map.albumId = song.albumId) " +
            "GROUP BY song.albumId"
    )
    fun addMissingAlbumArtists()

    @Transaction
    fun addMissingLibraryAlbums() {
        addMissingAlbumRows(LocalDateTime.now())
        addMissingAlbumArtists()
    }

    @Query("UPDATE song SET albumId = :albumId WHERE id = :songId")
    fun setSongAlbum(songId: String, albumId: String)

    // counts a local album's songs and length again, and takes the first cover and year any of its files has
    @Query(
        "UPDATE album SET " +
            "songCount = (SELECT COUNT(*) FROM song_album_map WHERE albumId = :albumId), " +
            "duration = (SELECT COALESCE(SUM(song.duration), 0) FROM song " +
            "JOIN song_album_map ON song_album_map.songId = song.id WHERE song_album_map.albumId = :albumId), " +
            "thumbnailUrl = COALESCE(thumbnailUrl, :thumbnailUrl), year = COALESCE(year, :year) " +
            "WHERE id = :albumId"
    )
    fun refreshLocalAlbum(albumId: String, thumbnailUrl: String?, year: Int?)

    @Transaction
    @Query("SELECT * FROM song WHERE isLocal AND albumId IS NULL AND albumName IS NOT NULL AND albumName != ''")
    suspend fun localSongsWithoutAlbum(): List<Song>

    // local files whose genre tag hasn't been read yet
    @Query("SELECT * FROM song WHERE isLocal AND genre IS NULL AND localUri IS NOT NULL")
    suspend fun localSongsWithoutGenre(): List<SongEntity>

    @Query("UPDATE song SET genre = :genre WHERE id = :songId")
    fun setSongGenre(songId: String, genre: String)

    // songs the genres tab can sort: tagged files, plus anything saved, liked or played for a minute, which goes by its artist's genre
    @Transaction
    @Query(
        "SELECT * FROM song WHERE (isLocal AND genre IS NOT NULL AND genre != '') OR inLibrary IS NOT NULL OR liked OR totalPlayTime >= 60000 " +
            "ORDER BY title COLLATE NOCASE",
    )
    fun songsForGenres(): Flow<List<Song>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY rowId")
    fun playlistsByCreateDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY lastUpdateTime",
    )
    fun playlistsByUpdatedDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY name")
    fun playlistsByNameAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE isEditable AND bookmarkedAt IS NOT NULL ORDER BY name")
    fun editablePlaylistsByNameAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun playlistsBySongCountAsc(): Flow<List<Playlist>>

    fun playlists(
        sortType: PlaylistSortType,
        descending: Boolean,
    ) = when (sortType) {
        PlaylistSortType.CREATE_DATE -> playlistsByCreateDateAsc()
        PlaylistSortType.NAME ->
            playlistsByNameAsc().map { playlists ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                playlists.sortedWith(compareBy(collator) { it.playlist.name })
            }

        PlaylistSortType.SONG_COUNT -> playlistsBySongCountAsc()
        PlaylistSortType.LAST_UPDATED -> playlistsByUpdatedDateAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE id = :playlistId")
    fun playlist(playlistId: String): Flow<Playlist?>

    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    fun playlistEntity(playlistId: String): PlaylistEntity?

    // the newest entry in a playlist, where "download new songs" starts counting from
    @Query("SELECT MAX(id) FROM playlist_song_map WHERE playlistId = :playlistId")
    fun lastPlaylistEntryId(playlistId: String): Long?

    // songs added to a playlist after its entry [afterEntryId]; entry ids only ever grow, so these are the ones added since
    @Query("SELECT songId FROM playlist_song_map WHERE playlistId = :playlistId AND id > :afterEntryId")
    fun playlistSongIdsAfter(playlistId: String, afterEntryId: Long): Flow<List<String>>

    // songs liked after [since], in the same stored form as likedDate
    @Query("SELECT id FROM song WHERE liked = 1 AND likedDate > :since")
    fun likedSongIdsSince(since: Long): Flow<List<String>>

    // swaps only the cover, and only while it's still [expected], so a redraw that finishes late never undoes a newer edit
    @Query("UPDATE playlist SET thumbnailUrl = :thumbnailUrl WHERE id = :playlistId AND thumbnailUrl IS :expected")
    fun replacePlaylistCover(playlistId: String, expected: String?, thumbnailUrl: String): Int

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE isEditable AND bookmarkedAt IS NOT NULL ORDER BY rowId")
    fun editablePlaylistsByCreateDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE browseId = :browseId")
    fun playlistByBrowseId(browseId: String): Flow<Playlist?>

    @Transaction
    @Query("SELECT COUNT(*) from playlist_song_map WHERE playlistId = :playlistId AND songId = :songId LIMIT 1")
    fun checkInPlaylist(
        playlistId: String,
        songId: String,
    ): Int

    /** Just the ids, for ticking off songs that are already in the playlist without loading them. */
    @Query("SELECT songId FROM playlist_song_map WHERE playlistId = :playlistId")
    fun playlistSongIds(playlistId: String): Flow<List<String>>

    @Query("SELECT songId from playlist_song_map WHERE playlistId = :playlistId AND songId IN (:songIds)")
    fun playlistDuplicates(
        playlistId: String,
        songIds: List<String>,
    ): List<String>

    /** Takes back songs just appended to a playlist (they sit at [fromPosition] or later). */
    @Query("DELETE FROM playlist_song_map WHERE playlistId = :playlistId AND songId IN (:songIds) AND position >= :fromPosition")
    fun removeAddedSongs(playlistId: String, songIds: List<String>, fromPosition: Int)

    @Query("UPDATE playlist_song_map SET position = position + :by WHERE playlistId = :playlistId")
    fun shiftPlaylistPositions(playlistId: String, by: Int)

    // songs added to a playlist that mirrors youtube go on top, where people look for what they just added
    @Transaction
    fun addSongsToPlaylistTop(playlist: Playlist, songIds: List<String>) {
        shiftPlaylistPositions(playlist.id, songIds.size)
        songIds.forEachIndexed { index, id ->
            insert(PlaylistSongMap(songId = id, playlistId = playlist.id, position = index))
        }
    }

    @Transaction
    fun addSongToPlaylist(playlist: Playlist, songIds: List<String>) {
        var position = playlist.songCount
        songIds.forEach { id ->
            insert(
                PlaylistSongMap(
                    songId = id,
                    playlistId = playlist.id,
                    position = position++
                )
            )
        }
    }

    fun downloadedSongs(
        sortType: SongSortType,
        descending: Boolean
    ): Flow<List<Song>> = when (sortType) {
        SongSortType.CREATE_DATE -> downloadedSongsByCreateDateAsc()
        SongSortType.NAME -> downloadedSongsByNameAsc().map { songs ->
            val collator = Collator.getInstance(Locale.getDefault())
            collator.strength = Collator.PRIMARY
            songs.sortedWith(compareBy(collator) { it.song.title })
        }

        SongSortType.ARTIST -> downloadedSongsByNameAsc().map { songs ->
            val collator = Collator.getInstance(Locale.getDefault())
            collator.strength = Collator.PRIMARY
            songs.sortedWith(compareBy(collator) { song ->
                song.artists.joinToString("") { it.name }
            })
        }

        SongSortType.PLAY_TIME -> downloadedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 ORDER BY dateDownload")
    fun downloadedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 ORDER BY title")
    fun downloadedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 ORDER BY totalPlayTime")
    fun downloadedSongsByPlayTimeAsc(): Flow<List<Song>>

    @Query("UPDATE song SET isDownloaded = :downloaded, dateDownload = :date WHERE id = :songId")
    fun updateDownloadedInfo(songId: String, downloaded: Boolean, date: LocalDateTime?)

    // a song downloaded again (a playlist downloaded over, a retry) keeps the date it first finished, or sorting by date added scrambled after every batch
    @Query("UPDATE song SET dateDownload = CASE WHEN isDownloaded = 1 AND dateDownload IS NOT NULL THEN dateDownload ELSE :date END, isDownloaded = 1 WHERE id = :songId")
    fun markDownloaded(songId: String, date: LocalDateTime)

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY dateDownload")
    fun uploadedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY title")
    fun uploadedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY totalPlayTime")
    fun uploadedSongsByPlayTimeAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY rowId")
    fun uploadedSongsByRowIdAsc(): Flow<List<Song>>

    fun uploadedSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> uploadedSongsByCreateDateAsc()
        SongSortType.NAME ->
            uploadedSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            uploadedSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        },
                    ).groupBy { it.album?.title }
                    .flatMap { (_, songsByAlbum) ->
                        songsByAlbum.sortedBy { album ->
                            album.artists.joinToString(
                                "",
                            ) { it.name }
                        }
                    }
            }

        SongSortType.PLAY_TIME -> uploadedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE title LIKE '%' || :query || '%' AND inLibrary IS NOT NULL LIMIT :previewSize")
    fun searchSongs(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND song.inLibrary IS NOT NULL) AS songCount FROM artist WHERE name LIKE '%' || :query || '%' AND songCount > 0 LIMIT :previewSize",
    )
    fun searchArtists(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT * FROM album WHERE title LIKE '%' || :query || '%' AND EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) LIMIT :previewSize",
    )
    fun searchAlbums(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Album>>

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE name LIKE '%' || :query || '%' LIMIT :previewSize",
    )
    fun searchPlaylists(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId DESC")
    fun events(): Flow<List<EventWithSong>>

    /** The newest [limit] plays, for callers that only need the head of [events]. */
    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId DESC LIMIT :limit")
    fun recentEvents(limit: Int): Flow<List<EventWithSong>>

    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId ASC LIMIT 1")
    fun firstEvent(): Flow<EventWithSong?>

    @Query("SELECT COUNT(*) FROM event")
    fun eventCount(): Flow<Int>

    // lightweight distinct song ids for discovery filtering without loading every joined event row
    @Query("SELECT DISTINCT songId FROM event")
    suspend fun allPlayedSongIds(): List<String>

    /** Every play in [fromTimeStamp, toTimeStamp), bare - the monthly recap and Stats aggregate these themselves. */
    @Query("SELECT songId, timestamp, playTime FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp")
    suspend fun recapEvents(fromTimeStamp: Long, toTimeStamp: Long): List<RecapEventRow>

    // which of these songs were already played before a period started, so stats can tell new finds from old favourites
    @Query("SELECT DISTINCT songId FROM event WHERE timestamp < :beforeTimeStamp AND songId IN (:songIds)")
    suspend fun songsPlayedBefore(songIds: List<String>, beforeTimeStamp: Long): List<String>

    // all the listening in a period added up, for stats' "more than last month"
    @Query("SELECT COALESCE(SUM(playTime), 0) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp")
    suspend fun listeningTotal(fromTimeStamp: Long, toTimeStamp: Long): Long

    @Query("SELECT MIN(timestamp) FROM event")
    suspend fun firstEventTimestamp(): Long?

    // the first time any song by this artist was played, for the new recap's "first play"; the name comes in trimmed and lowercase
    @Query(
        """
        SELECT MIN(e.timestamp) FROM event e
        INNER JOIN song_artist_map sam ON sam.songId = e.songId
        INNER JOIN artist a ON a.id = sam.artistId
        WHERE LOWER(TRIM(a.name)) = :normalizedArtistName
        """,
    )
    suspend fun firstEventTimestampForArtist(normalizedArtistName: String): Long?

    @Transaction
    @Query("DELETE FROM event")
    fun clearListenHistory()

    @Transaction
    @Query("SELECT * FROM search_history WHERE `query` LIKE :query || '%' ORDER BY id DESC")
    fun searchHistory(query: String = ""): Flow<List<SearchHistory>>

    @Transaction
    @Query("DELETE FROM search_history")
    fun clearSearchHistory()

    @Transaction
    @Query("SELECT * FROM recognition_history ORDER BY recognizedAt DESC")
    fun recognitionHistory(): Flow<List<RecognitionHistory>>

    @Transaction
    @Query("SELECT * FROM recognition_history WHERE id = :id")
    fun recognitionHistoryById(id: Long): Flow<RecognitionHistory?>

    @Transaction
    @Query("SELECT * FROM recognition_history WHERE title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%' ORDER BY recognizedAt DESC")
    fun searchRecognitionHistory(query: String): Flow<List<RecognitionHistory>>

    @Transaction
    @Query("DELETE FROM recognition_history")
    fun clearRecognitionHistory()

    @Transaction
    @Query("DELETE FROM recognition_history WHERE id = :id")
    fun deleteRecognitionHistoryById(id: Long)

    @Transaction
    @Query("UPDATE recognition_history SET liked = :liked WHERE id = :id")
    fun updateRecognitionHistoryLiked(id: Long, liked: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(recognitionHistory: RecognitionHistory): Long

    @Delete
    fun delete(recognitionHistory: RecognitionHistory)

    @Query("UPDATE song SET totalPlayTime = totalPlayTime + :playTime WHERE id = :songId")
    fun incrementTotalPlayTime(songId: String, playTime: Long)

    @Query("UPDATE playCount SET count = count + 1 WHERE song = :songId AND year = :year AND month = :month")
    fun incrementPlayCount(songId: String, year: Int, month: Int)

    fun incrementPlayCount(songId: String) {
        val time = LocalDateTime.now().atOffset(ZoneOffset.UTC)
        var oldCount: Int
        runBlocking {
            oldCount = getPlayCountByMonth(songId, time.year, time.monthValue).first()
        }

        if (oldCount <= 0) {
            insert(PlayCountEntity(songId, time.year, time.monthValue, 0))
        }
        incrementPlayCount(songId, time.year, time.monthValue)
    }

    @Transaction
    @Query("UPDATE song SET inLibrary = :inLibrary, addedByLike = 0 WHERE id = :songId")
    fun inLibrary(
        songId: String,
        inLibrary: LocalDateTime?,
    )

    @Transaction
    @Query("UPDATE song SET libraryAddToken = :libraryAddToken, libraryRemoveToken = :libraryRemoveToken WHERE id = :songId")
    fun addLibraryTokens(
        songId: String,
        libraryAddToken: String?,
        libraryRemoveToken: String?,
    )

    @Transaction
    @Query("SELECT COUNT(1) FROM related_song_map WHERE songId = :songId LIMIT 1")
    fun hasRelatedSongs(songId: String): Boolean

    @Transaction
    @Query(
        "SELECT song.* FROM (SELECT * from related_song_map GROUP BY relatedSongId) map JOIN song ON song.id = map.relatedSongId where songId = :songId",
    )
    fun getRelatedSongs(songId: String): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT *
              FROM related_song_map
              GROUP BY relatedSongId) map
                 JOIN
             song
             ON song.id = map.relatedSongId
        WHERE songId = :songId
        """
    )
    fun relatedSongs(songId: String): List<Song>

    @Transaction
    @Query(
        """
        UPDATE playlist_song_map SET position =
            CASE
                WHEN position < :fromPosition THEN position + 1
                WHEN position > :fromPosition THEN position - 1
                ELSE :toPosition
            END
        WHERE playlistId = :playlistId AND position BETWEEN MIN(:fromPosition, :toPosition) AND MAX(:fromPosition, :toPosition)
    """,
    )
    fun move(
        playlistId: String,
        fromPosition: Int,
        toPosition: Int,
    )

    @Transaction
    @Query("DELETE FROM playlist_song_map WHERE playlistId = :playlistId")
    fun clearPlaylist(playlistId: String)

    @Transaction
    @Query("SELECT * FROM artist WHERE name = :name")
    fun artistByName(name: String): ArtistEntity?

    @Query("SELECT * FROM artist WHERE id = :id LIMIT 1")
    fun getArtistById(id: String): ArtistEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(song: SongEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(artist: ArtistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(album: AlbumEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: SongArtistMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: SongAlbumMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: AlbumArtistMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: PlaylistSongMap)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(searchHistory: SearchHistory)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(event: Event)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(event: PlaylistEvent)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: RelatedSongMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playCountEntity: PlayCountEntity): Long

    @Query("DELETE FROM song_artist_map WHERE artistId IN (SELECT id FROM artist WHERE name GLOB '[0-9]*:[0-9][0-9]')")
    fun unlinkTimestampArtists(): Int

    @Query("DELETE FROM artist WHERE name GLOB '[0-9]*:[0-9][0-9]'")
    fun deleteTimestampArtists(): Int

    @Transaction
    fun purgeTimestampArtists(): Int {
        unlinkTimestampArtists()
        return deleteTimestampArtists()
    }

    /** every fetched lyric (and every saved "not found") goes, so they're looked up again; ones from [keepProviders] stay */
    @Query("DELETE FROM lyrics WHERE provider NOT IN (:keepProviders)")
    fun clearFetchedLyrics(keepProviders: List<String>): Int

    @Transaction
    fun insert(
        mediaMetadata: MediaMetadata,
        block: (SongEntity) -> SongEntity = { it },
    ) {
        if (insert(mediaMetadata.toSongEntity().let(block)) == -1L) return

        mediaMetadata.artists.filterNot { it.name.looksLikeTimestampName() }.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()

            insert(
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    channelId = artist.id,
                )
            )

            insert(
                SongArtistMap(
                    songId = mediaMetadata.id,
                    artistId = artistId,
                    position = index,
                )
            )
        }
    }

    @Transaction
    fun insert(albumPage: AlbumPage) {
        if (insert(
                AlbumEntity(
                    id = albumPage.album.browseId,
                    playlistId = albumPage.album.playlistId,
                    title = albumPage.album.title,
                    year = albumPage.album.year,
                    thumbnailUrl = albumPage.album.thumbnail,
                    songCount = albumPage.songs.size,
                    duration = albumPage.songs.sumOf { it.duration ?: 0 },
                    explicit = albumPage.album.explicit || albumPage.songs.any { it.explicit },
                    description = albumPage.description,
                ),
            ) == -1L
        ) {
            return
        }
        albumPage.songs
            .map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .onEach {
                val existingSong = getSongByIdBlocking(it.id)
                if (existingSong != null) {
                    update(existingSong, it)
                }
            }.mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index,
                )
            }.forEach(::upsert)
        albumPage.album.artists
            ?.map { artist ->
                ArtistEntity(
                    id = artist.id ?: artistByName(artist.name)?.id
                    ?: ArtistEntity.generateArtistId(),
                    name = artist.name,
                )
            }?.onEach(::insert)
            ?.mapIndexed { index, artist ->
                AlbumArtistMap(
                    albumId = albumPage.album.browseId,
                    artistId = artist.id,
                    order = index,
                )
            }?.forEach(::insert)
    }

    @Transaction
    fun update(
        song: Song,
        fetched: MediaMetadata,
    ) {
        // whatever was edited by hand stays, a refetch only freshens the rest
        val edit = songEditBlocking(song.id)
        val mediaMetadata = edit?.applyTo(fetched) ?: fetched
        update(
            song.song.copy(
                title = mediaMetadata.title,
                duration = mediaMetadata.duration,
                thumbnailUrl = mediaMetadata.thumbnailUrl,
                albumId = mediaMetadata.album?.id,
                albumName = edit?.album ?: mediaMetadata.album?.title,
                libraryAddToken = mediaMetadata.libraryAddToken,
                libraryRemoveToken = mediaMetadata.libraryRemoveToken
            ),
        )
        songArtistMap(song.id).forEach(::delete)
        mediaMetadata.artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()

            insert(
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    channelId = artist.id,
                ),
            )
            insert(
                SongArtistMap(
                    songId = song.id,
                    artistId = artistId,
                    position = index,
                ),
            )
        }
    }

    @Update
    fun update(song: SongEntity)

    @Query("UPDATE song SET lyricsOffset = :offsetMs WHERE id = :songId")
    fun updateLyricsOffset(songId: String, offsetMs: Int)

    // ---- hand edits from the song edit sheet ----

    @Query("SELECT * FROM song_edit WHERE songId = :songId")
    fun songEdit(songId: String?): Flow<SongEdit?>

    @Query("SELECT * FROM song_edit WHERE songId = :songId")
    fun songEditBlocking(songId: String): SongEdit?

    @Query("SELECT * FROM song_edit")
    fun songEdits(): Flow<List<SongEdit>>

    @Upsert
    fun upsert(edit: SongEdit)

    // ---- Mix It custom playlist transitions ----

    @Query("SELECT * FROM playlist_transition WHERE playlistId = :playlistId")
    fun playlistTransitions(playlistId: String): Flow<List<PlaylistTransition>>

    @Query("SELECT * FROM playlist_transition WHERE playlistId = :playlistId AND fromSongId = :fromSongId AND toSongId = :toSongId")
    fun playlistTransitionBlocking(playlistId: String, fromSongId: String, toSongId: String): PlaylistTransition?

    @Query("SELECT * FROM playlist WHERE id = :playlistId")
    fun playlistEntityBlocking(playlistId: String): PlaylistEntity?

    @Upsert
    fun upsert(transition: PlaylistTransition)

    @Query("DELETE FROM playlist_transition WHERE playlistId = :playlistId AND fromSongId = :fromSongId AND toSongId = :toSongId")
    fun deletePlaylistTransition(playlistId: String, fromSongId: String, toSongId: String)

    @Query("DELETE FROM playlist_transition WHERE playlistId = :playlistId")
    fun clearPlaylistTransitions(playlistId: String)

    @Query("UPDATE playlist SET mixItEnabled = :enabled WHERE id = :playlistId")
    fun setPlaylistMixItEnabled(playlistId: String, enabled: Boolean)

    @Query("UPDATE playlist SET mixItFallback = :fallback WHERE id = :playlistId")
    fun setPlaylistMixItFallback(playlistId: String, fallback: String?)

    // ---- imported music ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(imported: ImportedSong)

    // only songs still in the library or liked count as a service's, one taken back out of both is gone from the user's music and listing it under spotify would bring it back

    @Query(
        "SELECT imported_song.source, COUNT(*) AS songCount FROM imported_song " +
            "JOIN song ON song.id = imported_song.songId " +
            "WHERE song.inLibrary IS NOT NULL OR song.liked GROUP BY imported_song.source"
    )
    fun importedSourceCounts(): Flow<List<ImportedSourceCount>>

    /** The newest few covers of a source, for its card in the Library. */
    @Query(
        "SELECT song.thumbnailUrl FROM song JOIN imported_song ON song.id = imported_song.songId " +
            "WHERE imported_song.source = :source AND song.thumbnailUrl IS NOT NULL " +
            "AND (song.inLibrary IS NOT NULL OR song.liked) " +
            "ORDER BY imported_song.importedAt DESC LIMIT 4"
    )
    fun importedCovers(source: String): Flow<List<String>>

    @Transaction
    @Query(
        "SELECT song.* FROM song JOIN imported_song ON song.id = imported_song.songId " +
            "WHERE imported_song.source = :source AND (song.inLibrary IS NOT NULL OR song.liked) " +
            "ORDER BY song.title"
    )
    fun importedSongsByNameAsc(source: String): Flow<List<Song>>

    // one row per service and album, newest import first, for the imported tab's album cards
    @Query(
        "SELECT imported_song.source AS source, album.thumbnailUrl AS thumbnailUrl FROM imported_song " +
            "JOIN song ON song.id = imported_song.songId JOIN album ON album.id = song.albumId " +
            "WHERE song.inLibrary IS NOT NULL OR song.liked " +
            "GROUP BY imported_song.source, album.id ORDER BY MAX(imported_song.importedAt) DESC"
    )
    fun importedAlbumRows(): Flow<List<ImportedAlbumRow>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT * FROM album WHERE EXISTS(SELECT 1 FROM song JOIN imported_song ON imported_song.songId = song.id " +
            "WHERE song.albumId = album.id AND imported_song.source = :source " +
            "AND (song.inLibrary IS NOT NULL OR song.liked)) ORDER BY title"
    )
    fun importedAlbums(source: String): Flow<List<Album>>

    /** Every song that was imported from anywhere, for the library sync to leave alone. */
    @Query("SELECT DISTINCT songId FROM imported_song")
    fun importedSongIds(): List<String>

    // the songs imported from anywhere but the source, youtube sync passes its own source since the songs it brought in follow the youtube library so they may leave it again
    @Query("SELECT DISTINCT songId FROM imported_song WHERE source != :source")
    fun importedSongIdsExcept(source: String): List<String>

    @Query("DELETE FROM imported_song WHERE songId = :songId AND source = :source")
    fun deleteImportedSong(songId: String, source: String)

    // ---- import sessions ----

    @Insert
    fun insert(session: ImportSession): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(row: ImportSessionSong)

    @Query("UPDATE import_session_song SET liked = 1 WHERE sessionId = :sessionId AND songId = :songId")
    fun markLikedByImport(sessionId: Long, songId: String)

    @Query(
        "SELECT import_session_song.songId AS songId, MAX(import_session.startedAt) AS importedAt FROM import_session_song " +
            "JOIN import_session ON import_session.id = import_session_song.sessionId " +
            "WHERE import_session_song.liked GROUP BY import_session_song.songId"
    )
    fun likesFromImports(): List<ImportedLike>

    @Query("SELECT * FROM import_session WHERE source = :source ORDER BY id DESC")
    fun importSessions(source: String): List<ImportSession>

    @Query("SELECT * FROM import_session WHERE source != :excluded ORDER BY id DESC")
    fun importSessionsExcept(excluded: String): List<ImportSession>

    @Query("SELECT * FROM import_session_song WHERE sessionId = :sessionId")
    fun importSessionSongs(sessionId: Long): List<ImportSessionSong>

    /** Every song an import session brought in, for the library sync to leave alone. */
    @Query("SELECT DISTINCT songId FROM import_session_song")
    fun importSessionSongIds(): List<String>

    /** Any other session that still has a claim on the song: it stays in the library for that one. */
    @Query("SELECT COUNT(*) FROM import_session_song WHERE songId = :songId AND sessionId != :sessionId")
    fun otherSessionsWithSong(songId: String, sessionId: Long): Int

    /** Another session from the same service still has the song, so it keeps that service's tag. */
    @Query(
        "SELECT COUNT(*) FROM import_session_song JOIN import_session ON import_session.id = import_session_song.sessionId " +
            "WHERE import_session_song.songId = :songId AND import_session.source = :source AND import_session.id != :sessionId"
    )
    fun otherSessionsFromSource(songId: String, source: String, sessionId: Long): Int

    @Query("DELETE FROM import_session_song WHERE sessionId = :sessionId")
    fun deleteImportSessionSongs(sessionId: Long)

    @Query("DELETE FROM import_session_song WHERE songId = :songId")
    fun deleteImportSessionSong(songId: String)

    /** Forgets that [source]'s imports brought the song in; other services' imports keep it. */
    @Query(
        "DELETE FROM import_session_song WHERE songId = :songId " +
            "AND sessionId IN (SELECT id FROM import_session WHERE source = :source)"
    )
    fun deleteImportSessionSong(songId: String, source: String)

    @Query("DELETE FROM import_session WHERE id = :sessionId")
    fun deleteImportSession(sessionId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM import_session WHERE id = :sessionId)")
    fun importSessionExists(sessionId: Long): Boolean

    /** A session that ended up bringing nothing in has nothing to undo, so it isn't kept. */
    @Query(
        "DELETE FROM import_session WHERE id = :sessionId " +
            "AND NOT EXISTS (SELECT 1 FROM import_session_song WHERE sessionId = :sessionId) " +
            "AND NOT EXISTS (SELECT 1 FROM imported_playlist WHERE sessionId = :sessionId)"
    )
    fun deleteImportSessionIfEmpty(sessionId: Long)

    // ---- imported playlists ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playlist: ImportedPlaylist)

    /** Which service each imported playlist came from. */
    @Query("SELECT * FROM imported_playlist")
    fun importedPlaylists(): Flow<List<ImportedPlaylist>>

    /** Where one playlist came from, for its menu's Re-sync; null for a playlist made here. */
    @Query("SELECT * FROM imported_playlist WHERE playlistId = :playlistId")
    fun importedPlaylist(playlistId: String): Flow<ImportedPlaylist?>

    @Query("SELECT * FROM imported_playlist WHERE playlistId = :playlistId")
    fun getImportedPlaylist(playlistId: String): ImportedPlaylist?

    /** The local copy of a service's playlist, found by its id there; the newest, if one was deleted and imported again. */
    @Query("SELECT * FROM imported_playlist WHERE source = :source AND remoteId = :remoteId ORDER BY importedAt DESC LIMIT 1")
    fun importedPlaylistByRemoteId(source: String, remoteId: String): ImportedPlaylist?

    /** remembers where the playlist lives and who made it, anything unknown keeps what's already saved */
    @Query(
        "UPDATE imported_playlist SET remoteId = COALESCE(:remoteId, remoteId), " +
            "remoteUrl = COALESCE(:remoteUrl, remoteUrl), lastSyncedAt = :syncedAt, " +
            "authorName = COALESCE(:authorName, authorName), authorAvatarUrl = COALESCE(:authorAvatarUrl, authorAvatarUrl), " +
            "authorUrl = COALESCE(:authorUrl, authorUrl) WHERE playlistId = :playlistId"
    )
    fun updateImportedPlaylistOrigin(
        playlistId: String,
        remoteId: String?,
        remoteUrl: String?,
        syncedAt: LocalDateTime,
        authorName: String?,
        authorAvatarUrl: String?,
        authorUrl: String?,
    )

    @Query("SELECT trackKey FROM imported_playlist_track WHERE playlistId = :playlistId")
    fun importedPlaylistTrackKeys(playlistId: String): List<String>

    /** About how many songs the playlist had on its service the last time it was read. */
    @Query("SELECT COUNT(*) FROM imported_playlist_track WHERE playlistId = :playlistId")
    fun importedPlaylistTrackCount(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertImportedPlaylistTracks(tracks: List<ImportedPlaylistTrack>)

    @Query("SELECT playlistId FROM imported_playlist WHERE sessionId = :sessionId")
    fun importSessionPlaylistIds(sessionId: Long): List<String>

    @Query("DELETE FROM imported_playlist WHERE playlistId = :playlistId")
    fun deleteImportedPlaylistRow(playlistId: String)

    @Query("DELETE FROM imported_playlist_track WHERE playlistId = :playlistId")
    fun deleteImportedPlaylistTracks(playlistId: String)

    @Transaction
    fun deleteImportedPlaylist(playlistId: String) {
        deleteImportedPlaylistRow(playlistId)
        deleteImportedPlaylistTracks(playlistId)
    }

    // ---- files imported from the phone ----

    /** Every file already in the library, so a storage scan only offers the new ones. */
    @Query("SELECT localUri FROM song WHERE localUri IS NOT NULL")
    fun localUris(): List<String>

    // how many songs, albums, playlists and artists show this picture: local songs share cover files, so one only goes with its last user
    @Query(
        "SELECT (SELECT COUNT(*) FROM song WHERE thumbnailUrl = :url) + (SELECT COUNT(*) FROM album WHERE thumbnailUrl = :url) + " +
            "(SELECT COUNT(*) FROM playlist WHERE thumbnailUrl = :url) + (SELECT COUNT(*) FROM artist WHERE thumbnailUrl = :url)"
    )
    fun thumbnailUsers(url: String): Int

    // lets go of every cover link that starts with prefix, for clearing the saved local covers in one go
    @Query("UPDATE song SET thumbnailUrl = NULL WHERE thumbnailUrl LIKE :prefix || '%'")
    fun forgetSongCovers(prefix: String)

    @Query("UPDATE album SET thumbnailUrl = NULL WHERE thumbnailUrl LIKE :prefix || '%'")
    fun forgetAlbumCovers(prefix: String)

    @Query("UPDATE playlist SET thumbnailUrl = NULL WHERE thumbnailUrl LIKE :prefix || '%'")
    fun forgetPlaylistCovers(prefix: String)

    @Query("UPDATE artist SET thumbnailUrl = NULL WHERE thumbnailUrl LIKE :prefix || '%'")
    fun forgetArtistCovers(prefix: String)

    // the songs and albums that still name an artist, so a name that got split into its artists only goes once nothing uses it
    @Query(
        "SELECT (SELECT COUNT(*) FROM song_artist_map WHERE artistId = :artistId) + " +
            "(SELECT COUNT(*) FROM album_artist_map WHERE artistId = :artistId)"
    )
    fun artistUses(artistId: String): Int

    @Query("DELETE FROM format WHERE id = :songId")
    fun deleteFormat(songId: String)

    @Query("DELETE FROM lyrics WHERE id = :songId")
    fun deleteLyrics(songId: String)

    /** Where each liked song was imported from, for Liked songs' import order. A song from two services has two rows. */
    @Query("SELECT imported_song.* FROM imported_song JOIN song ON song.id = imported_song.songId WHERE song.liked")
    fun likedImportSources(): Flow<List<ImportedSong>>

    /** The covers of the songs liked last, which Liked songs' own cover is coloured from. */
    @Query("SELECT thumbnailUrl FROM song WHERE liked AND thumbnailUrl IS NOT NULL ORDER BY likedDate DESC LIMIT 4")
    fun likedCovers(): Flow<List<String>>

    @Update
    fun update(artist: ArtistEntity)

    @Update
    fun update(album: AlbumEntity)

    @Update
    fun update(playlist: PlaylistEntity)

    @Update
    fun update(map: PlaylistSongMap)

    @Transaction
    fun update(
        artist: ArtistEntity,
        artistPage: ArtistPage,
        preferredThumbnailUrl: String? = null,
    ) {
        update(
            artist.copy(
                name = artistPage.artist.title,
                thumbnailUrl = preferredThumbnailUrl
                    ?: artistPage.artist.thumbnail?.resize(544, 544)
                    ?: artist.thumbnailUrl,
                lastUpdateTime = LocalDateTime.now()
            )
        )
    }

    @Transaction
    fun update(
        album: AlbumEntity,
        albumPage: AlbumPage,
        artists: List<ArtistEntity>? = emptyList(),
    ) {
        update(
            album.copy(
                id = albumPage.album.browseId,
                playlistId = albumPage.album.playlistId,
                title = albumPage.album.title,
                year = albumPage.album.year,
                thumbnailUrl = albumPage.album.thumbnail,
                songCount = albumPage.songs.size,
                duration = albumPage.songs.sumOf { it.duration ?: 0 },
                explicit = albumPage.album.explicit || albumPage.songs.any { it.explicit },
                description = albumPage.description ?: album.description,
            ),
        )
        if (artists?.size != albumPage.album.artists?.size) {
            artists?.forEach(::delete)
        }
        albumPage.songs
            .map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .onEach {
                val existingSong = getSongByIdBlocking(it.id)
                if (existingSong != null) {
                    update(existingSong, it)
                }
            }.mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index,
                )
            }.forEach(::upsert)

        albumPage.album.artists?.let { artists ->

            albumArtistMaps(album.id).forEach(::delete)
            artists
                .map { artist ->
                    ArtistEntity(
                        id = artist.id ?: artistByName(artist.name)?.id
                        ?: ArtistEntity.generateArtistId(),
                        name = artist.name,
                    )
                }.onEach(::insert)
                .mapIndexed { index, artist ->
                    AlbumArtistMap(
                        albumId = albumPage.album.browseId,
                        artistId = artist.id,
                        order = index,
                    )
                }.forEach(::insert)
        }
    }

    @Transaction
    fun update(playlistEntity: PlaylistEntity, playlistItem: PlaylistItem) {
        // read fresh: the sync walks every playlist slowly, and a copy from its start wrote over edits made meanwhile
        val current = playlistEntity(playlistEntity.id) ?: playlistEntity
        val updated = current.copy(
            name = playlistItem.title,
            browseId = playlistItem.id,
            // a cover made or picked in mochy stays, youtube's own picture went over it on every sync
            thumbnailUrl = current.thumbnailUrl.takeIf(PlaylistCoverStore::isManaged) ?: playlistItem.thumbnail,
            isEditable = playlistItem.isEditable,
            remoteSongCount = playlistItem.songCountText?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() },
            playEndpointParams = playlistItem.playEndpoint?.params,
            shuffleEndpointParams = playlistItem.shuffleEndpoint?.params,
            radioEndpointParams = playlistItem.radioEndpoint?.params
        )
        // skip writing when nothing changed so room doesn't invalidate every playlist observer during sync
        if (updated != current) update(updated)
    }

    @Upsert
    fun upsert(map: SongAlbumMap)

    @Upsert
    fun upsert(lyrics: LyricsEntity)

    @Upsert
    fun upsert(format: FormatEntity)

    @Upsert
    fun upsert(song: SongEntity)

    @Delete
    fun delete(song: SongEntity)

    @Delete
    fun delete(songArtistMap: SongArtistMap)

    @Delete
    fun delete(artist: ArtistEntity)

    @Delete
    fun delete(album: AlbumEntity)

    @Delete
    fun delete(albumArtistMap: AlbumArtistMap)

    @Delete
    fun delete(playlist: PlaylistEntity)

    @Delete
    fun delete(playlistSongMap: PlaylistSongMap)

    @Query("DELETE FROM playlist WHERE browseId = :browseId")
    fun deletePlaylistById(browseId: String)

    @Delete
    fun delete(lyrics: LyricsEntity)

    @Delete
    fun delete(searchHistory: SearchHistory)

    @Delete
    fun delete(event: Event)

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE songId = :songId")
    fun playlistSongMaps(songId: String): List<PlaylistSongMap>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId AND position >= :from ORDER BY position")
    fun playlistSongMaps(
        playlistId: String,
        from: Int,
    ): List<PlaylistSongMap>

    // bare snapshots for sync undo so auto-sync never runs multi-table joins just to record ids and dates
    @Query("SELECT id, likedDate FROM song WHERE liked")
    suspend fun likedSongSnapshots(): List<LikedSongSnapshot>

    @Query("SELECT id, inLibrary FROM song WHERE inLibrary IS NOT NULL")
    suspend fun librarySongSnapshots(): List<LibrarySongSnapshot>

    @Query("SELECT id FROM playlist WHERE browseId IS NOT NULL")
    suspend fun syncedPlaylistIds(): List<String>

    @Query("SELECT playlistId, songId, setVideoId FROM playlist_song_map WHERE playlistId IN (SELECT id FROM playlist WHERE browseId IS NOT NULL) ORDER BY playlistId, position")
    suspend fun syncedPlaylistEntries(): List<SyncedPlaylistEntrySnapshot>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT relatedSongId, COUNT(1) AS referredCount
              FROM related_song_map
              GROUP BY relatedSongId) map
                 JOIN song ON song.id = map.relatedSongId
        WHERE NOT EXISTS (SELECT 1 FROM event WHERE event.songId = song.id)
          AND song.totalPlayTime = 0
          AND song.isLocal = 0
          AND map.relatedSongId IN (
              SELECT relatedSongId
              FROM related_song_map
              WHERE songId IN (
                  SELECT songId FROM event ORDER BY rowId DESC LIMIT 20
              )
          )
        ORDER BY referredCount DESC, song.rowId DESC
        LIMIT :limit
        """,
    )
    fun notificationUnplayedRecommendations(limit: Int = 40): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM song
        WHERE song.isLocal = 0
          AND song.totalPlayTime = 0
          AND NOT EXISTS (SELECT 1 FROM event WHERE event.songId = song.id)
        ORDER BY song.rowId DESC
        LIMIT :limit
        """,
    )
    fun notificationUnplayedCachedSongs(limit: Int = 80): Flow<List<Song>>

    @Transaction
    @Query("""
        SELECT song.* FROM song
        WHERE song.liked = 1
          AND (song.likedDate IS NULL OR song.likedDate <= :olderThan OR song.totalPlayTime > 0)
          AND NOT EXISTS (SELECT 1 FROM event WHERE event.songId = song.id AND event.timestamp >= :recentSince)
        ORDER BY song.totalPlayTime DESC, song.rowId DESC
        LIMIT :limit
    """)
    fun notificationForgottenLikedSongs(olderThan: LocalDateTime, recentSince: Long, limit: Int): Flow<List<Song>>

    @Transaction
    @Query("SELECT album.*, 0 AS songCountListened, 0 AS timeListened FROM album WHERE bookmarkedAt IS NOT NULL AND isLocal = 0 ORDER BY bookmarkedAt DESC LIMIT :limit")
    fun notificationFavoriteAlbums(limit: Int = 10): Flow<List<Album>>

    @Transaction
    @Query("SELECT artist.*, 0 AS songCount, 0 AS timeListened FROM artist WHERE bookmarkedAt IS NOT NULL AND isLocal = 0 ORDER BY bookmarkedAt DESC LIMIT :limit")
    fun notificationFavoriteArtists(limit: Int = 10): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*, 0 AS songCountListened, 0 AS timeListened
        FROM album
        WHERE album.isLocal = 0
          AND EXISTS (
              SELECT 1
              FROM song_album_map candidate_album_song
              JOIN related_song_map candidate_relation
                ON candidate_relation.relatedSongId = candidate_album_song.songId
              WHERE candidate_album_song.albumId = album.id
                AND NOT EXISTS (
                    SELECT 1 FROM event WHERE event.songId = candidate_album_song.songId
                )
          )
          AND NOT EXISTS (
              SELECT 1
              FROM song_album_map heard_album_song
              JOIN event heard_album_event ON heard_album_event.songId = heard_album_song.songId
              WHERE heard_album_song.albumId = album.id
          )
        ORDER BY album.lastUpdateTime DESC
        LIMIT :limit
        """,
    )
    fun notificationDiscoveryAlbums(limit: Int = 20): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*, 0 AS songCountListened, 0 AS timeListened
        FROM album
        WHERE album.isLocal = 0
          AND NOT EXISTS (
              SELECT 1
              FROM song_album_map cached_album_song
              JOIN event cached_album_event ON cached_album_event.songId = cached_album_song.songId
              WHERE cached_album_song.albumId = album.id
          )
        ORDER BY album.lastUpdateTime DESC
        LIMIT :limit
        """,
    )
    fun notificationUnplayedCachedAlbums(limit: Int = 40): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               COUNT(DISTINCT candidate_artist_song.songId) AS songCount,
               0 AS timeListened
        FROM artist
        JOIN song_artist_map candidate_artist_song ON candidate_artist_song.artistId = artist.id
        JOIN related_song_map candidate_relation
          ON candidate_relation.relatedSongId = candidate_artist_song.songId
        LEFT JOIN notification_artist_scan scan ON scan.artistId = artist.id
        WHERE artist.isLocal = 0
          AND NOT EXISTS (
              SELECT 1
              FROM song_artist_map heard_artist_song
              JOIN event heard_artist_event ON heard_artist_event.songId = heard_artist_song.songId
              WHERE heard_artist_song.artistId = artist.id
          )
        GROUP BY artist.id
        ORDER BY COALESCE(scan.scannedAt, 0) ASC, songCount DESC, artist.lastUpdateTime DESC
        LIMIT :limit
        """,
    )
    fun notificationDiscoveryArtists(limit: Int = 20): Flow<List<Artist>>

    @Transaction
    @Query(
        """
        SELECT *,
               (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount
        FROM playlist
        WHERE playlist.id NOT IN ('LP_LIKED', 'LP_DOWNLOADED')
          AND (browseId IS NOT NULL OR EXISTS (
              SELECT 1 FROM playlist_song_map WHERE playlistId = playlist.id
          ))
        ORDER BY CASE WHEN browseId IS NOT NULL AND bookmarkedAt IS NULL THEN 0 ELSE 1 END,
                 lastUpdateTime DESC
        LIMIT :limit
        """,
    )
    fun notificationDiscoveryPlaylists(limit: Int = 20): Flow<List<Playlist>>
    @Query("SELECT * FROM notification_history WHERE dismissedAt IS NULL ORDER BY deliveredAt DESC")
    fun observeNotificationHistory(): Flow<List<NotificationHistoryEntity>>
    @Query("SELECT COUNT(*) FROM notification_history WHERE readAt IS NULL AND dismissedAt IS NULL")
    fun getUnreadNotificationCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM notification_history WHERE type = 'RECAP_AVAILABLE' AND readAt IS NULL AND dismissedAt IS NULL")
    fun getUnreadRecapNotificationCount(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertNotificationHistory(notification: NotificationHistoryEntity)
    @Query("UPDATE notification_history SET readAt = :readAt WHERE id = :id AND readAt IS NULL")
    fun markNotificationAsRead(id: String, readAt: Long)
    @Query("UPDATE notification_history SET readAt = :readAt WHERE readAt IS NULL AND dismissedAt IS NULL")
    fun markAllNotificationsAsRead(readAt: Long)
    @Query("DELETE FROM notification_history WHERE id = :id")
    fun deleteNotification(id: String)
    @Query("DELETE FROM notification_history")
    fun clearNotificationHistory()
    @Query("DELETE FROM notification_history WHERE id NOT IN (SELECT id FROM notification_history ORDER BY deliveredAt DESC LIMIT :maxEntries)")
    fun trimNotificationHistory(maxEntries: Int)

    @Query("SELECT * FROM notification_artist_scan WHERE artistId = :artistId LIMIT 1")
    suspend fun notificationArtistScan(artistId: String): NotificationArtistScan?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotificationArtistScan(scan: NotificationArtistScan)
    @Query("SELECT releaseId FROM notification_known_release WHERE artistId = :artistId")
    suspend fun knownNotificationReleaseIds(artistId: String): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertKnownNotificationReleases(releases: List<KnownNotificationRelease>)
    @Query("SELECT known.* FROM notification_known_release AS known JOIN artist ON artist.id = known.artistId WHERE known.pending = 1 AND known.releaseAt >= :since ORDER BY known.releaseAt DESC LIMIT :limit")
    suspend fun pendingNotificationReleases(since: Long, limit: Int): List<KnownNotificationRelease>
    @Query("SELECT known.* FROM notification_known_release AS known JOIN artist ON artist.id = known.artistId WHERE known.releaseAt >= :since AND known.releaseAt <= :now ORDER BY known.releaseAt DESC LIMIT :limit")
    suspend fun verifiedNotificationReleases(since: Long, now: Long, limit: Int): List<KnownNotificationRelease>
    @Query("UPDATE notification_known_release SET releaseAt = :releaseAt WHERE artistId = :artistId AND releaseId = :releaseId AND releaseAt = 0")
    suspend fun dateKnownNotificationRelease(artistId: String, releaseId: String, releaseAt: Long)
    @Query("UPDATE notification_known_release SET pending = 0 WHERE releaseId = :releaseId")
    fun markNotificationReleaseDelivered(releaseId: String)
    @Query("DELETE FROM notification_known_release WHERE observedAt < :cutoff")
    suspend fun trimKnownNotificationReleases(cutoff: Long)
    @Query("SELECT artist.* FROM artist LEFT JOIN notification_artist_scan scan ON scan.artistId = artist.id WHERE artist.isLocal = 0 AND artist.bookmarkedAt IS NOT NULL ORDER BY COALESCE(scan.scannedAt, 0) ASC, artist.bookmarkedAt DESC LIMIT :limit")
    suspend fun notificationFollowedArtists(limit: Int): List<ArtistEntity>
    @Query("SELECT COUNT(DISTINCT songId) FROM event WHERE timestamp >= :from AND timestamp < :to")
    suspend fun notificationPlayCountInRange(from: Long, to: Long): Int

    @RawQuery
    fun raw(supportSQLiteQuery: SupportSQLiteQuery): Int

    fun checkpoint() {
        raw("PRAGMA wal_checkpoint(FULL)".toSQLiteQuery())
    }
}

data class LikedSongSnapshot(
    val id: String,
    val likedDate: LocalDateTime?,
)

data class LibrarySongSnapshot(
    val id: String,
    val inLibrary: LocalDateTime,
)

data class SyncedPlaylistEntrySnapshot(
    val playlistId: String,
    val songId: String,
    val setVideoId: String?,
)

private val TIMESTAMP_NAME_REGEX = Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")

private fun String.looksLikeTimestampName(): Boolean = TIMESTAMP_NAME_REGEX.matches(trim())
