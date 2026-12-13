package com.mochyy.mochymusic.ui.component

import androidx.compose.runtime.Composable
import com.mochyy.mochymusic.constants.FullHapticsKey
import com.mochyy.mochymusic.constants.FullHapticsStrengthKey
import com.mochyy.mochymusic.ui.player.ipod.rememberIpodHaptics
import com.mochyy.mochymusic.utils.rememberPreference

internal val hapticStrengthLevels = listOf(10, 20, 50, 60, 80, 100)

internal fun hapticStrengthLevel(value: Int): Int =
    hapticStrengthLevels.minByOrNull { kotlin.math.abs(it - value) } ?: 50

/** User initiated feedback through the existing wheel motor. */
@Composable
internal fun rememberInteractionHaptic(pattern: com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction =
    com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction.SELECT): () -> Unit {
    val (enabled) = rememberPreference(FullHapticsKey, defaultValue = true)
    val (strength) = rememberPreference(FullHapticsStrengthKey, defaultValue = 50)
    val motor = rememberIpodHaptics()
    return {
        if (enabled) {
            motor.interaction(pattern, hapticStrengthLevel(strength))
        }
    }
}
