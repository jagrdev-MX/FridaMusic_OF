// ImportSyncViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.App
import com.jagr.fridamusic.storage.PublicDownloads
import com.mochyy.mochymusic.constants.SelectedYtmPlaylistsKey
import com.mochyy.mochymusic.constants.YtSyncHoldKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.ImportOptions
import com.mochyy.mochymusic.importer.ImportProgress
import com.mochyy.mochymusic.importer.LinkImportException
import com.mochyy.mochymusic.importer.LinkImporter
import com.mochyy.mochymusic.importer.MusicImportService
import com.mochyy.mochymusic.importer.MochyCsvExporter
import com.mochyy.mochymusic.importer.ParsedImport
import com.mochyy.mochymusic.importer.YouTubeSyncManager
import com.mochyy.mochymusic.importer.YtSyncState
import com.mochyy.mochymusic.importer.parseImportCsv
import com.mochyy.mochymusic.utils.SyncState
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.LocalDate
import javax.inject.Inject

sealed interface PendingImport {
    data object Idle : PendingImport
    data class Loading(val label: String) : PendingImport
    data class Ready(val parsed: ParsedImport, val sourceLabel: String) : PendingImport
    data class Failed(val message: String) : PendingImport
}

@HiltViewModel
class ImportSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val importService: MusicImportService,
    private val youTubeSync: YouTubeSyncManager,
) : ViewModel() {

    val importProgress: StateFlow<ImportProgress> = importService.progress
    val youTubeState: StateFlow<YtSyncState> = youTubeSync.state
    val liveSyncState: StateFlow<SyncState> = youTubeSync.liveSyncState

    private val _pending = MutableStateFlow<PendingImport>(PendingImport.Idle)
    val pending: StateFlow<PendingImport> = _pending.asStateFlow()

    private val _exportMessage = MutableStateFlow<String?>(null)
    val exportMessage: StateFlow<String?> = _exportMessage.asStateFlow()

    private var loadJob: Job? = null

    fun loadLink(link: String) {
        val source = LinkImporter.detect(link)?.label ?: "link"
        loadJob?.cancel()
        _pending.value = PendingImport.Loading("Reading the $source playlist…")
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            _pending.value = try {
                PendingImport.Ready(LinkImporter.fetch(link), source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LinkImportException) {
                PendingImport.Failed(e.message ?: "Couldn't read that link.")
            } catch (e: Exception) {
                Timber.e(e, "Link import failed")
                PendingImport.Failed("Couldn't read that link.")
            }
        }
    }

    /** [sourceLabel] is only for the review dialog ("Mochy backup", "TuneMyMusic"). */
    fun loadFile(uri: Uri, sourceLabel: String) {
        loadJob?.cancel()
        _pending.value = PendingImport.Loading("Reading the file…")
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            _pending.value = try {
                val size = queryColumn(uri, OpenableColumns.SIZE)?.toLongOrNull()
                if (size != null && size > MAX_CSV_BYTES) {
                    PendingImport.Failed("That file is too big to be a playlist export.")
                } else {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Couldn't open that file")
                    val fileName = queryColumn(uri, OpenableColumns.DISPLAY_NAME)
                        ?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Imported playlist"
                    val parsed = parseImportCsv(text, fallbackPlaylistName = fileName)
                    if (parsed.totalSongs == 0 && parsed.totalPlaylists == 0) {
                        PendingImport.Failed("No songs in that file. It needs a header row with at least a \"Track name\" column.")
                    } else {
                        PendingImport.Ready(parsed, sourceLabel)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "File import failed")
                PendingImport.Failed("Couldn't read that file. Make sure it's a .csv export.")
            }
        }
    }

    /** Something already read elsewhere (an account import) goes straight to the review dialog. */
    fun offer(parsed: ParsedImport, sourceLabel: String) {
        loadJob?.cancel()
        _pending.value = PendingImport.Ready(parsed, sourceLabel)
    }

    fun dismissPending() {
        loadJob?.cancel()
        _pending.value = PendingImport.Idle
    }

    /** False when another import is still running. */
    fun startImport(parsed: ParsedImport, mirrorToYouTube: Boolean): Boolean {
        val started = importService.startImport(parsed, ImportOptions(mirrorToYouTube = mirrorToYouTube))
        if (started) _pending.value = PendingImport.Idle
        return started
    }

    fun cancelImport() = importService.cancel()

    fun clearFinishedImport() = importService.clearFinished()

    fun csvFileName(): String = "fridamusic-library-${LocalDate.now()}.csv"

    fun export(uri: Uri) = launchCsvExport { writeCsv(uri) }

    fun exportToDownloads() = launchCsvExport {
        PublicDownloads.save(context, csvFileName(), "text/csv") { writeCsv(it) }
    }

    private fun launchCsvExport(write: suspend () -> Result<MochyCsvExporter.Summary>) {
        if (_exportMessage.value == "Exporting…") return
        _exportMessage.value = "Exporting…"
        viewModelScope.launch(Dispatchers.IO) {
            val result = try { write() } catch (error: CancellationException) { throw error } catch (error: Exception) { Result.failure(error) }
            _exportMessage.value = result
                .fold(
                    onSuccess = { "Exported ${it.likedSongs} liked songs and ${it.playlists} playlists (${it.playlistSongs} songs)." },
                    onFailure = { error ->
                        Timber.e(error, "Export failed")
                        "Export failed: ${error.message ?: "unknown error"}"
                    },
                )
        }
    }

    private suspend fun writeCsv(uri: Uri): Result<MochyCsvExporter.Summary> = runCatching {
        val (csv, summary) = MochyCsvExporter.build(database)
        val output = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: context.contentResolver.openOutputStream(uri, "w")
        output?.use { out ->
            // The BOM makes Excel read names in any script correctly; our reader skips it.
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write(csv.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("Couldn't write the file")
        summary
    }

    fun clearExportMessage() {
        _exportMessage.value = null
    }

    fun syncNow() = youTubeSync.syncNow()
    fun pullHistoryNow() = youTubeSync.pullHistoryNow()
    fun uploadLocalPlaylists() = youTubeSync.uploadLocalPlaylists()
    fun undoLastSync(withYouTube: Boolean) = youTubeSync.undoLastSync(withYouTube)
    suspend fun lostLikesCount() = youTubeSync.lostLikesCount()
    fun bringBackLikes() = youTubeSync.bringBackLikes()
    fun clearYouTubeMessage() = youTubeSync.clearMessage()
    fun refreshYouTubeMeta() = youTubeSync.refreshMeta()
    fun cleanupDuplicatePlaylists() = youTubeSync.cleanupDuplicates()
    fun clearSyncedContent() = youTubeSync.clearSyncedContent()

    fun resetSelectedPlaylists() {
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.edit {
                it.remove(SelectedYtmPlaylistsKey)
                it[YtSyncHoldKey] = false
            }
            youTubeSync.refreshMeta()
            youTubeSync.syncNow()
        }
    }

    fun resumePausedSync() {
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.edit { it[YtSyncHoldKey] = false }
            youTubeSync.syncNow()
        }
    }

    /** Signs out but keeps everything already synced in the library. */
    fun signOut() {
        viewModelScope.launch(Dispatchers.IO) {
            App.forgetAccount(context)
            youTubeSync.refreshMeta()
        }
    }

    private fun queryColumn(uri: Uri, column: String): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull()

    private companion object {
        const val MAX_CSV_BYTES = 40L * 1024 * 1024
    }
}
