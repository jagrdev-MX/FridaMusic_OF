// DropboxCloud.kt

package com.mochyy.mochymusic.backup

import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException

/** Only fixed operation names, HTTP status and Dropbox's request ID leave the network layer. */
class DropboxFailure(
    problem: CloudProblem,
    val operation: String,
    val status: Int,
    val requestId: String?,
    val retryAfterSeconds: Long?,
    cause: Throwable? = null,
) : CloudException(problem, cause) {
    val diagnostic: String get() = buildString {
        append("Dropbox: ").append(operation)
        if (status > 0) append(" · HTTP ").append(status) else append(" · sin respuesta HTTP")
        requestId?.let { append(" · Request ID ").append(it) }
    }
}

/** backups in mochy's app folder on dropbox (apps/<app name>), the only folder the app can see */
internal class DropboxCloud(private val session: OAuthSession) : BackupCloud {
    // dropbox takes at most 150 mb in one request, so every backup goes up in pieces through an upload session
    override suspend fun upload(file: File, name: String, onProgress: (Float) -> Unit) {
        val size = file.length()
        if (size <= 0L) throw CloudException(CloudProblem.NoRoom)
        val report = { sent: Long -> onProgress((sent.toDouble() / size).toFloat().coerceIn(0f, 1f)) }
        var sessionId = ""
        var offset = 0L
        while (offset < size) {
            val length = minOf(Chunk, size - offset)
            val body = FileSliceBody(file, offset, length, report)
            if (sessionId.isEmpty()) {
                val reply = content("files/upload_session/start", JSONObject().put("close", false), body)
                sessionId = runCatching { JSONObject(reply).getString("session_id") }.getOrElse {
                    throw DropboxFailure(CloudProblem.BadRequest, "files/upload_session/start", 200, null, null, it)
                }
            } else {
                content("files/upload_session/append_v2", JSONObject().put("cursor", cursor(sessionId, offset)).put("close", false), body)
            }
            offset += length
        }
        // A repeated finish must not silently create a second copy with a renamed path.
        val commit = JSONObject().put("path", "/$name").put("mode", "add").put("autorename", false).put("mute", true)
        try {
            content("files/upload_session/finish", JSONObject().put("cursor", cursor(sessionId, size)).put("commit", commit), ByteArray(0).toRequestBody(CloudHttp.Binary))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A lost finish response can mean the file was committed. Verify before reporting failure.
            if (e !is IOException && (e !is DropboxFailure || (e.status != 0 && e.status != 409 && e.status < 500))) throw e
            val committed = try {
                list().any { it.name == name && it.bytes == size }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                false
            }
            if (!committed) throw e
        }
    }

    override suspend fun list(): List<CloudBackupFile> {
        val found = mutableListOf<CloudBackupFile>()
        var page = JSONObject(rpc("files/list_folder", JSONObject().put("path", "")))
        while (true) {
            val entries = page.optJSONArray("entries")
            for (i in 0 until (entries?.length() ?: 0)) {
                val entry = entries!!.getJSONObject(i)
                if (entry.optString(".tag") != "file") continue
                found += CloudBackupFile(
                    id = entry.getString("id"),
                    name = entry.getString("name"),
                    bytes = entry.optLong("size"),
                    modifiedAt = runCatching { Instant.parse(entry.optString("server_modified")).toEpochMilli() }.getOrDefault(0L),
                )
            }
            if (!page.optBoolean("has_more")) break
            page = JSONObject(rpc("files/list_folder/continue", JSONObject().put("cursor", page.getString("cursor"))))
        }
        return found
    }

    override suspend fun download(backup: CloudBackupFile, into: File, onProgress: (Float) -> Unit) {
        try {
            session.send { token ->
                Request.Builder()
                    .url("$ContentApi/files/download")
                    .header("Authorization", "Bearer $token")
                    .header("Dropbox-API-Arg", headerJson(JSONObject().put("path", backup.id)))
                    .post(ByteArray(0).toRequestBody(null))
                    .build()
            }.use { response ->
                if (!response.isSuccessful) throw failure("files/download", CloudHttp.replyOf(response))
                response.saveTo(into, backup.bytes, onProgress)
            }
        } catch (e: IOException) {
            throw DropboxFailure(CloudProblem.Offline, "files/download", 0, null, null, e)
        }
    }

    override suspend fun delete(backup: CloudBackupFile) {
        rpc("files/delete_v2", JSONObject().put("path", backup.id))
    }

    // the calls that take json and answer json
    private suspend fun rpc(path: String, args: JSONObject): String {
        val reply = try {
            session.text { token ->
                Request.Builder()
                    .url("$Api/$path")
                    .header("Authorization", "Bearer $token")
                    .post(args.toString().toRequestBody(CloudHttp.Json))
                    .build()
            }
        } catch (e: IOException) {
            throw DropboxFailure(CloudProblem.Offline, path, 0, null, null, e)
        }
        if (!reply.ok) throw failure(path, reply)
        return reply.body
    }

    // the calls that carry file bytes, with their arguments in a header instead
    private suspend fun content(path: String, args: JSONObject, body: RequestBody): String {
        val reply = try {
            session.text { token ->
                Request.Builder()
                    .url("$ContentApi/$path")
                    .header("Authorization", "Bearer $token")
                    .header("Dropbox-API-Arg", headerJson(args))
                    .post(body)
                    .build()
            }
        } catch (e: IOException) {
            throw DropboxFailure(CloudProblem.Offline, path, 0, null, null, e)
        }
        if (!reply.ok) throw failure(path, reply)
        return reply.body
    }

    private fun cursor(sessionId: String, offset: Long) = JSONObject().put("session_id", sessionId).put("offset", offset)

    // Dropbox-API-Arg is an HTTP header; JSON's non-ASCII characters need ASCII escapes.
    private fun headerJson(args: JSONObject): String = buildString {
        args.toString().forEach { char ->
            if (char.code >= 0x7f) append("\\u%04x".format(char.code)) else append(char)
        }
    }

    private fun failure(operation: String, reply: CloudHttp.Reply): DropboxFailure {
        val summary = runCatching { JSONObject(reply.body).optString("error_summary") }.getOrDefault("")
        val problem = when (reply.code) {
            400 -> CloudProblem.BadRequest
            401 -> CloudProblem.SignedOut
            403 -> CloudProblem.Forbidden
            404 -> CloudProblem.BadRequest
            409 -> when {
                summary.startsWith("insufficient_space") || summary.contains("/insufficient_space") -> CloudProblem.Full
                summary.startsWith("path/not_found") || summary.startsWith("path_lookup/not_found") -> CloudProblem.NotFound
                else -> CloudProblem.Conflict
            }
            429 -> CloudProblem.RateLimited
            in 500..599 -> CloudProblem.ServerError
            else -> CloudProblem.Unexpected
        }
        val id = reply.requestId?.takeIf { it.length in 1..128 && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }
        return DropboxFailure(problem, operation, reply.code, id, reply.retryAfterSeconds)
    }

    private companion object {
        const val Api = "https://api.dropboxapi.com/2"
        const val ContentApi = "https://content.dropboxapi.com/2"
        const val Chunk = 32L * 1024 * 1024
    }
}
