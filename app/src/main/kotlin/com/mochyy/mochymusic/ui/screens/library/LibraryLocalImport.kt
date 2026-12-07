// bringing music in from the phone from the library's local tab, with storage access mochy lists every sogn on the phone in the add music sheet and without it the system file picker lets the user choose files by hand, either way the import runs in the local import service and its progress sheet opens straight away

package com.mochyy.mochymusic.ui.screens.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.DeviceMusicScanner
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.viewmodels.LibraryImportViewModel
import kotlinx.coroutines.launch

// every audio type plus lyrics files and pictures, which go to the song with the same name; .lrc and .krc often come without a proper type, so plain binary files show too
private val LocalAudioMimeTypes = arrayOf(
    "audio/*",
    "audio/mpeg",
    "audio/mp4",
    "audio/flac",
    "audio/ogg",
    "audio/wav",
    "audio/x-wav",
    "audio/aac",
    "text/*",
    "application/octet-stream",
    "application/xml",
    "application/ttml+xml",
    "application/x-subrip",
    "image/*",
)

/** The Local tab's ways in, as one handle. */
@Stable
class LocalImportActions internal constructor(hasStorageAccess: Boolean) {
    /** Mochy may read the phone's music; until then the tab offers to ask. */
    var hasStorageAccess by mutableStateOf(hasStorageAccess)
        internal set

    internal var pickFiles: () -> Unit = {}
    internal var askForStorage: () -> Unit = {}
    internal var openAddMusic: () -> Unit = {}
    internal var pickFolderLauncher: () -> Unit = {}
    internal var refreshThenScan: () -> Unit = {}

    /** The import card: the songs found on the phone when Mochy may look, the file picker otherwise. */
    fun importFromPhone() = if (hasStorageAccess) openAddMusic() else pickFiles()

    /** The storage card: asks for access first if needed, then lists what's on the phone. */
    fun scanPhone() = if (hasStorageAccess) openAddMusic() else askForStorage()

    /** A music folder of the user's own: everything in it comes in, and Re-scan reads it again later. */
    fun pickFolder() = pickFolderLauncher()

    // re-scan brings back missing covers and reads the picked folders again then lists what's new on the phone, and someone who only uses folders isn't asked for storage access
    fun rescan() = refreshThenScan()
}

@Composable
fun rememberLocalImportActions(viewModel: LibraryImportViewModel): LocalImportActions {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val actions = remember { LocalImportActions(DeviceMusicScanner.hasAccess(context)) }

    // access can be given or taken away in Settings while the app is in the background
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        actions.hasStorageAccess = DeviceMusicScanner.hasAccess(context)
    }

    val showProgress = { menuState.showTransferSheet(TransferKind.LocalImport, viewModel) }
    val openAddMusic = {
        viewModel.scanDevice()
        menuState.showAddLocalMusicSheet(viewModel, onStarted = showProgress)
    }

    val stillRunning = stringResource(R.string.lib_import_still_running)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (!viewModel.importPicked(uris)) {
            TopToaster.show(stillRunning, iconRes = R.drawable.library_music)
        }
        showProgress()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        actions.hasStorageAccess = granted
        if (granted) {
            openAddMusic()
        } else {
            // a second "no" stops Android asking at all, so point to where it can still be turned on
            TopToaster.show(
                text = context.getString(R.string.lib_local_no_access),
                iconRes = R.drawable.storage,
                actionLabel = context.getString(R.string.settings),
                onAction = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
            )
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (viewModel.addFolder(tree)) showProgress()
        }
    }

    val refreshThenScan = {
        scope.launch {
            val rescan = viewModel.refreshLocal()
            when {
                rescan.started -> showProgress()
                actions.hasStorageAccess -> openAddMusic()
                !viewModel.hasFolders() -> permission.launch(DeviceMusicScanner.permission)
                // songs whose file is gone, or files skipped, matter more than there being nothing new
                !rescan.alreadyTold -> TopToaster.show(context.getString(R.string.lib_local_no_new_songs), iconRes = R.drawable.library_music)
            }
        }
        Unit
    }

    SideEffect {
        actions.pickFiles = { picker.launch(LocalAudioMimeTypes) }
        actions.askForStorage = { permission.launch(DeviceMusicScanner.permission) }
        actions.openAddMusic = openAddMusic
        actions.pickFolderLauncher = { folderPicker.launch(null) }
        actions.refreshThenScan = refreshThenScan
    }
    return actions
}
