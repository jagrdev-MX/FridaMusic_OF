// the essential packs setup offers, read from a list in mochy's repo that only counts when it carries the maintainer's signature

package com.mochyy.mochymusic.modules

import android.content.Context
import android.util.Base64
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.EssentialPackKey
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** one pack people can pick while setting up, always from a github release */
data class EssentialPack(
    val id: String,
    val name: String,
    val author: String,
    val description: String,
    val version: String?,
    val icon: String?,
    val link: String,
    /** the release file's sha-256 when the list pins one, so a file swapped on the release is refused */
    val sha256: String?,
)

sealed interface EssentialList {
    data class Found(val packs: List<EssentialPack>) : EssentialList
    /** offline with nothing saved, or the list on github wasn't signed */
    data object Unavailable : EssentialList
}

sealed interface EssentialInstall {
    data object Done : EssentialInstall
    data class Failed(@StringRes val message: Int) : EssentialInstall
}

@Singleton
class EssentialPacks @Inject constructor(
    @ApplicationContext private val context: Context,
    private val registry: ModuleRegistry,
) {
    private val client by lazy {
        OkHttpClient.Builder()
            .dispatcher(com.mochyy.mochymusic.utils.AppProxy.dispatcher)
            .connectionPool(com.mochyy.mochymusic.utils.AppProxy.connectionPool)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    // the last list that passed, kept out of backups so a restore can't bring an old one back
    private val savedList get() = File(context.noBackupFilesDir, "essentials/list.json")
    private val savedSignature get() = File(context.noBackupFilesDir, "essentials/list.json.sig")

    /** the signed list from github, or the last one that passed when github is out of reach or hands over something unsigned */
    suspend fun load(): EssentialList = withContext(Dispatchers.IO) {
        val saved = readSaved()
        val fresh = runCatching { download() }
            .onFailure { if (it is CancellationException) throw it else Timber.w(it, "Couldn't fetch the essentials list") }
            .getOrNull()
        val trusted = fresh?.takeIf { (bytes, signature) ->
            val signed = verify(bytes, signature)
            if (!signed) Timber.w("The essentials list on github isn't signed with mochy's key, ignoring it")
            // an older signed list could be replayed to bring back a pack that was taken off, so the number only goes up
            signed && sequenceOf(bytes) >= (saved?.let { sequenceOf(it.first) } ?: 0)
        }
        if (trusted != null) save(trusted)
        val list = trusted ?: saved ?: return@withContext EssentialList.Unavailable
        EssentialList.Found(parse(list.first))
    }

    /** downloads the pack's release, checks it against the list's pin, installs it and switches it on */
    suspend fun install(pack: EssentialPack): EssentialInstall = withContext(Dispatchers.IO) {
        try {
            when (val found = registry.check(pack.link)) {
                is ModuleRegistry.LinkCheck.ReadyPack -> {
                    if (!pinned(pack, found.prepared.packSha256)) return@withContext EssentialInstall.Failed(R.string.essentials_install_changed)
                    registry.installPack(found.prepared) ?: return@withContext EssentialInstall.Failed(R.string.essentials_install_broken)
                    remember(found.prepared.index.packId)
                }
                is ModuleRegistry.LinkCheck.Ready -> {
                    val zipHash = found.zip?.path?.let { sha256(File(it)) }
                    if (!pinned(pack, zipHash)) return@withContext EssentialInstall.Failed(R.string.essentials_install_changed)
                    val id = registry.install(found) ?: return@withContext EssentialInstall.Failed(R.string.essentials_install_broken)
                    // a module added by hand starts off, but this one was picked to make mochy work
                    registry.setEnabled(id, true)
                    remember(id)
                }
                ModuleRegistry.LinkCheck.Unreachable -> return@withContext EssentialInstall.Failed(R.string.essentials_install_offline)
                ModuleRegistry.LinkCheck.NotSigned -> return@withContext EssentialInstall.Failed(R.string.essentials_install_not_signed)
                ModuleRegistry.LinkCheck.NoRelease, ModuleRegistry.LinkCheck.NoModuleInRelease ->
                    return@withContext EssentialInstall.Failed(R.string.essentials_install_no_release)
                // a pack that fails its own checks, or a release file that isn't a module at all
                else -> return@withContext EssentialInstall.Failed(R.string.essentials_install_broken)
            }
            EssentialInstall.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Installing essential pack %s failed", pack.id)
            EssentialInstall.Failed(R.string.essentials_install_broken)
        }
    }

    /** true when the essential pack picked before (here or in a restored backup) is installed on this phone */
    suspend fun hasOne(): Boolean = withContext(Dispatchers.IO) {
        val picked = context.dataStore.data.first()[EssentialPackKey].orEmpty()
        if (picked.isBlank()) return@withContext false
        // reading the modules loads them, which also fills in the installed packs
        registry.all().any { it.info.id == picked } || registry.installedPacks.value.any { it.packId == picked }
    }

    /** true when any essential pack, .mochypck pack, or active catalog source is installed on this phone */
    suspend fun hasAnyPack(): Boolean = withContext(Dispatchers.IO) {
        registry.awaitStartup()
        if (hasOne()) return@withContext true
        registry.all()
        registry.installedPacks.value.isNotEmpty() || com.mochyy.mochymusic.backend.CatalogBackend.isAvailable.value
    }

    private suspend fun remember(id: String) {
        context.dataStore.edit { it[EssentialPackKey] = id }
    }

    private fun pinned(pack: EssentialPack, actual: String?): Boolean =
        pack.sha256 == null || (actual != null && pack.sha256.equals(actual, ignoreCase = true))

    private fun download(): Pair<ByteArray, String> {
        val bytes = fetch(ListUrl)
        val signature = fetch(SignatureUrl).toString(Charsets.UTF_8)
        return bytes to signature
    }

    private fun fetch(url: String): ByteArray = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val bytes = response.body.byteStream().use { it.readNBytesCapped(MaxListBytes) }
        bytes ?: throw IOException("too big")
    }

    private fun readSaved(): Pair<ByteArray, String>? = runCatching {
        if (!savedList.isFile || !savedSignature.isFile) return null
        val bytes = savedList.readBytes()
        val signature = savedSignature.readText()
        // checked again on the way out, a file on the phone can be changed too
        (bytes to signature).takeIf { verify(bytes, signature) }
    }.getOrNull()

    private fun save(list: Pair<ByteArray, String>) {
        runCatching {
            savedList.parentFile?.mkdirs()
            savedList.writeBytes(list.first)
            savedSignature.writeText(list.second)
        }.onFailure { Timber.w(it, "Couldn't keep the essentials list") }
    }

    companion object {
        const val ListUrl = "https://raw.githubusercontent.com/realidkroo/Mochy-Music/main/modules/essentials.json"
        const val SignatureUrl = "$ListUrl.sig"

        // the public half of the key tools/essentials/sign.sh signs with; the private half never goes in the repo
        private const val PublicKey =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEkp5JCrk5Y7NyMHJ0/0monvPD77Q31XSKZJ4qmKew+ucLFLGY6BzKmM6kPZDy89GnZosb0LL35F3zCdWu9vz1lA=="

        private const val Format = "mochy-essentials"
        private const val MaxListBytes = 64 * 1024
        private const val MaxPacks = 20

        /** true when [signature] (base64, der) is the maintainer's ecdsa p-256 signature over exactly these bytes */
        fun verify(bytes: ByteArray, signature: String): Boolean = runCatching {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(PublicKey, Base64.DEFAULT)))
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(bytes)
                verify(Base64.decode(signature.trim(), Base64.DEFAULT))
            }
        }.getOrDefault(false)

        /** the packs in a list that already passed [verify]; anything that isn't a github release is dropped */
        fun parse(bytes: ByteArray): List<EssentialPack> = runCatching {
            val root = JSONObject(bytes.toString(Charsets.UTF_8))
            if (root.optString("format") != Format) return emptyList()
            val packs = root.optJSONArray("packs") ?: return emptyList()
            (0 until packs.length()).mapNotNull { index ->
                val item = packs.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val link = item.optString("link")
                // only github releases: the one place a pack's file can be fetched from, pinned and checked for updates
                if (GitHubReleases.parse(link) == null) return@mapNotNull null
                EssentialPack(
                    id = id,
                    name = item.optString("name").ifBlank { id },
                    author = item.optString("author"),
                    description = item.optString("description"),
                    version = item.optString("version").takeIf { it.isNotBlank() },
                    icon = item.optString("icon").takeIf { it.startsWith("https://") },
                    link = link,
                    sha256 = item.optString("sha256").takeIf { it.length == 64 },
                )
            }.distinctBy { it.id }.take(MaxPacks)
        }.getOrDefault(emptyList())

        private fun sequenceOf(bytes: ByteArray): Int = runCatching {
            JSONObject(bytes.toString(Charsets.UTF_8)).optInt("sequence")
        }.getOrDefault(0)

        private fun sha256(file: File): String? = runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()

        // reads up to [limit] bytes, null when there's more than that
        private fun java.io.InputStream.readNBytesCapped(limit: Int): ByteArray? {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val read = read(buffer)
                if (read < 0) return out.toByteArray()
                out.write(buffer, 0, read)
                if (out.size() > limit) return null
            }
        }
    }
}
