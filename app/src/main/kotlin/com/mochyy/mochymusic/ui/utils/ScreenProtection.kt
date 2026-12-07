// ScreenProtection.kt

package com.mochyy.mochymusic.ui.utils

import android.content.Context
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.mochyy.mochymusic.constants.DisableScreenshotKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// hide from screenshots in security & privacy: screenshots and screen recordings of every mochy window come out black, and recents shows no preview
object ScreenProtection {
    /** keeps this activity's window in step with the switch for as long as the activity lives */
    fun follow(activity: ComponentActivity) {
        activity.lifecycleScope.launch {
            activity.dataStore.data
                .map { it[DisableScreenshotKey] ?: false }
                .distinctUntilChanged()
                .collect { on -> apply(activity.window, on) }
        }
    }

    fun apply(window: Window, on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** the flag for a window added straight to the window manager (floating lyrics), read from the settings cache since no activity may be open */
    fun flagFor(context: Context): Int = if (context.dataStore[DisableScreenshotKey] == true) WindowManager.LayoutParams.FLAG_SECURE else 0
}
