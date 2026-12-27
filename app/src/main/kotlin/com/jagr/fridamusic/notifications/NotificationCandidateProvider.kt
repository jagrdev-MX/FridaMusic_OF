package com.jagr.fridamusic.notifications

import android.net.Uri
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.ui.screens.recap.RecapMinSongs
import com.mochyy.mochymusic.ui.screens.recap.RecapFirstDay
import com.mochyy.mochymusic.ui.screens.recap.RecapRepository
import com.mochyy.mochymusic.ui.screens.recap.RecapAvailability
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.recap.RewrapMinSongs
import com.mochyy.mochymusic.ui.screens.recap.loadRewarpYear
import com.mochyy.mochymusic.ui.screens.recap.rewrapYearFor
import com.mochyy.mochymusic.ui.screens.recap.toStoredMillis
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

internal class NotificationCandidateProvider(
    private val database: MusicDatabase,
) {
    suspend fun getCandidates(now: Long, mutedArtistIds: Set<String>, includeVerifiedReleasePreview: Boolean = false): List<NotificationCandidate> {
        val relatedUnseenPool = database
            .notificationUnplayedRecommendations(limit = UNSEEN_QUERY_LIMIT)
            .first()
            .rotateForDay(now)
        val cachedUnseenPool = database
            .notificationUnplayedCachedSongs(limit = CACHED_UNSEEN_QUERY_LIMIT)
            .first()
            .rotateForDay(now, salt = DAILY_DISCOVER_ROTATION_SALT)
        val unseenPool = (relatedUnseenPool + cachedUnseenPool).distinctBy { song -> song.id }
        val artistArtworkFallbacks = buildMap {
            unseenPool.forEach { song ->
                val artworkUrl = song.thumbnailUrl ?: return@forEach
                song.artists.forEach { artist -> putIfAbsent(artist.id, artworkUrl) }
            }
        }
        val recommendedCache = cachedUnseenPool.filterIndexed { index, _ -> index % 2 == 0 }
        val discoveryCache = cachedUnseenPool.filterIndexed { index, _ -> index % 2 != 0 }
        val recommendations = (relatedUnseenPool.take(SONG_TYPE_LIMIT) + recommendedCache.take(SONG_CACHE_SHARE))
            .distinctBy { it.id }.take(SONG_TYPE_LIMIT)
        val recommendationIds = recommendations.mapTo(hashSetOf()) { song -> song.id }
        val dailyDiscover = (discoveryCache + cachedUnseenPool)
            .filterNot { song -> song.id in recommendationIds }
            .distinctBy { it.id }
            .ifEmpty { cachedUnseenPool }
            .take(SONG_TYPE_LIMIT)
        val pendingReleases = database.pendingNotificationReleases(now - TimeUnit.DAYS.toMillis(14), TYPE_LIMIT)
        val releases = (pendingReleases + if (includeVerifiedReleasePreview) {
            database.verifiedNotificationReleases(now - TimeUnit.DAYS.toMillis(14), now, TYPE_LIMIT)
        } else emptyList()).distinctBy { it.releaseId }
            .filterNot { it.artistId in mutedArtistIds }
        val forgottenFavorites = (database.forgottenFavorites(now).first() +
            database.notificationForgottenLikedSongs(
                olderThan = LocalDateTime.now().minusDays(7),
                recentSince = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
                    .minusDays(30).toStoredMillis(),
                limit = SONG_TYPE_LIMIT,
            ).first()).distinctBy { it.id }.rotateForDay(now, salt = FORGOTTEN_ROTATION_SALT).take(SONG_TYPE_LIMIT)
        val recentlyPlayedSongs = database.recentlyPlayedSongs(
            limit = RECENT_SONG_QUERY_LIMIT,
        ).first().rotateForDay(now, salt = KEEP_LISTENING_ROTATION_SALT)
        val recentlyPlayedIds = recentlyPlayedSongs.mapTo(hashSetOf()) { song -> song.id }
        val favoriteAlbums = database
            .notificationFavoriteAlbums(FAVORITE_SHARE)
            .first()
            .filterNot { album -> album.album.isLocal }
            .take(FAVORITE_SHARE)
        val discoveryAlbums = database.notificationDiscoveryAlbums(limit = QUERY_LIMIT).first()
        val cachedAlbums = database.notificationUnplayedCachedAlbums(limit = ALBUM_QUERY_LIMIT).first()
        val albumDiscoveryPool = (discoveryAlbums + cachedAlbums)
            .distinctBy { album -> album.id }
            .rotateForDay(now, salt = ALBUM_ROTATION_SALT)
        val albums = (albumDiscoveryPool.take(TYPE_LIMIT - FAVORITE_SHARE) + favoriteAlbums)
            .distinctBy { album -> album.id }
            .take(TYPE_LIMIT)
        val followedArtists = database
            .notificationFavoriteArtists(FAVORITE_SHARE)
            .first()
            .filterNot { artist -> artist.artist.isLocal }
            .take(FAVORITE_SHARE)
        val followedArtistIds = followedArtists.mapTo(hashSetOf()) { it.id }
        val artists = (database.notificationDiscoveryArtists(limit = QUERY_LIMIT).first()
            .filterNot { it.id in followedArtistIds } + followedArtists)
            .distinctBy { artist -> artist.id }
            .rotateForDay(now, salt = ARTIST_ROTATION_SALT)
            .take(TYPE_LIMIT)
        val playlists = database.notificationDiscoveryPlaylists(limit = QUERY_LIMIT).first()
            .rotateForDay(now, salt = PLAYLIST_ROTATION_SALT).take(TYPE_LIMIT)

        val candidates = buildList {
            addAll(recapCandidates(now))
            releases.mapNotNullTo(this) { release ->
                if (release.releaseId.isBlank() || release.title.isBlank()) return@mapNotNullTo null
                NotificationCandidate(
                    id = "new_release:${release.releaseId}",
                    type = NotificationCandidateType.NEW_RELEASE,
                    priority = NotificationPolicy.Priority.NEW_RELEASE,
                    title = release.title,
                    contentId = release.releaseId,
                    contentType = NotificationContentType.ALBUM,
                    artistName = release.artistName,
                    artworkUrl = release.artworkUrl,
                    deepLink = deepLink("album", release.releaseId),
                    source = if (release.pending) "followed_or_related_artist_verified_release" else "internal_verified_release_preview",
                    reason = if (release.pending) "New catalog ID after baseline, with independently verified release date"
                        else "Internal preview of independently dated catalog release",
                    timestamp = release.releaseAt,
                )
            }
            recommendations.mapNotNullTo(this) { song ->
                song.toSongCandidate(
                    type = NotificationCandidateType.RECOMMENDED_SONG,
                    priority = NotificationPolicy.Priority.RECOMMENDATION,
                    source = "cached_unplayed_recommendations",
                    reason = "Unplayed cached recommendation related to listening history",
                    timestamp = now,
                )
            }
            dailyDiscover.mapNotNullTo(this) { song ->
                song.toSongCandidate(
                    type = NotificationCandidateType.DAILY_DISCOVER,
                    priority = NotificationPolicy.Priority.DAILY_DISCOVER,
                    source = "cached_unplayed_daily_discover",
                    reason = "Unplayed discovery candidate rotated for the local day",
                    timestamp = now,
                )
            }
            forgottenFavorites.mapNotNullTo(this) { song ->
                song.toSongCandidate(
                    type = NotificationCandidateType.FORGOTTEN_FAVORITE,
                    priority = NotificationPolicy.Priority.FORGOTTEN_FAVORITE,
                    source = "local_forgotten_favorites",
                    reason = "Previously played often but not played recently",
                    timestamp = now,
                )
            }
            recentlyPlayedSongs.mapNotNullTo(this) { song ->
                song.toSongCandidate(
                    type = NotificationCandidateType.KEEP_LISTENING,
                    priority = NotificationPolicy.Priority.KEEP_LISTENING,
                    source = "local_recent_history",
                    reason = "Recently played content",
                    timestamp = now,
                )
            }
            albums.mapNotNullTo(this) { album ->
                if (album.album.isLocal || album.id.isBlank() || album.title.isBlank()) return@mapNotNullTo null
                val isFavorite = album.album.bookmarkedAt != null
                NotificationCandidate(
                    id = "album:${album.id}",
                    type = NotificationCandidateType.ALBUM,
                    priority = NotificationPolicy.Priority.ALBUM,
                    title = album.title,
                    contentId = album.id,
                    contentType = NotificationContentType.ALBUM,
                    artistName = album.artists.joinToString(", ") { it.name },
                    artworkUrl = album.thumbnailUrl,
                    deepLink = deepLink("album", album.id),
                    source = if (isFavorite) "liked_album_library" else "cached_unheard_related_albums",
                    reason = if (isFavorite) {
                        "Album explicitly saved in the local library"
                    } else {
                        "Unheard album connected to cached recommendations"
                    },
                    timestamp = now,
                )
            }
            artists.mapNotNullTo(this) { artist ->
                if (
                    artist.artist.isLocal ||
                    !artist.artist.isYouTubeArtist ||
                    artist.id.isBlank() ||
                    artist.title.isBlank()
                ) return@mapNotNullTo null
                val isFollowed = artist.artist.bookmarkedAt != null
                NotificationCandidate(
                    id = "artist:${artist.id}",
                    type = NotificationCandidateType.ARTIST,
                    priority = NotificationPolicy.Priority.ARTIST,
                    title = artist.title,
                    contentId = artist.id,
                    contentType = NotificationContentType.ARTIST,
                    artworkUrl = artist.thumbnailUrl ?: artistArtworkFallbacks[artist.id],
                    deepLink = deepLink("artist", artist.id),
                    source = if (isFollowed) "followed_artist_library" else "cached_unheard_related_artists",
                    reason = if (isFollowed) {
                        "Artist explicitly followed in the local library"
                    } else {
                        "Unheard artist connected to cached recommendations"
                    },
                    timestamp = now,
                )
            }
            playlists.mapNotNullTo(this) { playlist ->
                if (playlist.id.isBlank() || playlist.title.isBlank()) {
                    return@mapNotNullTo null
                }
                val remoteId = playlist.playlist.browseId
                val destination = if (remoteId.isNullOrBlank()) {
                    deepLink("local-playlist", playlist.id)
                } else {
                    deepLink("playlist", remoteId)
                }
                NotificationCandidate(
                    id = "playlist:${playlist.id}",
                    type = NotificationCandidateType.PLAYLIST,
                    priority = NotificationPolicy.Priority.PLAYLIST,
                    title = playlist.title,
                    contentId = playlist.id,
                    contentType = NotificationContentType.PLAYLIST,
                    artworkUrl = playlist.thumbnails.firstOrNull(),
                    deepLink = destination,
                    source = if (remoteId.isNullOrBlank()) "local_saved_playlist" else "cached_remote_playlist",
                    reason = if (remoteId.isNullOrBlank()) "Nonempty playlist in local library"
                        else "Remote playlist metadata cached by normal discovery flows",
                    timestamp = now,
                )
            }

            (recentlyPlayedSongs + cachedUnseenPool)
                .distinctBy { song -> song.id }
                .rotateForDay(now, salt = RETENTION_ROTATION_SALT)
                .take(RETENTION_CANDIDATE_LIMIT)
                .forEach { recentSong ->
                add(
                    NotificationCandidate(
                        id = "retention:${recentSong.id}",
                        type = NotificationCandidateType.RETENTION,
                        priority = NotificationPolicy.Priority.RETENTION,
                        title = recentSong.title.ifBlank { "FridaMusic" },
                        contentId = "home:${recentSong.id}",
                        contentType = NotificationContentType.HOME,
                        artistName = recentSong.artists.joinToString(", ") { it.name },
                        artworkUrl = recentSong.thumbnailUrl,
                        deepLink = "fridamusic://home",
                        source = if (recentSong.id in recentlyPlayedIds) {
                            "local_listening_context"
                        } else {
                            "cached_unplayed_context"
                        },
                        reason = "Friendly contextual reminder",
                        timestamp = now,
                    ),
                )
            }
        }

        return candidates
            .filter(NotificationCandidate::isValid)
            .sortedByDescending(NotificationCandidate::priority)
            .distinctBy { candidate -> "${candidate.type}:${candidate.contentType}:${candidate.contentId}" }
    }

    private fun Song.toSongCandidate(
        type: NotificationCandidateType,
        priority: Int,
        source: String,
        reason: String,
        timestamp: Long,
    ): NotificationCandidate? {
        val albumId = album?.id
        if (id.isBlank() || title.isBlank()) return null
        return NotificationCandidate(
            id = "${type.name.lowercase()}:$id",
            type = type,
            priority = priority,
            title = title,
            contentId = id,
            contentType = NotificationContentType.SONG,
            artistName = artists.joinToString(", ") { it.name },
            artworkUrl = thumbnailUrl,
            deepLink = if (!song.isLocal && !albumId.isNullOrBlank()) deepLink("album", albumId)
                else if (song.isLocal) "fridamusic://history"
                else deepLink("search", listOf(title, artists.joinToString(" ") { it.name }).joinToString(" ").trim()),
            source = source,
            reason = reason,
            timestamp = timestamp,
        )
    }

    private fun <T> List<T>.rotateForDay(now: Long, salt: Int = 0): List<T> {
        if (size < 2) return this
        val dayOfYear = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).dayOfYear
        val offset = Math.floorMod(dayOfYear + salt, size)
        return drop(offset) + take(offset)
    }

    private fun deepLink(host: String, id: String): String =
        "fridamusic://$host/${Uri.encode(id)}"

    private suspend fun recapCandidates(now: Long): List<NotificationCandidate> {
        val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        fun candidate(kind: String, range: StatsRange): NotificationCandidate = NotificationCandidate(
            id = "recap:$kind:${range.year}:${range.month}",
            type = NotificationCandidateType.RECAP_AVAILABLE,
            priority = NotificationPolicy.Priority.RECAP,
            title = range.label,
            contentId = "$kind:${range.year}:${range.month}",
            contentType = NotificationContentType.RECAP,
            deepLink = "fridamusic://recap?period=$kind&year=${range.year}&month=${range.month}",
            source = "local_listening_recap",
            reason = "Recap unlocked by the same local listening rules as its screen",
            timestamp = minOf(now, range.endExclusive.toStoredMillis()),
        )
        return buildList {
            rewrapYearFor(today)?.let { year ->
                val range = StatsRange.yearOf(LocalDate.of(year, 1, 1))
                if (database.notificationPlayCountInRange(range.start.toStoredMillis(), range.endExclusive.toStoredMillis()) >= RewrapMinSongs &&
                    loadRewarpYear(database, today)?.first?.range == range
                ) add(candidate("year", range))
            }
            val monthDate = if (today.dayOfMonth < RecapFirstDay) today.minusMonths(1) else today
            val range = StatsRange.monthOf(monthDate)
            if (database.notificationPlayCountInRange(range.start.toStoredMillis(), range.endExclusive.toStoredMillis()) >= RecapMinSongs) {
                val available = RecapRepository.recapFor(database, today) as? RecapAvailability.Ready
                if (available?.stats?.range == range) add(candidate("month", range))
            }
        }
    }
    private companion object {
        const val QUERY_LIMIT = 40
        const val TYPE_LIMIT = 32
        const val SONG_TYPE_LIMIT = 40
        const val SONG_CACHE_SHARE = 20
        const val FAVORITE_SHARE = 8
        const val UNSEEN_QUERY_LIMIT = 80
        const val CACHED_UNSEEN_QUERY_LIMIT = 120
        const val RECENT_SONG_QUERY_LIMIT = 80
        const val ALBUM_QUERY_LIMIT = 60
        const val RETENTION_CANDIDATE_LIMIT = 32
        const val DAILY_DISCOVER_ROTATION_SALT = 13
        const val ALBUM_ROTATION_SALT = 7
        const val ARTIST_ROTATION_SALT = 19
        const val PLAYLIST_ROTATION_SALT = 31
        const val FORGOTTEN_ROTATION_SALT = 23
        const val KEEP_LISTENING_ROTATION_SALT = 37
        const val RETENTION_ROTATION_SALT = 41
    }
}
