// Unified iOS-calibrated physics spring tokens for fluid, interruptible motion across Mochy.
package com.mochyy.mochymusic.ui.utils

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

internal object MochyMotion {
    /** Crisp, critically-damped iOS-style spring for sheets & overlays (no sluggish tail, preserves velocity). */
    val Sheet: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 340f,
        visibilityThreshold = 0.0005f,
    )

    /** Player sheet expand/collapse spring in Dp (snappy, fluid, never mushy). */
    val PlayerSheetDp: SpringSpec<Dp> = spring(
        dampingRatio = 0.94f,
        stiffness = 240f,
    )

    /** Navigation screen slide physics (iOS push/pop cadence, pairs with NavFade). */
    val NavSlide: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.92f,
        stiffness = 420f,
    )

    /** Navigation crossfade physics matched to NavSlide so slide and opacity never drift apart. */
    val NavFade: SpringSpec<Float> = spring(
        dampingRatio = 1f,
        stiffness = 480f,
    )

    /** Collapsing headers, search bars, and chrome reveals (instant velocity-continuous reversal). */
    val Header: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 360f,
        visibilityThreshold = 0.001f,
    )

    /** Organic morphs (profile card flight, page switches, controls immersion) with subtle settle. */
    val Morph: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 300f,
        visibilityThreshold = 0.0005f,
    )

    /** Fast tactile spring for press feedback, badges, and micro-interactions. */
    val Snappy: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 460f,
        visibilityThreshold = 0.001f,
    )
}
