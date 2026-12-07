package com.mochyy.mochymusic.ui.component

import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

// high performance render effect cache, on android 12 to 14 blurs above 54 force multi pass buffer allocations and gpu stalls while android 15 and up handles any radius smoothly, so this clamps extreme radii on older versions, quantizes radii to avoid thousands of native filter allocations and returns null for radius 0.5 or less to free the offscreen layer
object BlurEffectCache {
    private val composeCache = ConcurrentHashMap<Int, RenderEffect>()
    private val nativeCache = ConcurrentHashMap<Int, android.graphics.RenderEffect>()

    // retrieves or creates a cached render effect, on android 12 to 14 blurs above 54 are clamped unless large radius is explicitly allowed and on android 15 and up the full radius is kept
    fun get(
        radius: Float,
        tileMode: Shader.TileMode = Shader.TileMode.CLAMP,
        allowLargeRadius: Boolean = false,
    ): RenderEffect? {
        if (com.mochyy.mochymusic.ui.theme.LookTheme.noBlur || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0.5f) {
            return null
        }

        val effectiveRadius = if (Build.VERSION.SDK_INT <= 34 && !allowLargeRadius) {
            radius.coerceAtMost(54f)
        } else {
            radius
        }

        val quant = when {
            effectiveRadius <= 16f -> 0.5f
            effectiveRadius <= 32f -> 1.0f
            effectiveRadius <= 64f -> 2.0f
            else -> 4.0f
        }
        val step = (effectiveRadius / quant).roundToInt().coerceAtLeast(1)
        val key = (step * 100) + (quant * 10).toInt() + tileMode.ordinal

        return composeCache.getOrPut(key) {
            val r = step * quant
            android.graphics.RenderEffect
                .createBlurEffect(r, r, tileMode)
                .asComposeRenderEffect()
        }
    }

    /** a blur on a thing itself (a lyric line, a morphing title, a menu row), snapped coarser so animations don't churn dozens of skia targets */
    fun element(
        radius: Float,
        tileMode: Shader.TileMode = Shader.TileMode.CLAMP,
    ): RenderEffect? {
        if (!com.mochyy.mochymusic.ui.utils.AppMotion.elementBlur || radius <= 0.5f) return null
        val snapped = when {
            radius <= 16f -> (radius / 2f).roundToInt().coerceAtLeast(1) * 2f
            radius <= 32f -> (radius / 4f).roundToInt().coerceAtLeast(4) * 4f
            else -> (radius / 6f).roundToInt().coerceAtLeast(6) * 6f
        }
        return get(snapped, tileMode)
    }

    /** The radius [get] actually blurs by: clamped on API <= 34 unless [allowLargeRadius]. */
    fun effectiveRadius(radius: Float, allowLargeRadius: Boolean = false): Float = when {
        com.mochyy.mochymusic.ui.theme.LookTheme.noBlur -> 0f
        Build.VERSION.SDK_INT <= 34 && !allowLargeRadius -> radius.coerceAtMost(54f)
        else -> radius
    }

    /** [radius] rounded to the step [get] caches by, so a cache keyed on it matches [get]'s. */
    fun quantize(radius: Float): Float {
        val quant = when {
            radius <= 16f -> 0.5f
            radius <= 32f -> 1.0f
            radius <= 64f -> 2.0f
            else -> 4.0f
        }
        return (radius / quant).roundToInt().coerceAtLeast(1) * quant
    }

    // retrieves or creates a cached platform render effect for views and texture views
    fun getNative(
        radius: Float,
        tileMode: Shader.TileMode = Shader.TileMode.CLAMP
    ): android.graphics.RenderEffect? {
        if (com.mochyy.mochymusic.ui.theme.LookTheme.noBlur || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0.5f) {
            return null
        }

        val effectiveRadius = if (Build.VERSION.SDK_INT <= 34) {
            radius.coerceAtMost(54f)
        } else {
            radius
        }

        val quant = when {
            effectiveRadius <= 16f -> 0.5f
            effectiveRadius <= 32f -> 1.0f
            effectiveRadius <= 64f -> 2.0f
            else -> 4.0f
        }
        val step = (effectiveRadius / quant).roundToInt().coerceAtLeast(1)
        val key = (step * 100) + (quant * 10).toInt() + tileMode.ordinal

        return nativeCache.getOrPut(key) {
            val r = step * quant
            android.graphics.RenderEffect.createBlurEffect(r, r, tileMode)
        }
    }

    // drops cached native render effects when the ui hides so skia filters aren't pinned in ram
    fun clear() {
        composeCache.clear()
        nativeCache.clear()
    }
}
