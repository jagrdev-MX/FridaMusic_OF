// Profiles.kt

package com.mochyy.mochymusic.profiles

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

// a passcode or a backup answer as it's kept: never the thing itself, only a slow salted hash of it
@Immutable
data class SaltedHash(val salt: String, val hash: String, val rounds: Int)

// one person on this phone, everything the picker and the profile sheet show without opening their data
@Immutable
data class MochyProfile(
    val id: String,
    val name: String,
    // a copy of their picture in the shared folder, readable while their own files are put away
    val avatarPath: String?,
    // the profile's own picture file the copy was made from, so it's only copied again when that changes
    val avatarSource: String? = null,
    val cardNumber: String,
    val createdAt: Long,
    val passcode: SaltedHash? = null,
    val question: String? = null,
    val answer: SaltedHash? = null,
    // the profile from before profiles existed, its songs on a memory card stay in the plain folders
    val primary: Boolean = false,
    // name or picture changed while the profile was put away, written into its own settings when it opens
    val identityPending: Boolean = false,
    val failedTries: Int = 0,
    val lockedUntil: Long = 0L,
) {
    val hasPasscode: Boolean get() = passcode != null
    val hasBackupQuestion: Boolean get() = question != null && answer != null
}

// the list of profiles, shared by all of them; it lives next to their data so it can be read before anything opens
object Profiles {
    private const val FolderName = "profiles"
    private const val RegistryName = "registry.json"
    private const val PickedName = "picked"
    private const val MustPickName = "must_pick"

    private val _profiles = MutableStateFlow<List<MochyProfile>>(emptyList())
    val profiles: StateFlow<List<MochyProfile>> = _profiles.asStateFlow()

    private val _activeId = MutableStateFlow("")
    val activeId: StateFlow<String> = _activeId.asStateFlow()

    @Volatile private var loaded = false

    /** the shared folder (the list, the pictures, every profile that isn't open); in attachBaseContext the app's context is still null, so the one given is used */
    fun root(context: Context): File = File((context.applicationContext ?: context).dataDir, FolderName)

    /** where a closed profile's data waits */
    fun parkedDir(context: Context, id: String): File = File(root(context), id)

