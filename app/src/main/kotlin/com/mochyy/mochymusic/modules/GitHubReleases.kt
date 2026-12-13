// a github project's link turned into the module zip on its newest release, the one with mochyymodule in its file name

package com.mochyy.mochymusic.modules

import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal object GitHubReleases {

    /** a project, and the release [tag] when the link named one; null tag means the newest */
    data class Link(val owner: String, val repo: String, val tag: String?)

    /** a release's module zip as github lists it; [stamp] changes whenever the file is uploaded again, even under the same tag */
    data class Release(val tag: String, val asset: String, val url: String, val stamp: String)

    sealed interface Found {
        /** the zip in the cache, what the add sheet shows it came from, and the release it was */
        data class Zip(val file: File, val from: String, val release: Release) : Found
        /** the release and its zip, read without downloading anything */
        data class Newest(val release: Release) : Found
        data object NoRelease : Found
        data object NoModule : Found
        data object Unreachable : Found
    }

    /** github.com/owner/repo, with /releases, /releases/latest, /releases/tag/v1 or /tree/… after it; a file link (/blob/, /raw/) stays a plain link */
    fun parse(link: String): Link? {
        val trimmed = link.trim().removeSuffix("/")
        val rest = trimmed.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        if (!rest.startsWith("github.com/", ignoreCase = true)) return null
        val parts = rest.substringAfter('/').substringBefore('?').substringBefore('#').split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1].removeSuffix(".git")
        if (!Name.matches(owner) || !Name.matches(repo)) return null
        if (parts.getOrNull(2) in FileViews) return null
        val tag = if (parts.getOrNull(2) == "releases" && parts.getOrNull(3) == "tag") {
            parts.getOrNull(4)?.takeIf { Name.matches(it) && it != "." && it != ".." }
        } else null
        return Link(owner, repo, tag)
    }

    /** the release the link points at and its module zip, without downloading the zip; blocking, so off the main thread */
    fun release(client: OkHttpClient, link: Link, preferDebug: Boolean): Found {
        val api = "https://api.github.com/repos/${link.owner}/${link.repo}/releases/" + (link.tag?.let { "tags/$it" } ?: "latest")
        val release = try {
            client.newCall(apiRequest(api)).execute().use { response ->
                // latest skips drafts and pre-releases, so a project with only those reads as having none
                if (response.code == 404) return Found.NoRelease
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                JSONObject(response.body.string())
            }
        } catch (e: Exception) {
            return Found.Unreachable
        }
        val asset = pickAsset(release, preferDebug) ?: return Found.NoModule
        val tag = release.optString("tag_name").ifBlank { release.optString("name") }.ifBlank { asset.name }
        return Found.Newest(Release(tag, asset.name, asset.url, asset.stamp))
    }

    /** the release's module zip, downloaded into the cache; blocking, so off the main thread */
    fun download(client: OkHttpClient, cacheDir: File, link: Link, preferDebug: Boolean): Found {
        val release = when (val found = release(client, link, preferDebug)) {
            is Found.Newest -> found.release
            else -> return found
        }
        val folder = File(cacheDir, "github_modules").apply {
            deleteRecursively()
            mkdirs()
        }
        val target = File(folder, release.asset.replace(Regex("[^A-Za-z0-9._-]"), "-"))
        return try {
            client.newCall(Request.Builder().url(release.url).header("User-Agent", "Mochy").build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                copyCapped(response.body.byteStream(), target)
            }
            Found.Zip(target, "github.com/${link.owner}/${link.repo} · ${release.tag}", release)
        } catch (e: Exception) {
            target.delete()
            Found.Unreachable
        }
    }

    private class Asset(val name: String, val url: String, val stamp: String)

    // the zips with mochyymodule in their name; with a debug and a release one side by side, the one signed like this mochy
    private fun pickAsset(release: JSONObject, preferDebug: Boolean): Asset? {
        val assets = release.optJSONArray("assets") ?: return null
        val zips = (0 until assets.length()).mapNotNull { i ->
            val asset = assets.optJSONObject(i) ?: return@mapNotNull null
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            val fits = (name.endsWith(".fridapck", ignoreCase = true) || name.endsWith(".mochypck", ignoreCase = true) ||
                (name.contains(Marker, ignoreCase = true) && name.endsWith(".zip", ignoreCase = true))) &&
                url.startsWith("https://") && ModuleUrlGuard.isSafeRemoteUrl(url)
            // the id and upload time change when an author swaps the file for a fixed one without a new tag
            val stamp = "${asset.optLong("id")}:${asset.optString("updated_at")}:${asset.optLong("size")}"
            if (fits && asset.optLong("size") <= MaxZipBytes) Asset(name, url, stamp) else null
        }
        if (zips.size <= 1) return zips.firstOrNull()
        return zips.firstOrNull { it.name.contains("debug", ignoreCase = true) == preferDebug } ?: zips.first()
    }

    private fun apiRequest(url: String) = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Mochy")
        .build()

    // a release asset can be anything, so stop reading once it's past what a module zip could ever be
    private fun copyCapped(input: java.io.InputStream, file: File) {
        var written = 0L
        val buffer = ByteArray(16 * 1024)
        file.outputStream().use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                written += read
                if (written > MaxZipBytes) throw IOException("too big")
                out.write(buffer, 0, read)
            }
        }
    }

    /** what a release file's name has to have in it for mochy to take it */
    const val Marker = "mochyymodule"
    private const val MaxZipBytes = 96L * 1024 * 1024
    private val Name = Regex("[A-Za-z0-9._-]{1,100}")
    private val FileViews = setOf("blob", "raw", "issues", "pulls", "actions", "wiki")
}
