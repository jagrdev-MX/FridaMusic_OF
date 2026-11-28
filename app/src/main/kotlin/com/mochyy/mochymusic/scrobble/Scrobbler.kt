package com.mochyy.mochymusic.scrobble

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.LastFMUseNowPlaying
import com.mochyy.mochymusic.constants.LastFMUseSendLikes
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.dataStore
import com.music.lastfm.ScrobbleTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

// sends plays to every signed-in scrobble service through a disk queue so offline listens are never lost
@Singleton
class Scrobbler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = ScrobbleQueue(File(context.filesDir, "scrobble_queue.json"))
    private val sending = Mutex()

    // plays still waiting to be sent, shown on the settings page
    val pending: StateFlow<Int> get() = queue.size

    init {
        // plays left from last time go out as soon as the app is back
        scope.launch {
            queue.load()
            if (queue.size.value > 0) send()
        }
    }

    fun nowPlaying(track: ScrobbleTrack) {
        if (OfflineMode.isOn) return
        scope.launch {
            if (context.dataStore.data.first()[LastFMUseNowPlaying] == false) return@launch
            for ((site, session) in sites(includePaused = false)) {
                try {
                    site.backend.updateNowPlaying(session, track)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // nothing to keep, by the next try it's another song
                    if (e is ScrobbleBackendException && e.isSignedOut) signedOut(site)
                    Timber.tag(LOG_TAG).d(e, "${site.label} Now Playing didn't go through")
                }
            }
        }
    }

    // queues a play that counted, startedAt is unix seconds
    fun scrobble(track: ScrobbleTrack, startedAt: Long) {
        scope.launch {
            val sites = sites(includePaused = false).map { it.first }.toSet()
            if (sites.isEmpty()) return@launch
            queue.add(PendingScrobble(track, startedAt, sites))
            send()
        }
    }

    // mirrors a like here to every signed-in service when enabled
    fun love(artist: String, track: String, love: Boolean) {
        if (OfflineMode.isOn || artist.isBlank()) return
        scope.launch {
            if (context.dataStore.data.first()[LastFMUseSendLikes] != true) return@launch
            for ((site, session) in sites(includePaused = false)) {
                try {
                    site.backend.love(session, artist, track, love)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is ScrobbleBackendException && e.isSignedOut) signedOut(site)
                    Timber.tag(LOG_TAG).d(e, "${site.label} love didn't go through")
                }
            }
        }
    }

    // drains queued plays a batch at a time and schedules a workmanager retry when anything has to wait
    suspend fun send(): Boolean = sending.withLock {
        // offline mode keeps the app off the network; the next play after it's turned off sends these
        if (OfflineMode.isOn) return@withLock true
        var allSent = true
        // paused services still get plays from before the pause
        for ((site, session) in sites(includePaused = true)) {
            while (true) {
                val batch = queue.nextFor(site, site.backend.maxBatch)
                if (batch.isEmpty()) break
                try {
                    site.backend.scrobble(session, batch.map { it.track to it.startedAt })
                    queue.markSent(site, batch)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ScrobbleBackendException) {
                    when {
                        e.isSignedOut -> {
                            signedOut(site)
                            break
                        }
                        // turned down for good so drop it before it blocks every play behind it
                        e.isRejected -> {
                            Timber.tag(LOG_TAG).w(e, "${site.label} turned down ${batch.size} scrobbles")
                            queue.markSent(site, batch)
                        }
                        else -> {
                            allSent = false
                            break
                        }
                    }
                } catch (e: Exception) {
                    // no network, most likely
                    Timber.tag(LOG_TAG).d(e, "${site.label} scrobbles will be sent later")
                    allSent = false
                    break
                }
            }
        }
        if (!allSent) sendLater()
        allSent
    }

    // signs in with username and password and stores only the returned session key
    suspend fun signIn(site: ScrobbleSite, username: String, password: String): String {
        val (name, key) = site.backend.signInWithPassword(username.trim(), password)
        saveSession(site, name, key)
        return name
    }

    // signs in with a user token after verifying it against the service and keeps the validated token
    suspend fun signInWithToken(site: ScrobbleSite, token: String): String {
        val (name, key) = site.backend.signInWithToken(token.trim())
        saveSession(site, name, key)
        return name
    }

    private suspend fun saveSession(site: ScrobbleSite, name: String, key: String) {
        context.dataStore.edit {
            it[site.sessionKey] = key
            it[site.usernameKey] = name
            it[site.enabledKey] = true
        }
    }

    suspend fun signOut(site: ScrobbleSite) {
        context.dataStore.edit {
            it.remove(site.sessionKey)
            it.remove(site.usernameKey)
            it.remove(site.enabledKey)
        }
        queue.forget(site)
    }

    // forgets an account whose token or session was revoked on the server
    private suspend fun signedOut(site: ScrobbleSite) {
        signOut(site)
        val message = context.getString(R.string.scrobble_signed_out, site.label)
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }

    // signed-in services and their keys, including paused ones only when asked
    private suspend fun sites(includePaused: Boolean): List<Pair<ScrobbleSite, String>> {
        val prefs = context.dataStore.data.first()
        return ScrobbleSite.entries.mapNotNull { site ->
            val session = prefs[site.sessionKey]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            if (!includePaused && prefs[site.enabledKey] == false) return@mapNotNull null
            site to session
        }
    }

    // hands unfinished scrobbles to workmanager so they go out once the phone is back online
    private fun sendLater() {
        val request = OneTimeWorkRequestBuilder<ScrobbleSendWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(30, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    private companion object {
        const val LOG_TAG = "Scrobble"
        const val WORK_NAME = "scrobble_send"
    }
}
