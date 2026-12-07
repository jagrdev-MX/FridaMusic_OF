// LiveUpdate.kt

package com.mochyy.mochymusic.utils

import android.app.Notification
import android.os.Bundle
import androidx.annotation.RequiresApi

// asks android to lift the notification into a live update; the builder's own setter only came with 16 qpr2, and the first 16 builds crash on it
@RequiresApi(36)
fun Notification.Builder.requestPromotedOngoing(promoted: Boolean): Notification.Builder =
    addExtras(Bundle().apply { putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, promoted) })