    // a new name for every new picture, so image caches never hand back the old one
    fun newAvatarFile(context: Context, id: String): File =
        File(root(context), "avatars/$id-${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }

    /** removes a profile's old pictures, all of them unless one is [keep] */
    fun deleteAvatars(context: Context, id: String, keep: String? = null) {
        File(root(context), "avatars").listFiles().orEmpty()
            .filter { it.name.startsWith("$id-") && it.path != keep }
            .forEach { it.delete() }
    }

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val file = File(root(context), RegistryName)
            val json = runCatching { JSONObject(file.readText()) }.getOrNull()
            if (json == null) {
                // the first start with profiles: whatever the app has now is the first one, nothing moves
                val first = newProfile(name = "", avatarPath = null, primary = true)
                write(context, listOf(first), first.id)
            } else {
                val list = parse(json.optJSONArray("profiles"))
                val active = json.optString("active").takeIf { id -> list.any { it.id == id } }
                if (list.isEmpty()) {
                    val first = newProfile(name = "", avatarPath = null, primary = true)
                    write(context, listOf(first), first.id)
                } else {
                    _profiles.value = list
                    _activeId.value = active ?: list.first().id
                }
            }
            loaded = true
        }
    }

    fun active(): MochyProfile? = _profiles.value.firstOrNull { it.id == _activeId.value }

    fun byId(id: String): MochyProfile? = _profiles.value.firstOrNull { it.id == id }

    /** a fresh entry, not saved yet */
    fun newProfile(name: String, avatarPath: String?, primary: Boolean = false): MochyProfile = MochyProfile(
        id = UUID.randomUUID().toString().replace("-", "").take(12),
        name = name.trim(),
        avatarPath = avatarPath,
        cardNumber = "",
        createdAt = System.currentTimeMillis(),
        primary = primary,
    )

    fun add(context: Context, profile: MochyProfile) = synchronized(this) {
        write(context, _profiles.value + profile, _activeId.value)
    }

    fun update(context: Context, id: String, change: (MochyProfile) -> MochyProfile) = synchronized(this) {
        write(context, _profiles.value.map { if (it.id == id) change(it) else it }, _activeId.value)
    }

    fun remove(context: Context, id: String) = synchronized(this) {
        write(context, _profiles.value.filterNot { it.id == id }, _activeId.value)
    }

    internal fun setActive(context: Context, id: String) = synchronized(this) {
        write(context, _profiles.value, id)
    }

    /** the songs on a memory card or in a picked folder go in a folder of their own for every profile but the first */
    fun externalSubfolder(): String? = active()?.takeIf { !it.primary }?.let { "profiles/${it.id}" }

    // a pick made right before a restart, so the start that follows doesn't ask who's listening again
    fun markPickedBeforeRestart(context: Context) {
        runCatching { File(root(context), PickedName).createNewFile() }
    }

    fun takePickedBeforeRestart(context: Context): Boolean {
        val file = File(root(context), PickedName)
        return file.exists() && file.delete()
    }

    // deleting your own profile can land on a locked one, which then asks for its passcode even when it's the only one left
    fun markMustPick(context: Context) {
        runCatching { File(root(context), MustPickName).createNewFile() }
    }

    fun mustPick(context: Context): Boolean = File(root(context), MustPickName).exists()

    fun clearMustPick(context: Context) {
        File(root(context), MustPickName).delete()
    }

    private fun write(context: Context, list: List<MochyProfile>, active: String) {
        val json = JSONObject()
            .put("version", 1)
            .put("active", active)
            .put("profiles", JSONArray(list.map(::toJson)))
        writeAtomically(File(root(context), RegistryName), json.toString())
        _profiles.value = list
        _activeId.value = active
    }

    private fun parse(array: JSONArray?): List<MochyProfile> {
        array ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val json = array.optJSONObject(index) ?: return@mapNotNull null
            MochyProfile(
                id = json.optString("id").ifBlank { return@mapNotNull null },
                name = json.optString("name"),
                avatarPath = json.optString("avatar").ifBlank { null },
                avatarSource = json.optString("avatarSource").ifBlank { null },
                cardNumber = json.optString("card"),
                createdAt = json.optLong("createdAt"),
                passcode = json.optJSONObject("passcode")?.let(::hashOf),
                question = json.optString("question").ifBlank { null },
                answer = json.optJSONObject("answer")?.let(::hashOf),
                primary = json.optBoolean("primary"),
                identityPending = json.optBoolean("identityPending"),
                failedTries = json.optInt("failedTries"),
                lockedUntil = json.optLong("lockedUntil"),
            )
        }
    }

    private fun toJson(profile: MochyProfile): JSONObject = JSONObject()
        .put("id", profile.id)
        .put("name", profile.name)
        .put("avatar", profile.avatarPath.orEmpty())
        .put("avatarSource", profile.avatarSource.orEmpty())
        .put("card", profile.cardNumber)
        .put("createdAt", profile.createdAt)
        .put("passcode", profile.passcode?.let(::hashJson))
        .put("question", profile.question.orEmpty())
        .put("answer", profile.answer?.let(::hashJson))
        .put("primary", profile.primary)
        .put("identityPending", profile.identityPending)
        .put("failedTries", profile.failedTries)
        .put("lockedUntil", profile.lockedUntil)

    private fun hashOf(json: JSONObject): SaltedHash? {
        val salt = json.optString("salt").ifBlank { return null }
        val hash = json.optString("hash").ifBlank { return null }
        return SaltedHash(salt, hash, json.optInt("rounds"))
    }

    private fun hashJson(hash: SaltedHash): JSONObject = JSONObject()
        .put("salt", hash.salt)
        .put("hash", hash.hash)
        .put("rounds", hash.rounds)
}

// a power cut halfway through a write leaves the old file whole, never half of the new one
internal fun writeAtomically(file: File, text: String) {
    file.parentFile?.mkdirs()
    val temp = File(file.parentFile, "${file.name}.tmp")
    FileOutputStream(temp).use { out ->
        out.write(text.toByteArray())
        out.fd.sync()
    }
    if (!temp.renameTo(file)) {
        file.delete()
        temp.renameTo(file)
    }
}
