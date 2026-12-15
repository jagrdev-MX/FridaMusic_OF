// Adapted from Mochy Music's Google Drive backup by realidkroo and contributors (GPL-3.0).
// https://github.com/realidkroo/Mochy-Music
package com.mochyy.mochymusic.backup.drive

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

data class GoogleDriveBackupFile(
    val id: String,
    val name: String,
    val bytes: Long,
    val modifiedAt: Long,
)

class GoogleDriveBackupException(val statusCode: Int, val reason: String? = null) :
    IOException("Google Drive returned HTTP $statusCode")

/** Blocking Drive API client. The caller provides authorization and runs calls off the UI thread. */
class GoogleDriveBackup internal constructor(
    private val accessToken: () -> String,
    private val calls: Call.Factory,
    private val baseUrl: HttpUrl,
) {
    constructor(accessToken: () -> String) :
        this(accessToken, client, "https://www.googleapis.com/".toHttpUrl())

    fun upload(
        archive: File,
        name: String,
        onProgress: (Float) -> Unit = {},
    ): GoogleDriveBackupFile {
        require(name.endsWith(".zip", ignoreCase = true)) { "The backup name must end in .zip" }
        val size = archive.length()
        require(archive.isFile && size > 0) { "A non-empty ZIP file is required" }
        list().firstOrNull { it.name == name && it.bytes == size }?.let {
            onProgress(1f)
            return it
        }
        val metadata = buildJsonObject {
            put("name", name)
            put("mimeType", "application/zip")
            putJsonArray("parents") { add("appDataFolder") }
            putJsonObject("appProperties") { put("fridaMusicBackup", "zip") }
        }
        val url = baseUrl.newBuilder().addPathSegments("upload/drive/v3/files")
            .addQueryParameter("uploadType", "resumable")
            .addQueryParameter("fields", fields)
            .build()

        onProgress(0f)
        val session = calls.newCall(request(url, accessToken())
            .header("X-Upload-Content-Type", "application/zip")
            .header("X-Upload-Content-Length", size.toString())
            .post(metadata.toString().toRequestBody(json)).build()).execute().use {
            if (!it.isSuccessful) throw failure(it)
            it.header("Location")?.toHttpUrl()
                ?.takeIf { target -> target.isHttps && target.host == "www.googleapis.com" }
                ?: throw IOException("Invalid Google Drive upload session")
        }
        var offset = 0L
        java.io.RandomAccessFile(archive, "r").use { source ->
            while (offset < size) {
                val count = minOf(4L * 1024 * 1024, size - offset).toInt()
                val bytes = ByteArray(count)
                source.seek(offset)
                source.readFully(bytes)
                val end = offset + count - 1
                calls.newCall(request(session, accessToken())
                    .header("Content-Range", "bytes $offset-$end/$size")
                    .put(bytes.toRequestBody(zip)).build()).execute().use { response ->
                    if (response.isSuccessful) {
                        if (end != size - 1) throw IOException("Drive completed an incomplete upload")
                        val backup = readJson(response) { value -> backupFile(value) }
                        onProgress(1f)
                        return backup
                    }
                    if (response.code != 308) throw failure(response)
                    val confirmed = response.header("Range")?.substringAfter("bytes=0-")?.toLongOrNull()
                        ?.plus(1) ?: throw IOException("Drive did not confirm the upload offset")
                    if (confirmed <= offset || confirmed > end + 1) throw IOException("Invalid Drive upload offset")
                    offset = confirmed
                    onProgress(offset.toFloat() / size)
                }
            }
        }
        throw IOException("Drive did not complete the upload")
    }

    fun list(): List<GoogleDriveBackupFile> {
        val token = accessToken()
        return buildList {
            var pageToken: String? = null
            do {
                val url = filesUrl.newBuilder()
                    .addQueryParameter("spaces", "appDataFolder")
                    .addQueryParameter("q", "appProperties has { key='fridaMusicBackup' and value='zip' }")
                    .addQueryParameter("fields", "nextPageToken,files($fields)")
                    .addQueryParameter("orderBy", "modifiedTime desc")
                    .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                    .build()
                pageToken = calls.newCall(request(url, token).build()).execute().use {
                    readJson(it) { page ->
                        page["files"]?.jsonArray?.forEach { entry -> add(backupFile(entry.jsonObject)) }
                        page["nextPageToken"]?.jsonPrimitive?.contentOrNull
                    }
                }
            } while (!pageToken.isNullOrEmpty())
        }
    }

    fun download(backup: GoogleDriveBackupFile, destination: File, onProgress: (Float) -> Unit = {}) {
        val url = fileUrl(backup).newBuilder().addQueryParameter("alt", "media").build()
        val target = destination.absoluteFile
        val temporary = File.createTempFile(".fridamusic-drive-", ".part", target.parentFile)
        try {
            onProgress(0f)
            calls.newCall(request(url, accessToken()).build()).execute().use { response ->
                if (!response.isSuccessful) throw failure(response)
                if (backup.bytes <= 0 || response.body.contentLength() > backup.bytes) {
                    throw IOException("Invalid Google Drive backup length")
                }
                response.body.byteStream().use { input ->
                    temporary.outputStream().buffered().use { output ->
                        transfer(input, backup.bytes, onProgress) { buffer, count -> output.write(buffer, 0, count) }
                    }
                }
            }
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
        onProgress(1f)
    }

    fun delete(backup: GoogleDriveBackupFile) {
        calls.newCall(request(fileUrl(backup), accessToken()).delete().build()).execute().use {
            if (!it.isSuccessful && it.code != 404) throw failure(it)
        }
    }

    private val filesUrl = baseUrl.newBuilder().addPathSegments("drive/v3/files").build()

    private fun fileUrl(backup: GoogleDriveBackupFile): HttpUrl {
        require(fileId.matches(backup.id)) { "Invalid Google Drive file ID" }
        return filesUrl.newBuilder().addPathSegment(backup.id).build()
    }

    private fun request(url: HttpUrl, token: String): Request.Builder {
        require(token.isNotBlank()) { "Google Drive authorization is required" }
        return Request.Builder().url(url).header("Authorization", "Bearer $token")
    }

    private fun <T> readJson(response: Response, parse: (JsonObject) -> T): T {
        if (!response.isSuccessful) throw failure(response)
        return try {
            parse(Json.parseToJsonElement(response.body.string()).jsonObject)
        } catch (failure: IllegalArgumentException) {
            throw IOException("Invalid Google Drive response", failure)
        } catch (failure: DateTimeParseException) {
            throw IOException("Invalid Google Drive modification time", failure)
        }
    }

    private fun failure(response: Response): GoogleDriveBackupException {
        val reason = if (response.code == 403) {
            runCatching {
                val json = Json.parseToJsonElement(response.peekBody(16_384).string()).jsonObject
                val errors = json["error"]?.jsonObject?.get("errors")?.jsonArray
                errors?.firstOrNull()?.jsonObject?.get("reason")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
        } else {
            null
        }
        return GoogleDriveBackupException(response.code, reason)
    }

    private fun backupFile(value: JsonObject): GoogleDriveBackupFile {
        fun field(name: String) = value[name]?.jsonPrimitive?.contentOrNull
            ?: throw IOException("Google Drive response is missing $name")

        val id = field("id")
        val size = field("size").toLongOrNull()?.takeIf { it >= 0 }
            ?: throw IOException("Invalid Google Drive backup size")
        if (!fileId.matches(id)) throw IOException("Invalid Google Drive file ID")
        return GoogleDriveBackupFile(id, field("name"), size, Instant.parse(field("modifiedTime")).toEpochMilli())
    }

    private fun transfer(
        input: InputStream,
        size: Long,
        onProgress: (Float) -> Unit,
        write: (ByteArray, Int) -> Unit,
    ) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > size) throw IOException("Backup contains more bytes than expected")
            write(buffer, count)
            if (total < size) onProgress(total.toFloat() / size)
        }
        if (total != size) throw IOException("Backup ended before all bytes were transferred")
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val fields = "id,name,size,modifiedTime"
        private val fileId = Regex("[A-Za-z0-9_-]+")
        private val zip = "application/zip".toMediaType()
        private val json = "application/json; charset=utf-8".toMediaType()
        private val client = OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
