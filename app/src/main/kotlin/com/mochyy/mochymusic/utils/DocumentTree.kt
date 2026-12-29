// DocumentTree.kt

package com.mochyy.mochymusic.utils

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

// characters most file systems refuse in a name, plus anything invisible
private val BadNameChars = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

// a folder the user picked in the system picker, filled with plain documentscontract calls; each folder is listed once and remembered
class DocumentTree(private val resolver: ContentResolver, private val tree: Uri) {
    val rootId: String = DocumentsContract.getTreeDocumentId(tree)
    // keyed case-insensitively so FAT32/exFAT SD cards replace existing files instead of creating "name (1)" copies
    private val listed = HashMap<String, MutableMap<String, String>>()

    // the folder called [name] inside [parentId], made if it isn't there yet
    fun folder(parentId: String, name: String): String {
        val children = childrenOf(parentId)
        val key = name.lowercase()
        children[key]?.let { return it }
        val uri = DocumentsContract.createDocument(resolver, documentUri(parentId), DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: throw IOException("couldn't make the folder $name")
        val id = DocumentsContract.getDocumentId(uri)
        children[key] = id
        return id
    }

    // Keep an earlier export when its contents changed; discard a newly written identical copy.
    fun write(parentId: String, name: String, block: (OutputStream) -> Unit) {
        val children = childrenOf(parentId)
        val earlier = children.filterKeys { isVersionOf(it, name) }.values.toList()
        val candidate = if (earlier.isEmpty()) name else availableName(children, name)
        // a generic type, so the provider never tacks a second extension onto the name
        val uri = DocumentsContract.createDocument(resolver, documentUri(parentId), "application/octet-stream", candidate)
            ?: throw IOException("couldn't make the file $candidate")
        try {
            val raw = resolver.openOutputStream(uri, "w") ?: throw IOException("couldn't open $candidate")
            val buffered = BufferedOutputStream(raw, 256 * 1024)
            buffered.use { out ->
                block(out)
                out.flush()
                if (raw is FileOutputStream) runCatching { raw.fd.sync() }
            }
        } catch (error: Throwable) {
            // a half-written song is worse than none
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw error
        }
        if (earlier.any { sameContent(uri, documentUri(it)) }) {
            if (!DocumentsContract.deleteDocument(resolver, uri)) throw IOException("couldn't remove an identical export")
            return
        }
        children[candidate.lowercase()] = DocumentsContract.getDocumentId(uri)
    }

    private fun isVersionOf(candidate: String, original: String): Boolean {
        val key = original.lowercase()
        if (candidate == key) return true
        val dot = key.lastIndexOf('.')
        val stem = if (dot > 0) key.substring(0, dot) else key
        val extension = if (dot > 0) key.substring(dot) else ""
        return candidate.startsWith("$stem (") && candidate.endsWith(")$extension") &&
            candidate.removePrefix("$stem (").removeSuffix(")$extension").toIntOrNull() != null
    }

    private fun availableName(children: Map<String, String>, original: String): String {
        val dot = original.lastIndexOf('.')
        val stem = if (dot > 0) original.substring(0, dot) else original
        val extension = if (dot > 0) original.substring(dot) else ""
        for (number in 2..9999) {
            val candidate = "$stem ($number)$extension"
            if (candidate.lowercase() !in children) return candidate
        }
        throw IOException("too many exported copies of $original")
    }

    private fun sameContent(first: Uri, second: Uri): Boolean = runCatching {
        fun digest(uri: Uri): ByteArray {
            val input = resolver.openInputStream(uri) ?: throw IOException("couldn't compare export")
            val hash = java.security.MessageDigest.getInstance("SHA-256")
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    hash.update(buffer, 0, count)
                }
            }
            return hash.digest()
        }
        digest(first).contentEquals(digest(second))
    }.getOrDefault(false)

    private fun documentUri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun childrenOf(parentId: String): MutableMap<String, String> = listed.getOrPut(parentId) {
        val out = HashMap<String, String>()
        val query = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val cursor = resolver.query(query, columns, null, null, null)
            ?: throw IOException("couldn't list the selected folder")
        cursor.use {
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                out[name.lowercase()] = id
            }
        }
        out
    }

    companion object {
        // a name any drive takes: no slashes or colons, no trailing dots, not too long
        fun safeName(raw: String, fallback: String): String {
            val cleaned = raw.replace(BadNameChars, " ").replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ')
            return cleaned.take(120).trim().ifEmpty { fallback }
        }
    }
}
