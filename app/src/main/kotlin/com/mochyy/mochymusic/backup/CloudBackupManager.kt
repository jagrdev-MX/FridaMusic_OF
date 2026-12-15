// CloudBackupManager.kt

package com.mochyy.mochymusic.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CloudBackupKeepKey
import com.mochyy.mochymusic.db.InternalDatabase
import com.mochyy.mochymusic.importer.transfer.TransferArchive
import com.mochyy.mochymusic.importer.transfer.TransferException
import com.mochyy.mochymusic.importer.transfer.TransferExporter
import com.mochyy.mochymusic.importer.transfer.TransferImporter
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** where a backup or a restore stands, for the backup page; progress runs from 0 to 1 */
sealed interface CloudBackupStep {
    data object Idle : CloudBackupStep
    data class Packing(val progress: Float) : CloudBackupStep
    data class Uploading(val progress: Float) : CloudBackupStep
    data class Downloading(val progress: Float) : CloudBackupStep
    data class Unpacking(val progress: Float) : CloudBackupStep
    data object BackedUp : CloudBackupStep
    data object Restored : CloudBackupStep
    data class Failed(val message: String) : CloudBackupStep
}

/** how a scheduled run went, so the worker knows whether to try again soon */
enum class BackupOutcome { Done, Skipped, Retry, Stopped }

