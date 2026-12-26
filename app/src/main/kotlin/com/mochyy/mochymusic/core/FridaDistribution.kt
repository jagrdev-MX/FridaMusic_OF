package com.mochyy.mochymusic.core

import com.mochyy.mochymusic.BuildConfig

/** Distribution is independent of build type and flavor. */
object FridaDistribution {
    val isPlay: Boolean = BuildConfig.FRIDA_DISTRIBUTION == "play"
    val externalUpdates: Boolean get() = !isPlay
    // Developer tools remain available in every build type and distribution.
    val developerTools: Boolean get() = true
    /** Internal diagnostics are only for locally built GMS debug/fast variants. */
    val internalTestTools: Boolean
        get() = BuildConfig.FRIDA_DISTRIBUTION == "local" &&
            (BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "fast") &&
            BuildConfig.FLAVOR_variant == "gms"
}
