// XiaomiSystem.kt

package com.mochyy.mochymusic.utils

private fun systemProperty(key: String): String? = try {
    Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as? String
} catch (e: Exception) {
    null
}

// miui, or hyperos after it; both bend a few android basics (lock screen access, how live updates are drawn) their own way
internal val isMiui: Boolean by lazy {
    !systemProperty("ro.miui.ui.version.name").isNullOrEmpty() || !systemProperty("ro.mi.os.version.name").isNullOrEmpty()
}
