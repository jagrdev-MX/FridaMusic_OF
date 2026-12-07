// the modules a pack brings along: checked again on the phone, added one at a time like any other zip, and remembered so removing the pack can take them too

package com.mochyy.mochymusic.modules.pack

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.browser.ModuleFeed
import com.mochyy.mochymusic.pack.BundledModuleRules
import com.mochyy.mochymusic.pack.BundledZipCheck
import com.mochyy.mochymusic.pack.PackModuleEntry
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PackModules @Inject constructor(
    @ApplicationContext private val context: Context,
    private val registry: ModuleRegistry,
    private val feed: ModuleFeed,
) {
    private val prefs = context.getSharedPreferences("pack_modules", Context.MODE_PRIVATE)

    /** a module the pack wanted that didn't go in, and why */
    data class Skipped(val name: String, val reason: String)

    /** store modules can only be fetched by an official build that's signed in to the store */
    val storeReady: Boolean get() = feed.session.value != null

    /** whether a module with this id is already here and didn't come from this pack, so adding it would replace someone's own */
    fun isTaken(packId: String, moduleId: String?): Boolean = moduleId != null && registry.module(moduleId) != null && owner(moduleId) != packId

    /** adds the modules picked on the add sheet and gives back the ones that didn't go in */
    suspend fun add(packId: String, chosen: List<PackModuleEntry>): List<Skipped> = withContext(Dispatchers.IO) {
        chosen.mapNotNull { entry ->
            val reason = runCatching { addOne(packId, entry) }.getOrElse { text(R.string.pack_module_broken) }
            reason?.let { Skipped(entry.name, it) }
        }
    }

    /** the modules this pack added that are still here and still its own */
    fun addedBy(packId: String): List<String> = idsOf(packId).filter { registry.module(it) != null && owner(it) == packId }

    /** takes out what a pack added, when the person said so while removing the pack */
    fun removeAdded(packId: String) {
        addedBy(packId).forEach(registry::remove)
        forget(packId)
    }

    /** the pack is gone but its modules stay, and from now on they're just modules */
    fun forget(packId: String) {
        val ids = idsOf(packId)
        prefs.edit {
            ids.filter { owner(it) == packId }.forEach { remove("owner_$it") }
            remove("pack_$packId")
        }
    }

    // null when it went in, otherwise the reason it didn't
    private suspend fun addOne(packId: String, entry: PackModuleEntry): String? {
        val zipPath = entry.zipPath
        val file = if (zipPath != null) {
            val zip = registry.bundledZip(packId, zipPath) ?: return text(R.string.pack_module_broken)
            (BundledModuleRules.check(zip) as? BundledZipCheck.Refused)?.let { return it.reason }
            zip
        } else {
            val post = entry.storePost ?: return text(R.string.pack_module_broken)
            // only mochy's own store client fetches it, by number, so a pack can't point at a download of its choosing
            feed.download(post, entry.storeItem)
                ?: return text(if (storeReady) R.string.pack_module_store_failed else R.string.pack_module_store_signed_out)
        }
        val ready = when (val checked = registry.checkZip(Uri.fromFile(file))) {
            is ModuleRegistry.LinkCheck.Ready -> checked
            is ModuleRegistry.LinkCheck.ReadyPack -> {
                checked.prepared.stagedFile.delete()
                return text(R.string.pack_module_not_a_module)
            }
            else -> return text(R.string.pack_module_not_a_module)
        }
        // a zip inside a pack only ever adds something that lives on the phone; store modules follow the store's own rules
        if (zipPath != null && (ready.code != null || ready.base != null)) return text(R.string.pack_module_not_a_module)
        val id = registry.idOf(ready) ?: return text(R.string.pack_module_not_a_module)
        if ((ready.alreadyAdded || registry.module(id) != null) && owner(id) != packId) return text(R.string.pack_module_have_it)
        val added = registry.install(ready) ?: return text(R.string.pack_module_broken)
        remember(packId, added)
        return null
    }

    private fun remember(packId: String, moduleId: String) {
        val ids = (idsOf(packId) + moduleId).distinct()
        prefs.edit {
            putString("pack_$packId", JSONArray(ids).toString())
            putString("owner_$moduleId", packId)
        }
    }

    private fun idsOf(packId: String): List<String> = runCatching {
        val arr = JSONArray(prefs.getString("pack_$packId", "[]"))
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())

    private fun owner(moduleId: String): String? = prefs.getString("owner_$moduleId", null)

    private fun text(@StringRes id: Int) = context.getString(id)
}
