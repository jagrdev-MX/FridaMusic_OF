@file:Suppress("UNUSED_PARAMETER")

package com.mochyy.mochymusic.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

internal object GoogleDriveSignIn {
    fun available(context: Context): Boolean = false
    suspend fun revoke(context: Context, email: String): Unit = unavailable()
    fun chooseAccount(): Intent = unavailable()
    fun selectedEmail(data: Intent?): String? = null
    suspend fun requestConsent(context: Context, email: String): PendingIntent? = unavailable()
    fun finishConsent(context: Context, data: Intent?): Unit = unavailable()
    suspend fun token(context: Context, email: String): String = unavailable()

    private fun unavailable(): Nothing = throw CloudException(CloudProblem.SignedOut)
}
