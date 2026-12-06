// SettingsFollow.kt

package com.mochyy.mochymusic.link.remote

import android.content.Context
import com.mochyy.mochymusic.link.LinkSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject

// while this phone steers a device on screen its settings win there: all of them when steering starts or the device comes back, then each one as it's changed here
internal class SettingsFollow(
    context: Context,
    private val remote: RemoteControl,
    private val foreground: kotlinx.coroutines.flow.StateFlow<Boolean>,
    private val scope: CoroutineScope,
) {
    private val settings = LinkSettings(context)

    fun start() {
        scope.launch {
            combine(remote.target, remote.reachable, foreground) { target, reachable, active ->
                target?.id?.takeIf { reachable && active }
            }
                .distinctUntilChanged()
                .collectLatest { steered ->
                    if (steered == null) return@collectLatest
                    // what the device last took from here, so only what changed since goes over
                    var landed: Map<String, Any>? = null
                    settings.followed().collect { values ->
                        val changed = landed?.let { old -> values.filter { (key, value) -> old[key] != value } } ?: values
                        if (changed.isEmpty()) return@collect
                        if (remote.applySettings(JSONObject(changed))) landed = values
                    }
                }
        }
    }
}
