// OnboardingViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.constants.AppTermsAcceptedKey
import com.mochyy.mochymusic.constants.ProfileCardNumberKey
import com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.constants.SelectedYtmPlaylistsKey
import com.mochyy.mochymusic.constants.YtPullHistoryKey
import com.mochyy.mochymusic.constants.YtReportPlaysKey
import com.mochyy.mochymusic.constants.YtSyncLikedSongsKey
import com.mochyy.mochymusic.constants.YtSyncNewPlaylistsKey
import com.mochyy.mochymusic.constants.YtmSyncKey
import com.mochyy.mochymusic.importer.MusicImportService
import com.mochyy.mochymusic.importer.ParsedImport
import com.mochyy.mochymusic.importer.YouTubeSyncManager
import com.mochyy.mochymusic.importer.account.AccountImportSession
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.importer.parseImportCsv
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BlurCapability
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlin.random.Random

/** the profile a restored backup brought, for the card at the end of setup */
data class RestoredProfile(val username: String, val photo: String?, val cardNumber: String?, val joinedEpochDay: Long?)

/** What the "Import & sync" options page sets. */
data class YouTubeSyncChoices(
    val syncOnLaunch: Boolean = true,
    val newPlaylistsToYouTube: Boolean = true,
    val reportPlays: Boolean = true,
    val copyHistory: Boolean = true,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importService: MusicImportService,
    private val youTubeSync: YouTubeSyncManager,
) : ViewModel() {

    var session by mutableStateOf<AccountImportSession?>(null)
        private set

    /** Set on the Hello page from its frame timings. */
    var blur by mutableStateOf<BlurCapability.Result?>(null)
        private set

    val cardNumber: String = (10_000_000_000L + Random.nextLong(89_999_999_999L)).toString()
    val joinedDateText: String = LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

    /** Onboarding can be run again from Settings; start each run clean. */
    fun reset() {
        session?.cancel()
        session = null
        blur = null
    }

    // ---- providers ----

    fun startProvider(service: AccountService) {
        session?.cancel()
        session = AccountImportSession(service, context, viewModelScope).also { it.start() }
    }

    fun closeProvider() {
        session?.cancel()
        session = null
    }

    /** Whatever was read from the account goes to the background importer; onboarding moves on. */
    fun startImport(parsed: ParsedImport) {
        importService.startImport(parsed)
    }

    /** "Import & sync": remember what to sync and how, then run the first sync in the background. */
    fun startYouTubeSync(selectedIds: Set<String>, likedId: String, choices: YouTubeSyncChoices) {
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.edit { prefs ->
                // nothing picked means everything, which is also what sync did before picking existed
                prefs[SelectedYtmPlaylistsKey] = selectedIds.filterNot { it == likedId }.joinToString(",")
                prefs[YtSyncLikedSongsKey] = selectedIds.isEmpty() || likedId in selectedIds
                prefs[YtmSyncKey] = choices.syncOnLaunch
                prefs[YtSyncNewPlaylistsKey] = choices.newPlaylistsToYouTube
                prefs[YtReportPlaysKey] = choices.reportPlays
                prefs[YtPullHistoryKey] = choices.copyHistory
            }
            // its own scope: keeps going after onboarding closes
            youTubeSync.syncNow()
        }
    }

    /** A Mochy (or any playlist) CSV; null on success, otherwise what went wrong. */
    suspend fun importBackup(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: return@withContext "Couldn't open that file."
            val parsed = parseImportCsv(text, fallbackPlaylistName = "Imported playlist")
            if (parsed.totalSongs == 0 && parsed.totalPlaylists == 0) return@withContext "No songs in that file."
            if (!importService.startImport(parsed)) return@withContext "Another import is still running."
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Backup import failed")
            "Couldn't read that file. Make sure it's a .csv backup."
        }
    }

    // ---- profile ----

    /** The signed-in account's name, to start the profile from. */
    fun accountName(): String? = session?.library?.accountName?.takeIf { it.isNotBlank() }

    /** Downloads the account's picture to a local file the profile can keep. */
    suspend fun accountPhoto(): Uri? = withContext(Dispatchers.IO) {
        val url = session?.library?.accountPhotoUrl ?: return@withContext null
        // YouTube serves tiny avatars unless asked for a size
        val sized = url.replace(Regex("=s\\d+(-[^&]*)?$"), "=s512")
        try {
            val connection = (URL(sized).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            connection.inputStream.use { input ->
                val file = File(context.cacheDir, "onboarding_account_photo.jpg")
                file.outputStream().use { input.copyTo(it) }
                Uri.fromFile(file)
            }
        } catch (e: Exception) {
            Timber.w(e, "Account photo download failed")
            null
        }
    }

    fun saveCard() {
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.edit { prefs ->
                prefs[ProfileCardNumberKey] = cardNumber
                prefs[ProfileJoinedEpochDayKey] = LocalDate.now().toEpochDay()
            }
        }
    }

    // ---- terms ----

    fun acceptTerms(version: Int) {
        viewModelScope.launch(Dispatchers.IO) { context.dataStore.edit { it[AppTermsAcceptedKey] = version } }
    }

    // ---- carrying on after a restore ----

    // a restore restarts mochy, and this file says setup should carry on where it left off instead of starting over; it lives where backups never reach
    private val resumeMarker get() = File(context.noBackupFilesDir, ResumeMarkerName)

    /** true when the last run restored a backup and restarted */
    suspend fun resumingAfterRestore(): Boolean = withContext(Dispatchers.IO) { resumeMarker.exists() }

    /** called once a restore is unpacked, just before the restart */
    fun markResumeAfterRestore() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { resumeMarker.createNewFile() } }
    }

    fun finishResume() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { resumeMarker.delete() } }
    }

    suspend fun restoredProfile(): RestoredProfile = withContext(Dispatchers.IO) {
        val prefs = context.dataStore.data.first()
        RestoredProfile(
            username = prefs[UsernameKey].orEmpty(),
            photo = prefs[ProfilePicUriKey]?.takeIf { it.isNotBlank() },
            cardNumber = prefs[ProfileCardNumberKey]?.takeIf { it.isNotBlank() },
            joinedEpochDay = prefs[ProfileJoinedEpochDayKey],
        )
    }

    fun joinedText(epochDay: Long?): String =
        epochDay?.let { LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) } ?: joinedDateText

    /** true for a picked playlist .csv, so "import from local" knows it isn't a backup zip */
    suspend fun isCsv(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if ("csv" in type || "comma-separated" in type) return@withContext true
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty()
        name.endsWith(".csv", ignoreCase = true)
    }

    // ---- blur ----

    fun onBlurProbe(probe: BlurCapability.Probe) {
        blur = BlurCapability.decide(context, probe)
    }

    override fun onCleared() {
        session?.cancel()
    }

    companion object {
        private const val ResumeMarkerName = "onboarding_after_restore"

        /** true when a restore from setup just restarted mochy, so the app opens setup again to finish it */
        fun isResumingAfterRestore(context: Context): Boolean = File(context.noBackupFilesDir, ResumeMarkerName).exists()
    }
}
