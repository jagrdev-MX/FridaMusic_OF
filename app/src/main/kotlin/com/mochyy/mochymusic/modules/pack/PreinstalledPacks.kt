// the packs that come inside mochy's own apk: they go in on the first start and again when an update brings a newer copy

package com.mochyy.mochymusic.modules.pack

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import timber.log.Timber

internal object PreinstalledPacks {

    // only mochy essentials for now
    private const val AssetPath = "packs/mochy-essentials.mochypck"

    // the apk install this was last looked at for, so a normal start doesn't copy and hash 6 mb again
    private const val CheckedKey = "preinstalled_checked_for"

    /** the bundled pack when it should go in now: missing, or an older preinstalled copy; never over a copy someone added themselves */
    fun due(context: Context, prefs: SharedPreferences): PreparedPack? {
        val stamp = installStamp(context)
        if (stamp == 0L || prefs.getLong(CheckedKey, 0L) == stamp) return null
        val saved = MochyPackManager.savedPacks(prefs)
        val prepared = when (val outcome = MochyPackManager.checkPreinstalled(context, AssetPath, saved.map { it.packId }.toSet())) {
            is PackCheckOutcome.Ready -> outcome.prepared
            is PackCheckOutcome.Invalid -> {
                // the file in the apk won't change until the next update, so there's no point trying again on every start
                Timber.w("The preinstalled pack didn't pass its checks: %s", outcome.reason)
                markChecked(context, prefs)
                return null
            }
        }
        val current = saved.firstOrNull { it.packId == prepared.index.packId }
        val wanted = when {
            current == null -> true
            !current.preinstalled || !current.official -> false
            else -> {
                val order = compareVersions(prepared.index.version, current.version)
                order != null && (order > 0 ||
                    (order == 0 && !current.packSha256.equals(prepared.packSha256, ignoreCase = true)))
            }
        }
        if (!wanted) {
            prepared.stagedFile.delete()
            markChecked(context, prefs)
            return null
        }
        return prepared
    }

    private fun compareVersions(bundled: String, installed: String): Int? {
        fun parts(version: String): List<Int>? {
            val result = version.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() }
            return if (result.any { it == null }) null else result.filterNotNull()
        }
        val left = parts(bundled) ?: return null
        val right = parts(installed) ?: return null
        for (i in 0 until maxOf(left.size, right.size)) {
            val order = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
            if (order != 0) return order
        }
        return 0
    }

    /** called once the pack is in, so the next start skips the check */
    fun markChecked(context: Context, prefs: SharedPreferences) {
        prefs.edit { putLong(CheckedKey, installStamp(context)) }
    }

    // changes on every install and update of the apk, debug builds included, unlike the version code
    private fun installStamp(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    }.getOrDefault(0L)
}

/** Only the bundled, verified APK asset gets the commercial display name. */
internal val InstalledPackInfo.isBundledEssentialPack: Boolean
    get() = preinstalled && fileName == "mochy-essentials.mochypck"
