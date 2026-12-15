// Adapted from Mochy Music's Google Drive cloud integration (GPL-3.0).
// https://github.com/realidkroo/Mochy-Music
package com.mochyy.mochymusic.backup

import android.content.Context
import com.mochyy.mochymusic.backup.drive.GoogleDriveBackup
import com.mochyy.mochymusic.backup.drive.GoogleDriveBackupException
import com.mochyy.mochymusic.backup.drive.GoogleDriveBackupFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal class GoogleDriveFailure(problem: CloudProblem, val diagnostic: String, cause: Throwable) :
    CloudException(problem, cause)

internal class GoogleDriveCloud(private val context: Context, private val email: String) : BackupCloud {
    override suspend fun upload(file: File, name: String, onProgress: (Float) -> Unit) {
        withDrive { upload(file, name, onProgress) }
    }

    override suspend fun list(): List<CloudBackupFile> = withDrive {
        list().map { CloudBackupFile(it.id, it.name, it.bytes, it.modifiedAt) }
    }

    override suspend fun download(backup: CloudBackupFile, into: File, onProgress: (Float) -> Unit) {
        withDrive { download(backup.driveFile(), into, onProgress) }
    }

    override suspend fun delete(backup: CloudBackupFile) {
        withDrive { delete(backup.driveFile()) }
    }

    private fun CloudBackupFile.driveFile() = GoogleDriveBackupFile(id, name, bytes, modifiedAt)

    private suspend fun <T> withDrive(action: GoogleDriveBackup.() -> T): T {
        val token = GoogleDriveSignIn.token(context, email)
        try {
            return runInterruptible(Dispatchers.IO) { GoogleDriveBackup { token }.action() }
        } catch (e: GoogleDriveBackupException) {
            val problem = when (e.statusCode) {
                401 -> CloudProblem.SignedOut
                403 -> when (e.reason) {
                    "storageQuotaExceeded" -> CloudProblem.Full
                    "rateLimitExceeded", "userRateLimitExceeded" -> CloudProblem.Busy
                    else -> CloudProblem.Denied
                }
                404 -> CloudProblem.NotFound
                408, 429, in 500..599 -> CloudProblem.Busy
                else -> CloudProblem.Denied
            }
            throw GoogleDriveFailure(problem, "Google Drive · HTTP ${e.statusCode} · ${e.reason ?: "unknown"}", e)
        }
    }
}
