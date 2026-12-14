package com.mochyy.mochymusic.core

import com.mochyy.mochymusic.BuildConfig

/** Distribution is independent of build type and flavor. */
object FridaDistribution {
    val isPlay: Boolean = BuildConfig.FRIDA_DISTRIBUTION == "play"
    val externalUpdates: Boolean get() = !isPlay
    // Add genuinely developer-only tools here as they are identified.
    val developerTools: Boolean get() = !isPlay
}
