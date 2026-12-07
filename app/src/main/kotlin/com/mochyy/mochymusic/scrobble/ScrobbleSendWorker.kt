// ScrobbleSendWorker.kt

package com.mochyy.mochymusic.scrobble

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mochyy.mochymusic.di.ScrobblerEntryPoint
import dagger.hilt.android.EntryPointAccessors

// sends the scrobbles that couldn't go out at the time, work manager runs it once there's a network even with the app closed and tries again later waiting longer each time while a service is down
class ScrobbleSendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val scrobbler = EntryPointAccessors.fromApplication(applicationContext, ScrobblerEntryPoint::class.java).scrobbler()
        return if (scrobbler.send()) Result.success() else Result.retry()
    }
}