/** packs the library without songs, sends it to the connected cloud, trims old backups and brings one back */
@Singleton
class CloudBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: CloudAccountStore,
    private val exporter: TransferExporter,
    private val importer: TransferImporter,
) {
    private val busy = Mutex()
    private val device = BackupNames.thisDevice(Build.MODEL)

    private val _step = MutableStateFlow<CloudBackupStep>(CloudBackupStep.Idle)
    val step: StateFlow<CloudBackupStep> = _step.asStateFlow()
    private val _diagnostic = MutableStateFlow<String?>(null)
    val diagnostic: StateFlow<String?> = _diagnostic.asStateFlow()

    val account: StateFlow<CloudAccount?> get() = accounts.account

    /** the page's button: always backs up, and says how it went */
    suspend fun backUpNow(): BackupOutcome = backUp(automatic = false)

    /** the scheduled run: quiet, and skipped when nothing a backup holds has changed since the last one */
    suspend fun backUpOnSchedule(): BackupOutcome = backUp(automatic = true)

    /** every backup in the cloud, from any phone, newest first */
    suspend fun backups(): Result<List<CloudBackupFile>> = runCatching {
        val account = accounts.current() ?: throw CloudException(CloudProblem.SignedOut)
        cloudFor(account).list().filter { BackupNames.isBackup(it.name) }.sortedByDescending { it.modifiedAt }
    }.onSuccess { _diagnostic.value = null }
        .onFailure { _diagnostic.value = diagnosticOf(it, context.getString(R.string.backup_phase_listing)) }

    suspend fun deleteBackup(backup: CloudBackupFile): Result<Unit> = runCatching {
        if (!busy.tryLock()) throw CloudException(CloudProblem.Busy)
        try {
            val account = accounts.current() ?: throw CloudException(CloudProblem.SignedOut)
            require(BackupNames.isBackup(backup.name))
            cloudFor(account).delete(backup)
        } finally {
            busy.unlock()
        }
    }

    /** each away computer's uploads this phone hasn't taken yet, oldest first, since each one only holds what changed after the one before */
    suspend fun takeComputerDrops(away: List<String>, apply: (computerId: String, changes: JSONObject) -> Unit) {
        if (away.isEmpty()) return
        val account = accounts.current() ?: return
        val cloud = cloudFor(account)
        val files = runCatching { cloud.list() }.onFailure { Timber.tag(Tag).w(it, "Couldn't list the cloud for computers") }.getOrNull() ?: return
        val taken = context.getSharedPreferences(DropsPrefs, Context.MODE_PRIVATE)
        for (id in away) {
            val last = taken.getString(id, "").orEmpty()
            val waiting = files.filter {
                ComputerDropNames.isFrom(it.name, id) &&
                    ComputerDropNames.orderKey(it.name) > ComputerDropNames.orderKey(last)
            }.sortedBy { ComputerDropNames.orderKey(it.name) }
            for (drop in waiting) {
                if (!takeDrop(cloud, drop) { apply(id, it) }) break
                taken.edit().putString(id, drop.name).apply()
            }
        }
    }

    // false when it couldn't be fetched or read, so the ones after it wait for the next try instead of landing out of order
    private suspend fun takeDrop(cloud: BackupCloud, drop: CloudBackupFile, apply: (JSONObject) -> Unit): Boolean {
        val file = File(workDir(), "computer-${System.nanoTime()}.json")
        return try {
            cloud.download(drop, file) {}
            apply(JSONObject(file.readText()))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(Tag).w(e, "Couldn't take in a computer's upload")
            false
        } finally {
            file.delete()
        }
    }

    /** downloads and unpacks backup; once it's true the app has to restart to swap it in */
    suspend fun restore(backup: CloudBackupFile): Boolean {
        if (!busy.tryLock()) return false
        val zip = File(workDir(), "restore.zip")
        try {
            _diagnostic.value = null
            val account = accounts.current() ?: throw CloudException(CloudProblem.SignedOut)
            _step.value = CloudBackupStep.Downloading(0f)
            cloudFor(account).download(backup, zip) { _step.value = CloudBackupStep.Downloading(whole(it)) }
            _step.value = CloudBackupStep.Unpacking(0f)
            importer.stage(Uri.fromFile(zip)) { _step.value = CloudBackupStep.Unpacking(whole(it)) }.getOrThrow()
            _step.value = CloudBackupStep.Restored
            return true
        } catch (e: CancellationException) {
            _step.value = CloudBackupStep.Idle
            throw e
        } catch (e: Exception) {
            Timber.tag(Tag).w(e, "Restore from the cloud failed")
            val phase = if (_step.value is CloudBackupStep.Downloading) R.string.backup_phase_download else R.string.backup_phase_restore
            val detail = diagnosticOf(e, context.getString(phase))
            _diagnostic.value = detail
            _step.value = CloudBackupStep.Failed(messageOf(e).let { if (e is DropboxFailure) it else "$it\n$detail" })
            return false
        } finally {
            zip.delete()
            busy.unlock()
        }
    }

    /** checks a webdav server and saves it as the backup cloud; null when it worked, otherwise what went wrong */
    suspend fun connectWebDav(address: String, username: String, password: String): CloudProblem? {
        val url = WebDavCloud.addressOf(address) ?: return CloudProblem.BadAddress
        try {
            WebDavCloud.connect(url, username, password)
        } catch (e: CloudException) {
            return e.problem
        } catch (e: IOException) {
            Timber.tag(Tag).w(e, "Couldn't reach the webdav server")
            return CloudProblem.Offline
        }
        forgetOldLogin()
        accounts.save(CloudAccount(kind = CloudKind.WebDav, name = url.host, serverUrl = url.toString(), username = username, password = password))
        return null
    }

    suspend fun connectGoogleDrive(email: String) {
        if (accounts.current()?.let { it.kind == CloudKind.GoogleDrive && it.name == email } == true) return
        forgetOldLogin()
        accounts.save(CloudAccount(kind = CloudKind.GoogleDrive, name = email))
    }

    /** signs out of the backup cloud here; the backups already up there stay */
    suspend fun disconnect() {
        forgetOldLogin()
        accounts.save(null)
    }

    /** the page showed a finished backup or a problem, so it goes back to rest */
    fun acknowledge() {
        val now = _step.value
        if (now is CloudBackupStep.BackedUp || now is CloudBackupStep.Failed) _step.value = CloudBackupStep.Idle
    }

    fun messageOf(error: Throwable): String = when (error) {
        is DropboxFailure -> buildString {
            append(messageOf(error.problem))
            error.retryAfterSeconds?.let { append(" ").append(context.getString(R.string.backup_retry_after, it)) }
            append("\n").append(error.diagnostic)
        }
        is CloudException -> messageOf(error.problem)
        // the importer's own messages already say what to do, like updating mochy first
        is TransferException -> error.message ?: messageOf(CloudProblem.NoRoom)
        is IOException -> messageOf(CloudProblem.Offline)
        else -> context.getString(R.string.backup_unexpected_failure)
    }

    fun diagnosticOf(error: Throwable, phase: String): String =
        (error as? DropboxFailure)?.diagnostic ?: (error as? GoogleDriveFailure)?.diagnostic ?: "$phase · ${context.getString(R.string.backup_no_http_response)} · ${error.javaClass.simpleName}"

    fun messageOf(problem: CloudProblem): String = context.getString(
        when (problem) {
            CloudProblem.Offline -> R.string.cloud_problem_offline
            CloudProblem.SignedOut -> R.string.cloud_problem_signed_out
            CloudProblem.WrongLogin -> R.string.cloud_problem_wrong_login
            CloudProblem.BadAddress -> R.string.cloud_problem_bad_address
            CloudProblem.NotFound -> R.string.cloud_problem_not_found
            CloudProblem.NotWebDav -> R.string.cloud_problem_not_webdav
            CloudProblem.Full -> R.string.cloud_problem_full
            CloudProblem.NoRoom -> R.string.cloud_problem_no_room
            CloudProblem.Busy -> R.string.cloud_problem_busy
            CloudProblem.Denied -> R.string.cloud_problem_denied
            CloudProblem.Expired -> R.string.cloud_problem_expired
            CloudProblem.BadRequest -> R.string.cloud_problem_bad_request
            CloudProblem.Forbidden -> R.string.cloud_problem_forbidden
            CloudProblem.Conflict -> R.string.cloud_problem_conflict
            CloudProblem.RateLimited -> R.string.cloud_problem_rate_limited
            CloudProblem.ServerError -> R.string.cloud_problem_server_error
            CloudProblem.Unexpected -> R.string.backup_unexpected_failure
        },
    )

    private suspend fun backUp(automatic: Boolean): BackupOutcome {
        if (!busy.tryLock()) return BackupOutcome.Skipped
        val zip = File(workDir(), BackupNames.newName(device, LocalDateTime.now().format(StampFormat)))
        try {
            val account = accounts.current() ?: return BackupOutcome.Stopped
            if (account.kind == CloudKind.Dropbox && System.currentTimeMillis() < account.retryAfterAt) {
                if (!automatic) _step.value = CloudBackupStep.Failed(
                    context.getString(R.string.backup_retry_after, (account.retryAfterAt - System.currentTimeMillis() + 999) / 1000),
                )
                return BackupOutcome.Stopped
            }
            _diagnostic.value = null
            if (automatic && withContext(Dispatchers.IO) { lastChangeAt() } < account.lastBackupAt) return BackupOutcome.Skipped
            // stamped with when packing began, so a song played during a long upload still counts as new next time
            val packedAt = System.currentTimeMillis()
            _step.value = CloudBackupStep.Packing(0f)
            exporter.exportBackup(zip) { _step.value = CloudBackupStep.Packing(whole(it)) }.getOrThrow()
            val cloud = cloudFor(account)
            _step.value = CloudBackupStep.Uploading(0f)
            cloud.upload(zip, zip.name) { _step.value = CloudBackupStep.Uploading(whole(it)) }
            accounts.update { it.copy(lastBackupAt = packedAt, lastBackupBytes = zip.length(), lastProblem = null, retryAfterAt = 0L) }
            trimOld(cloud, keep = context.dataStore.data.first()[CloudBackupKeepKey] ?: CloudBackupSchedule.DefaultKeep)
            _step.value = if (automatic) CloudBackupStep.Idle else CloudBackupStep.BackedUp
            return BackupOutcome.Done
        } catch (e: CancellationException) {
            _step.value = CloudBackupStep.Idle
            throw e
        } catch (e: Exception) {
            Timber.tag(Tag).w(e, "Backup to the cloud failed")
            val phase = when {
                e is OAuthTransportFailure || e is CloudException && (e.problem == CloudProblem.SignedOut || e.problem == CloudProblem.Expired) -> R.string.backup_phase_auth
                _step.value is CloudBackupStep.Packing -> R.string.backup_phase_zip
                else -> R.string.backup_phase_upload
            }
            val detail = diagnosticOf(e, context.getString(phase))
            _diagnostic.value = detail
            (e as? DropboxFailure)?.takeIf { it.problem == CloudProblem.RateLimited }?.let { failure ->
                val now = System.currentTimeMillis()
                val waitSeconds = (failure.retryAfterSeconds ?: 30L).coerceIn(1L, (Long.MAX_VALUE - now) / 1000)
                accounts.update { it.copy(retryAfterAt = now + waitSeconds * 1000) }
            }
            val problem = when (e) {
                is CloudException -> e.problem
                is TransferException -> CloudProblem.NoRoom
                is IOException -> CloudProblem.Offline
                else -> CloudProblem.Unexpected
            }
            // a scheduled run fails quietly, so the page tells about it the next time it opens instead
            if (automatic) accounts.update { it.copy(lastProblem = problem) }
            _step.value = if (automatic) CloudBackupStep.Idle else CloudBackupStep.Failed(
                messageOf(e).let { if (e is DropboxFailure) it else "$it\n$detail" },
            )
            return if (accounts.current()?.kind == CloudKind.Dropbox || problem == CloudProblem.SignedOut || problem == CloudProblem.WrongLogin)
                BackupOutcome.Stopped else BackupOutcome.Retry
        } finally {
            zip.delete()
            busy.unlock()
        }
    }

    // only this phone's own backups, oldest past keep go; a hiccup here never fails the backup that just worked
    private suspend fun trimOld(cloud: BackupCloud, keep: Int) {
        runCatching {
            cloud.list()
                .filter { BackupNames.isFrom(it.name, device) }
                .sortedByDescending { it.name }
                .drop(keep.coerceAtLeast(1))
                .forEach { runCatching { cloud.delete(it) } }
        }.onFailure { Timber.tag(Tag).w(it, "Couldn't trim old backups") }
    }

    // the newest change to anything a backup holds, cheap enough to check before every scheduled run
    private fun lastChangeAt(): Long {
        val database = context.getDatabasePath(InternalDatabase.DB_NAME)
        val watched = listOf(database, File(database.path + "-wal")) +
            File(context.filesDir, "datastore").listFiles().orEmpty() +
            TransferArchive.PrefsToCarry.values.map { File(context.dataDir, "shared_prefs/$it.xml") } +
            context.filesDir.listFiles().orEmpty().filter { TransferArchive.carriesFile(it.name) && it.name !in TransferArchive.SongFolders }
        return watched.maxOfOrNull { it.lastModified() } ?: 0L
    }

    private fun cloudFor(account: CloudAccount): BackupCloud = when (account.kind) {
        CloudKind.Dropbox -> DropboxCloud(OAuthSession(OAuthApp.Dropbox, accounts))
        CloudKind.GoogleDrive -> GoogleDriveCloud(context, account.name)
        CloudKind.OneDrive -> OneDriveCloud(OAuthSession(OAuthApp.OneDrive, accounts))
        CloudKind.WebDav -> WebDavCloud(account)
    }

    // a browser login being replaced is told to forget its token, so it doesn't linger on dropbox's side
    private suspend fun forgetOldLogin() {
        val old = accounts.current() ?: return
        if (old.kind == CloudKind.GoogleDrive && GoogleDriveSignIn.available(context)) {
            GoogleDriveSignIn.revoke(context, old.name)
        }
        OAuthApp.of(old.kind)?.revoke(old.accessToken)
    }

    private fun workDir(): File = File(context.cacheDir, "cloud_backup").apply { mkdirs() }

    // whole percents only, so the page redraws a hundred times a backup instead of once per buffer
    private fun whole(progress: Float): Float = (progress * 100).toInt() / 100f

    private companion object {
        const val Tag = "CloudBackup"
        const val DropsPrefs = "cloud_computer_drops"
        val StampFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}
