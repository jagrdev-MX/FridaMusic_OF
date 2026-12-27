package com.jagr.fridamusic.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.jagr.fridamusic.db.entities.KnownNotificationRelease
import com.jagr.fridamusic.db.entities.NotificationArtistScan
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.constants.MusicRecommendationNotificationsKey
import com.mochyy.mochymusic.constants.NewReleaseNotificationsKey
import com.mochyy.mochymusic.constants.MutedArtistReleaseNotificationsKey
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Conservative daily catalog scan. A first successful scan establishes a baseline, not a launch. */
class NotificationReleaseRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.dataStore.data.first()
        if (prefs[MusicRecommendationNotificationsKey] != true || prefs[NewReleaseNotificationsKey] == false) return Result.success()
        val muted = prefs[MutedArtistReleaseNotificationsKey].orEmpty()
        val db = EntryPointAccessors.fromApplication(applicationContext, RecommendationNotificationWorkerEntryPoint::class.java).musicDatabase()
        scanForVerifiedReleases(db, muted)
        return Result.success()
    }

    companion object {
        /** Reused by the local-only forced release test, with a smaller scan budget. */
        internal suspend fun scanForVerifiedReleases(
            db: com.mochyy.mochymusic.db.MusicDatabase,
            muted: Set<String>,
            followedLimit: Int = 3,
            relatedLimit: Int = 2,
        ) {
            val followed = db.notificationFollowedArtists(200)
                .filter { it.isYouTubeArtist && it.id !in muted }.take(followedLimit)
            val followedIds = followed.mapTo(hashSetOf()) { it.id }
            val related = db.notificationDiscoveryArtists(40).first()
                .map { it.artist }
                .filter { it.isYouTubeArtist && it.id !in muted && it.id !in followedIds }
                .take(relatedLimit)
            val artists = followed + related
            for (artist in artists) {
                try {
                    withTimeoutOrNull(20_000) {
                        val page = CatalogBackend.artist(artist.id).getOrNull() ?: return@withTimeoutOrNull
                        val releases = page.sections.flatMap { it.items }.filterIsInstance<AlbumItem>()
                            .filter { it.browseId.isNotBlank() }.distinctBy { it.browseId }.take(80)
                        // An empty/error response is not an initialized baseline.
                        if (releases.isEmpty()) return@withTimeoutOrNull
                        val alreadyScanned = db.notificationArtistScan(artist.id) != null
                        val known = db.knownNotificationReleaseIds(artist.id).toHashSet()
                        val latest = CanvasBackend.cachedEditorial(artist.name) ?: CanvasBackend.artistEditorial(artist.name)
                        val verifiedDate = latest?.latestRelease?.releaseDate
                            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        val age = verifiedDate?.let { ChronoUnit.DAYS.between(it, LocalDate.now()) }
                        val verified = if (verifiedDate != null && age != null && age in 0..14) {
                            releases.firstOrNull {
                                normalized(it.title) == normalized(latest?.latestRelease?.name.orEmpty()) &&
                                    (it.year == null || it.year == verifiedDate.year)
                            }
                        } else null
                        val now = System.currentTimeMillis()
                        val verifiedReleaseAt = verifiedDate?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
                        if (verified != null && verified.browseId in known) {
                            db.dateKnownNotificationRelease(artist.id, verified.browseId, verifiedReleaseAt)
                        }
                        db.insertKnownNotificationReleases(releases.filterNot { it.browseId in known }.map { album ->
                            val pending = alreadyScanned && album.browseId == verified?.browseId
                            KnownNotificationRelease(
                                artistId = artist.id, releaseId = album.browseId, observedAt = now,
                                releaseAt = if (album.browseId == verified?.browseId) verifiedReleaseAt else 0L,
                                title = album.title, artistName = artist.name, artworkUrl = album.thumbnail, pending = pending,
                            )
                        })
                        db.upsertNotificationArtistScan(NotificationArtistScan(artist.id, now))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Transient provider failures must not establish a baseline.
                }
            }
        }

        private fun normalized(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N}]+"), "")
    }
}
