// signing in to a backup cloud from setup and picking a backup to restore, with the backup page's own sheets

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backup.CloudBackupStep
import com.mochyy.mochymusic.backup.CloudKind
import com.mochyy.mochymusic.backup.CloudLogin
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.screens.settings.integrations.backup.RestoreBackupContent
import com.mochyy.mochymusic.ui.screens.settings.integrations.backup.rememberGoogleDriveLogin
import com.mochyy.mochymusic.ui.screens.settings.integrations.backup.WebDavSignInContent
import com.mochyy.mochymusic.viewmodels.CloudBackupViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** what the welcome back page shows about the clouds: the one being signed in to, and a line under the choices */
internal class OnboardingCloud(
    val waiting: CloudKind?,
    val message: String?,
    val isProblem: Boolean,
    val pick: (CloudKind) -> Unit,
)

/** [onRestored] runs once a backup is unpacked, a moment before mochy restarts to swap it in */
@Composable
internal fun rememberOnboardingCloud(onRestored: () -> Unit): OnboardingCloud {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overlay = LocalZoomOutOverlayState.current
    val cloud: CloudBackupViewModel = hiltViewModel()
    val account by cloud.account.collectAsState()
    val login by cloud.login.collectAsState()
    val step by cloud.step.collectAsState()
    val restored by rememberUpdatedState(onRestored)
    // the cloud picked here and sent to the browser, so its account showing up opens its backups
    var wanted by remember { mutableStateOf<CloudKind?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val googleDriveLogin = rememberGoogleDriveLogin(
        onAuthorized = cloud::connectGoogleDrive,
        onProblem = { problem = cloud.messageOf(it); wanted = null },
    )

    fun openRestore() {
        cloud.loadBackups()
        overlay.show { RestoreBackupContent(cloud) }
    }

    LaunchedEffect(account, wanted) {
        val kind = wanted ?: return@LaunchedEffect
        if (account?.kind != kind) return@LaunchedEffect
        wanted = null
        openRestore()
    }
    LaunchedEffect(login) {
        val failed = login as? CloudLogin.Failed ?: return@LaunchedEffect
        problem = cloud.messageOf(failed.problem)
        wanted = null
        cloud.dismissLoginProblem()
    }
    LaunchedEffect(step) {
        when (val now = step) {
            CloudBackupStep.Restored -> restored()
            is CloudBackupStep.Failed -> {
                problem = now.message
                cloud.acknowledge()
            }
            else -> Unit
        }
    }
    // back from the browser without an answer, give the redirect a moment to land before the row stops waiting
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            delay(1_500)
            cloud.cancelWaiting()
        }
    }

    fun pick(kind: CloudKind) {
        problem = null
        if (!cloud.isConfigured(kind)) {
            problem = context.getString(R.string.onb_cloud_unavailable, kind.label)
            return
        }
        if (account?.kind == kind) {
            openRestore()
            return
        }
        if (kind == CloudKind.GoogleDrive) {
            wanted = kind
            googleDriveLogin()
            return
        }
        if (kind == CloudKind.WebDav) {
            var sheet: PopupSheetHandle? = null
            sheet = overlay.showWithHandle {
                WebDavSignInContent(
                    viewModel = cloud,
                    current = null,
                    onConnected = {
                        sheet?.dismiss()
                        openRestore()
                    },
                )
            }
            return
        }
        wanted = kind
        scope.launch {
            val uri = cloud.loginUri(kind)
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                cloud.cancelWaiting()
                wanted = null
                problem = context.getString(R.string.backup_no_browser)
            }
        }
    }

    val signingIn = (login as? CloudLogin.InBrowser)?.kind ?: (login as? CloudLogin.Finishing)?.kind
    val inBrowser = (login as? CloudLogin.InBrowser)?.kind
    return OnboardingCloud(
        waiting = signingIn,
        message = inBrowser?.let { context.getString(R.string.onb_cloud_in_browser, it.label) } ?: problem,
        isProblem = inBrowser == null && problem != null,
        pick = ::pick,
    )
}
