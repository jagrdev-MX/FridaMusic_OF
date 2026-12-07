// offline mode state shared across playback, lyrics, and any installed catalog backend

package com.mochyy.mochymusic.utils

import com.mochyy.mochymusic.backend.CatalogBackend

object OfflineMode {
    @Volatile
    var isOn: Boolean = false
        private set

    fun set(on: Boolean) {
        isOn = on
        CatalogBackend.offline = on
    }
}
