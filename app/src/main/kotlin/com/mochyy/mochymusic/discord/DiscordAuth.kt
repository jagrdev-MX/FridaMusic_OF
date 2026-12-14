// DiscordAuth.kt

package com.mochyy.mochymusic.discord

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.constants.DiscordAccessTokenKey
import com.mochyy.mochymusic.constants.DiscordLoginStateKey
import com.mochyy.mochymusic.constants.DiscordLoginVerifierKey
import com.mochyy.mochymusic.constants.DiscordProfileKey
import com.mochyy.mochymusic.constants.DiscordRefreshTokenKey
import com.mochyy.mochymusic.constants.DiscordTokenExpiresAtKey
import com.mochyy.mochymusic.utils.Pkce
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import timber.log.Timber
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Where a Discord sign-in is, for the Discord page. */
sealed interface DiscordLogin {
    data object Idle : DiscordLogin
    /** Discord's page is open in the browser */
    data object InBrowser : DiscordLogin
    /** back from the browser, swapping the code for a token */
    data object Finishing : DiscordLogin
    data class Failed(val message: String) : DiscordLogin
}

// signing in to discord on discord's own page in the browser, oauth with pkce so no secret ships inside mochy and the password never passes through it, discord sends the browser back to the callback and the login activity hands that to finish
@Singleton
class DiscordAuth @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshing = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private val _login = MutableStateFlow<DiscordLogin>(DiscordLogin.Idle)
    val login: StateFlow<DiscordLogin> = _login.asStateFlow()

    val isConfigured: Boolean get() = ClientId.isNotBlank()

    val signedIn: Flow<Boolean> = context.dataStore.data
        .map { it[ClientIdKey] == ClientId && it[DiscordAccessTokenKey] != null }
        .distinctUntilChanged()

    val profile: Flow<DiscordProfile?> = context.dataStore.data
        .map { it[DiscordProfileKey] }
        .distinctUntilChanged()
        .map { DiscordProfile.fromJson(it) }

    // the page to send the user to, the check value and the pkce verifier are saved first since android may close mochy while the browser is in front
    suspend fun loginUri(): Uri {
        ensureCurrentApplication()
        val state = Pkce.randomCode(24)
        val verifier = Pkce.randomCode(64)
        context.dataStore.edit {
            it[DiscordLoginStateKey] = "${System.currentTimeMillis()}|$state"
            it[DiscordLoginVerifierKey] = verifier
        }
        _login.value = DiscordLogin.InBrowser
        return Uri.parse("https://discord.com/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", ClientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", RedirectUri)
            .appendQueryParameter("scope", Scopes)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", Pkce.challengeOf(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    /** For [DiscordLoginActivity], which closes straight away while this carries on. */
    fun handleRedirect(redirect: Uri) {
        scope.launch { finish(redirect) }
    }

    /** The user came back from the browser, ready or not. */
    suspend fun finish(redirect: Uri) {
        ensureCurrentApplication()
        if (redirect.scheme != "discord-$ClientId" || redirect.host != null || redirect.path != "/authorize/callback") {
            _login.value = DiscordLogin.Failed("That Discord callback does not belong to FridaMusic.")
            return
        }
        val prefs = context.dataStore.data.first()
        val storedState = prefs[DiscordLoginStateKey]
        val verifier = prefs[DiscordLoginVerifierKey]
        val (createdAt, expectedState) = parsePendingState(storedState)
        val expired = createdAt > 0L && System.currentTimeMillis() - createdAt > OAuthStateTtlMs
        val givenState = redirect.getQueryParameter("state")
        // a link that doesn't belong to the login we started is ignored without aborting an active login
        if (expectedState == null || verifier == null || expired || givenState == null ||
            !MessageDigest.isEqual(expectedState.toByteArray(Charsets.UTF_8), givenState.toByteArray(Charsets.UTF_8))
        ) {
            if (expired) {
                context.dataStore.edit {
                    it.remove(DiscordLoginStateKey)
                    it.remove(DiscordLoginVerifierKey)
                }
            }
            _login.value = DiscordLogin.Failed("That sign-in link had expired. Try logging in again.")
            return
        }
        context.dataStore.edit {
            it.remove(DiscordLoginStateKey)
            it.remove(DiscordLoginVerifierKey)
        }
        val code = redirect.getQueryParameter("code")
        if (code == null) {
            _login.value = DiscordLogin.Failed(
                if (redirect.getQueryParameter("error") == "access_denied") {
                    "You said no on Discord's page, so FridaMusic isn't connected."
                } else {
                    "Discord didn't let the sign-in through. Try again."
                },
            )
            return
        }

        _login.value = DiscordLogin.Finishing
        try {
            val reply = DiscordHttp.postForm(
                "/oauth2/token",
                mapOf(
                    "client_id" to ClientId,
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to RedirectUri,
                    "code_verifier" to verifier,
                ),
            )
            check(reply.ok) { "token exchange failed: HTTP ${reply.code} ${reply.body.take(200)}" }
            val token = saveTokens(reply.body)
            val profile = DiscordProfile.fetch(token)
            context.dataStore.edit { it[DiscordProfileKey] = profile.toJson() }
            _login.value = DiscordLogin.Idle
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(LogTag).w(e, "Discord sign-in didn't finish")
            _login.value = DiscordLogin.Failed("Couldn't finish signing in to Discord. Check your connection and try again.")
        }
    }

    /** The user closed the browser without finishing; the page goes back to its button. */
    fun cancelWaiting() {
        if (_login.value == DiscordLogin.InBrowser) {
            _login.value = DiscordLogin.Idle
            scope.launch {
                context.dataStore.edit {
                    it.remove(DiscordLoginStateKey)
                    it.remove(DiscordLoginVerifierKey)
                }
            }
        }
    }

    fun dismissProblem() {
        if (_login.value is DiscordLogin.Failed) _login.value = DiscordLogin.Idle
    }

    /** A token that still works, renewed first when it's about to run out. Null when signed out. */
    suspend fun accessToken(): String? {
        ensureCurrentApplication()
        val prefs = context.dataStore.data.first()
        val token = prefs[DiscordAccessTokenKey] ?: return null
        val expiresAt = prefs[DiscordTokenExpiresAtKey] ?: 0L
        if (expiresAt == 0L || System.currentTimeMillis() < expiresAt - RenewEarlyMs) return token
        return renew(token)
    }

    // discord turned the token down so renew it once, and if discord says the login itself is gone because the user removed mochy from their authorised apps then sign out so the page says so
    suspend fun renew(rejected: String): String? = refreshing.withLock {
        ensureCurrentApplication()
        val prefs = context.dataStore.data.first()
        val current = prefs[DiscordAccessTokenKey] ?: return@withLock null
        // someone else renewed it while this waited
        if (current != rejected) return@withLock current
        val refreshToken = prefs[DiscordRefreshTokenKey] ?: return@withLock null.also { signOutHere() }
        val reply = try {
            DiscordHttp.postForm(
                "/oauth2/token",
                mapOf(
                    "client_id" to ClientId,
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // offline: keep the old one and try again next time
            return@withLock current
        }
        when {
            reply.ok -> saveTokens(reply.body)
            reply.code in 400..401 -> null.also { signOutHere() }
            else -> current
        }
    }

    /** The name, picture and bio again, for when the page opens: people change them. */
    suspend fun refreshProfile() {
        val token = accessToken() ?: return
        runCatching { DiscordProfile.fetch(token) }
            .onSuccess { profile -> context.dataStore.edit { it[DiscordProfileKey] = profile.toJson() } }
    }

    /** Signs out here and tells Discord to forget both the refresh and access tokens too. */
    suspend fun logOut() {
        ensureCurrentApplication()
        val prefs = context.dataStore.data.first()
        val accessToken = prefs[DiscordAccessTokenKey]
        val refreshToken = prefs[DiscordRefreshTokenKey]
        signOutHere()
        if (refreshToken != null) {
            runCatching {
                DiscordHttp.postForm(
                    "/oauth2/token/revoke",
                    mapOf("client_id" to ClientId, "token" to refreshToken, "token_type_hint" to "refresh_token"),
                )
            }
        }
        if (accessToken != null) {
            runCatching {
                DiscordHttp.postForm(
                    "/oauth2/token/revoke",
                    mapOf("client_id" to ClientId, "token" to accessToken, "token_type_hint" to "access_token"),
                )
            }
        }
    }

    // older mochy builds logged in by reading the account's own login token out of a web page, that token can do anything the account can so it's wiped rather than left lying around
    suspend fun forgetOldLogin() {
        val prefs = context.dataStore.data.first()
        if (LegacyKeys.none { prefs.contains(it) }) return
        context.dataStore.edit { stored -> LegacyKeys.forEach { stored.remove(it) } }
    }

    /** Legacy tokens have no application marker; never send them to the new Android application. */
    suspend fun ensureCurrentApplication() {
        context.dataStore.edit { stored ->
            if (stored[ClientIdKey] != ClientId) {
                stored.remove(DiscordAccessTokenKey)
                stored.remove(DiscordRefreshTokenKey)
                stored.remove(DiscordTokenExpiresAtKey)
                stored.remove(DiscordProfileKey)
                stored.remove(DiscordLoginStateKey)
                stored.remove(DiscordLoginVerifierKey)
                stored[ClientIdKey] = ClientId
            }
        }
    }

    private suspend fun signOutHere() {
        context.dataStore.edit {
            it.remove(DiscordAccessTokenKey)
            it.remove(DiscordRefreshTokenKey)
            it.remove(DiscordTokenExpiresAtKey)
            it.remove(DiscordProfileKey)
        }
    }

    /** Stores what Discord's token endpoint sent and returns the new access token. */
    private suspend fun saveTokens(body: String): String {
        val reply = json.parseToJsonElement(body).jsonObject
        val access = reply["access_token"]?.jsonPrimitive?.contentOrNull ?: error("no access token in Discord's reply")
        val refresh = reply["refresh_token"]?.jsonPrimitive?.contentOrNull
        val expiresIn = reply["expires_in"]?.jsonPrimitive?.longOrNull ?: 0L
        context.dataStore.edit {
            it[ClientIdKey] = ClientId
            it[DiscordAccessTokenKey] = access
            if (refresh != null) it[DiscordRefreshTokenKey] = refresh
            it[DiscordTokenExpiresAtKey] = if (expiresIn > 0) System.currentTimeMillis() + expiresIn * 1000 else 0L
        }
        return access
    }

    companion object {
        private const val LogTag = "DiscordAuth"
        private val ClientIdKey = stringPreferencesKey("discordOAuthClientId")

        val ClientId: String get() = BuildConfig.DISCORD_CLIENT_ID
        val RedirectUri: String get() = "discord-$ClientId:/authorize/callback"

        // Presence scope for this public OAuth client; consent does not guarantee that the legacy Gateway transport is accepted.
        private const val Scopes = "openid identify sdk.social_layer_presence"

        /** renew a little before Discord's deadline, so a long song never meets an expired token */
        private const val RenewEarlyMs = 10 * 60_000L
        private const val OAuthStateTtlMs = 15 * 60_000L

        private fun parsePendingState(raw: String?): Pair<Long, String?> {
            if (raw.isNullOrBlank()) return 0L to null
            val sep = raw.indexOf('|')
            if (sep <= 0) return 0L to raw
            val ts = raw.substring(0, sep).toLongOrNull() ?: return 0L to raw
            val state = raw.substring(sep + 1).takeIf { it.isNotEmpty() } ?: return 0L to null
            return ts to state
        }

        private val LegacyKeys: List<Preferences.Key<*>> = listOf(
            "discordToken", "discordUsername", "discordName", "discordAvatar", "discordStatus",
            "discordButton1Text", "discordButton2Text", "discordActivityName",
        ).map { stringPreferencesKey(it) } + listOf(
            "discordInfoDismissed", "discordUseDetails", "discordButton1Visible", "discordButton2Visible",
            "discordAdvancedMode",
        ).map { booleanPreferencesKey(it) }
    }
}
