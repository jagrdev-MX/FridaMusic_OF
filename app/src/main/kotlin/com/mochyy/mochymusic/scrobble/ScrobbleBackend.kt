package com.mochyy.mochymusic.scrobble

import com.music.lastfm.Audioscrobbler
import com.music.lastfm.AudioscrobblerException
import com.music.lastfm.ScrobbleTrack

// how each scrobbling service asks the user to prove who they are
enum class ScrobbleAuthMode {
    PASSWORD,
    TOKEN,
}

// errors returned by a scrobbling service, flattened so the queue and sign-in sheet treat every service the same
class ScrobbleBackendException(
    message: String,
    val isSignedOut: Boolean = false,
    val isRejected: Boolean = false,
    val isTemporary: Boolean = false,
    val isWrongLogin: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

// common interface over audioscrobbler (last.fm, libre.fm) and listenbrainz
interface ScrobbleBackend {
    val isConfigured: Boolean
    val maxBatch: Int
    val maxAgeSeconds: Long?

    suspend fun signInWithPassword(username: String, password: String): Pair<String, String> =
        throw UnsupportedOperationException("password sign-in isn't used by this service")

    suspend fun signInWithToken(token: String): Pair<String, String> =
        throw UnsupportedOperationException("token sign-in isn't used by this service")

    suspend fun updateNowPlaying(sessionKey: String, track: ScrobbleTrack)

    suspend fun scrobble(sessionKey: String, plays: List<Pair<ScrobbleTrack, Long>>)

    suspend fun love(sessionKey: String, artist: String, track: String, love: Boolean)
}

// wraps the audioscrobbler 2.0 client so last.fm and libre.fm share the scrobbler with listenbrainz
internal class AudioscrobblerBackend(private val api: Audioscrobbler) : ScrobbleBackend {
    override val isConfigured: Boolean get() = api.isConfigured
    override val maxBatch: Int = Audioscrobbler.MAX_BATCH
    override val maxAgeSeconds: Long = 14L * 24 * 60 * 60

    override suspend fun signInWithPassword(username: String, password: String): Pair<String, String> = wrap {
        val session = api.getMobileSession(username, password)
        session.name to session.key
    }

    override suspend fun updateNowPlaying(sessionKey: String, track: ScrobbleTrack) = wrap {
        api.updateNowPlaying(sessionKey, track)
    }

    override suspend fun scrobble(sessionKey: String, plays: List<Pair<ScrobbleTrack, Long>>) = wrap {
        api.scrobble(sessionKey, plays)
    }

    override suspend fun love(sessionKey: String, artist: String, track: String, love: Boolean) = wrap {
        api.love(sessionKey, artist, track, love)
    }

    private inline fun <T> wrap(block: () -> T): T = try {
        block()
    } catch (e: AudioscrobblerException) {
        throw ScrobbleBackendException(
            message = e.message ?: "Audioscrobbler error ${e.code}",
            isSignedOut = e.isSignedOut,
            isRejected = e.isRejected,
            isTemporary = e.isTemporary,
            isWrongLogin = e.isWrongLogin,
            cause = e,
        )
    }
}
