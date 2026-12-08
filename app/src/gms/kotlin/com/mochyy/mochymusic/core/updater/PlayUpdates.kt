package com.mochyy.mochymusic.core.updater

import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** null means Google Play could not determine availability (including non-Play installs). */
suspend fun playUpdateAvailable(context: Context): Boolean? = suspendCancellableCoroutine { continuation ->
    AppUpdateManagerFactory.create(context).appUpdateInfo
        .addOnSuccessListener { info ->
            if (continuation.isActive) continuation.resume(info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE)
        }
        .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
}
