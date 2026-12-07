// the rules a module zip inside a pack has to pass, shared by the compiler and mochy so both turn away the same things

package com.mochyy.mochymusic.pack

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** what a bundled zip turned out to be */
sealed interface BundledZipCheck {
    data class Ok(val moduleId: String?, val name: String?) : BundledZipCheck
    data class Refused(val reason: String) : BundledZipCheck
}

object BundledModuleRules {

    private const val MaxManifestBytes = 256 * 1024
    // a zip bomb inflates to far more than it weighs, so the unpacked total gets its own cap
    private const val MaxUnpackedBytes = 4L * MochyPackConstants.MAX_BUNDLED_ZIP_BYTES

    // anything that could become running code, or hide another archive we'd never look inside
    private val BlockedExtensions = setOf("apk", "aab", "aar", "dex", "jar", "so", "odex", "vdex", "oat", "art", "class", "zip", "mochypck")
    private val BlockedMagic = listOf(
        byteArrayOf('d'.code.toByte(), 'e'.code.toByte(), 'x'.code.toByte(), '\n'.code.toByte()),
        byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()),
        byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4),
        MochyPackConstants.MAGIC,
    )

    // manifest keys that turn a look into code or into something that talks to a server of the pack's choosing
    private val BlockedManifestKeys = setOf("code", "url")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun check(file: File): BundledZipCheck {
        if (!file.isFile) return BundledZipCheck.Refused("File not found")
        if (file.length() > MochyPackConstants.MAX_BUNDLED_ZIP_BYTES) return BundledZipCheck.Refused("It's bigger than 40 MB")
        return file.inputStream().buffered().use(::check)
    }

    fun check(input: InputStream): BundledZipCheck = runCatching { checkZip(input) }
        .getOrElse { BundledZipCheck.Refused("It isn't a readable zip") }

    private fun checkZip(input: InputStream): BundledZipCheck {
        var manifest: JsonObject? = null
        var entries = 0
        var unpacked = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                if (entries > MochyPackConstants.MAX_ENTRIES) return BundledZipCheck.Refused("It has too many files")
                val path = MochyPackReader.sanitizeRelativePath(entry.name.trimEnd('/'))
                    ?: return BundledZipCheck.Refused("It has an unsafe file path: ${entry.name}")
                if (entry.isDirectory) continue
                val extension = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
                if (extension in BlockedExtensions) return BundledZipCheck.Refused("It has code or another archive inside: $path")

                val isManifest = path.substringAfterLast('/') == "manifest.json" && path.count { it == '/' } <= 1 && !path.startsWith("__MACOSX/")
                val keep = if (isManifest && manifest == null) ByteArrayOutputStream() else null
                val head = ByteArray(4)
                var headLen = 0
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = zip.read(buf)
                    if (read < 0) break
                    var i = 0
                    while (headLen < 4 && i < read) head[headLen++] = buf[i++]
                    unpacked += read
                    if (unpacked > MaxUnpackedBytes) return BundledZipCheck.Refused("It unpacks to more than 160 MB")
                    if (keep != null) {
                        if (keep.size() + read > MaxManifestBytes) return BundledZipCheck.Refused("Its manifest.json is too big")
                        keep.write(buf, 0, read)
                    }
                }
                if (headLen == 4 && BlockedMagic.any { it.contentEquals(head) }) {
                    return BundledZipCheck.Refused("It has code or another archive inside: $path")
                }
                if (keep != null) {
                    manifest = runCatching { json.parseToJsonElement(keep.toString(Charsets.UTF_8.name())).jsonObject }.getOrNull()
                        ?: return BundledZipCheck.Refused("Its manifest.json isn't valid json")
                }
            }
        }
        val found = manifest ?: return BundledZipCheck.Refused("It has no manifest.json")
        BlockedManifestKeys.firstOrNull { key -> isSet(found[key]) }?.let { key ->
            val what = if (key == "code") "code of its own" else "a server link"
            return BundledZipCheck.Refused("It brings $what, and a pack can only bring modules that live on the phone")
        }
        return BundledZipCheck.Ok(moduleId = found["id"]?.textOrNull(), name = found["name"]?.textOrNull())
    }

    // an empty string or null counts as not there, anything else (even a number) counts as set
    private fun isSet(value: JsonElement?): Boolean = when (value) {
        null, is JsonNull -> false
        is JsonPrimitive -> !value.isString || value.content.isNotBlank()
        else -> true
    }

    private fun JsonElement.textOrNull(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
}
