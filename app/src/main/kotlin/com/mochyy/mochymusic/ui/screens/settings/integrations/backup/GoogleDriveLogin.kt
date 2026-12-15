package com.mochyy.mochymusic.ui.screens.settings.integrations.backup

import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mochyy.mochymusic.backup.CloudException
import com.mochyy.mochymusic.backup.CloudProblem
import com.mochyy.mochymusic.backup.GoogleDriveSignIn
import java.io.IOException
import kotlinx.coroutines.launch

@Composable
internal fun rememberGoogleDriveLogin(
    onAuthorized: suspend (String) -> Unit,
    onProblem: (CloudProblem) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingEmail by rememberSaveable { mutableStateOf<String?>(null) }

    fun complete(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (e: CloudException) {
                onProblem(e.problem)
            } catch (_: IOException) {
                onProblem(CloudProblem.Offline)
            }
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val email = pendingEmail
        pendingEmail = null
        if (email != null && result.resultCode == Activity.RESULT_OK) {
            complete {
                GoogleDriveSignIn.finishConsent(context, result.data)
                onAuthorized(email)
            }
        }
    }
    val accountLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            GoogleDriveSignIn.selectedEmail(result.data)?.let { email ->
                complete {
                    val consent = GoogleDriveSignIn.requestConsent(context, email)
                    if (consent == null) {
                        onAuthorized(email)
                    } else {
                        pendingEmail = email
                        consentLauncher.launch(IntentSenderRequest.Builder(consent).build())
                    }
                }
            }
        }
    }
    return {
        try {
            accountLauncher.launch(GoogleDriveSignIn.chooseAccount())
        } catch (_: ActivityNotFoundException) {
            onProblem(CloudProblem.SignedOut)
        }
    }
}
