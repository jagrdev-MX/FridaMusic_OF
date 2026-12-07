// VivoSystem.kt

package com.mochyy.mochymusic.utils

import android.content.Context

// vivo's music card, the player originos draws on the lock screen and in its origin island (playback/OriginCard.kt)
const val VivoMusicCardPackage = "com.vivo.musicwidgetmix"

@Volatile
private var originIsland: Boolean? = null

// a vivo or iqoo phone with the music card, which puts the playing song on the origin island; asked once, the card never comes and goes
fun hasOriginIsland(context: Context): Boolean = originIsland
    ?: runCatching { context.packageManager.getPackageInfo(VivoMusicCardPackage, 0) }.isSuccess.also { originIsland = it }
