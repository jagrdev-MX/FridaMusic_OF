// Adapted from Mochy Music's Google Drive authorization (GPL-3.0).
// https://github.com/realidkroo/Mochy-Music
package com.mochyy.mochymusic.backup

import android.accounts.Account
import android.accounts.AccountManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.mochyy.mochymusic.backup.drive.GoogleDriveBackup
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

internal object GoogleDriveSignIn {
    fun available(context: Context): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    suspend fun revoke(context: Context, email: String) {
        val request = com.google.android.gms.auth.api.identity.RevokeAccessRequest.builder()
            .setAccount(Account(email, "com.google"))
            .setScopes(listOf(Scope(GoogleDriveBackup.SCOPE)))
            .build()
        suspendCancellableCoroutine<Unit> { continuation ->
            Identity.getAuthorizationClient(context).revokeAccess(request).addOnCompleteListener { task ->
                if (task.isSuccessful) continuation.resume(Unit)
                else continuation.resumeWithException(failure(task.exception))
            }
        }
    }

    fun chooseAccount(): Intent = AccountManager.newChooseAccountIntent(
        null, null, arrayOf("com.google"), null, null, null, null,
    )

    fun selectedEmail(data: Intent?): String? =
        data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.takeIf { it.isNotBlank() }

    suspend fun requestConsent(context: Context, email: String): PendingIntent? {
        val result = authorize(context, email)
        result.pendingIntent?.let { return it }
        checkedToken(result)
        return null
    }

    fun finishConsent(context: Context, data: Intent?) {
        try {
            checkedToken(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
        } catch (e: ApiException) {
            throw failure(e)
        }
    }

    suspend fun token(context: Context, email: String): String = checkedToken(authorize(context, email))

    private suspend fun authorize(context: Context, email: String): AuthorizationResult =
        suspendCancellableCoroutine { continuation ->
            val request = AuthorizationRequest.builder()
                .setAccount(Account(email, "com.google"))
                .setRequestedScopes(listOf(Scope(GoogleDriveBackup.SCOPE)))
                .setOptOutIncludingGrantedScopes(true)
                .build()
            Identity.getAuthorizationClient(context).authorize(request).addOnCompleteListener { task ->
                if (task.isSuccessful) continuation.resume(task.result)
                else continuation.resumeWithException(failure(task.exception))
            }
        }

    private fun checkedToken(result: AuthorizationResult): String {
        if (result.hasResolution() || GoogleDriveBackup.SCOPE !in result.grantedScopes) {
            throw CloudException(CloudProblem.SignedOut)
        }
        return result.accessToken?.takeIf { it.isNotBlank() } ?: throw CloudException(CloudProblem.SignedOut)
    }

    private fun failure(cause: Exception?): CloudException = CloudException(
        when ((cause as? ApiException)?.statusCode) {
            CommonStatusCodes.NETWORK_ERROR -> CloudProblem.Offline
            CommonStatusCodes.DEVELOPER_ERROR -> CloudProblem.Denied
            else -> CloudProblem.SignedOut
        },
        cause,
    )
}
