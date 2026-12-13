package com.mochyy.mochymusic.ui.player.ipod

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.mochyy.mochymusic.ui.player.studio.vibrator

// the click wheel's feel: a crisp tick per notch, a firm click for the buttons and a light clack when they let go
@Stable
class IpodHaptics(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val vibrator: Vibrator? = context.vibrator()?.takeIf { it.hasVibrator() }
    // effects are held as plain objects so android 7 never loads the vibration effect class, it only came in android 8
    private val tickEffect = effect(Primitive.TICK, 0.55f, predefined = VibrationEffect.EFFECT_TICK, oneShotMs = 8, amplitude = 90)
    private val pressEffect = effect(Primitive.CLICK, 0.85f, predefined = VibrationEffect.EFFECT_CLICK, oneShotMs = 16, amplitude = 200)
    private val releaseEffect = effect(Primitive.TICK, 0.35f, predefined = VibrationEffect.EFFECT_TICK, oneShotMs = 6, amplitude = 60)
    // Interaction rhythms adapted from BitChord (kushagrasinghx, GPL-3.0).
    enum class Interaction { TICK, TAP, SELECT, TOGGLE_ON, TOGGLE_OFF, SKIP_NEXT, SKIP_PREVIOUS, RESUME, PAUSE, EXPAND, COLLAPSE, DISMISS, HOLD_START, HOLD_END, SLAM }
    private data class Beat(val primitive: Primitive, val scale: Float, val gap: Long)
    private val canScale = Build.VERSION.SDK_INT >= 26 && vibrator?.hasAmplitudeControl() == true
    private val primitivesSupported = if (Build.VERSION.SDK_INT >= 30 && vibrator != null)
        vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK, VibrationEffect.Composition.PRIMITIVE_CLICK) else false
    private val lowTickSupported = if (Build.VERSION.SDK_INT >= 31 && vibrator != null)
        vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) else false
    private val interactions = HashMap<Pair<Interaction, Int>, Any>()
    private val interactionLevels = intArrayOf(10, 20, 50, 60, 80, 100)

    fun tick() = play(tickEffect, 8L)

    fun press() = play(pressEffect, 16L)

    fun release() = play(releaseEffect, 6L)

    // a whole button click in one go, for the ring's buttons that only know they were tapped once the finger lifts
    fun click() = play(pressEffect, 16L)

    /** Same motor as the wheel, with adjustable strength for general UI actions. */
    fun interactionTick(strength: Int) {
        interaction(Interaction.SELECT, strength)
    }

    fun interaction(pattern: Interaction, strength: Int) {
        if (vibrator == null) return
        val level = interactionLevels.minByOrNull { kotlin.math.abs(it - strength) } ?: 50
        val beats = rhythm(pattern)
        val effect = synchronized(interactions) {
            interactions.getOrPut(pattern to level) { compile(beats, level) }
        }
        play(effect, beats.sumOf { it.gap + 14L })
    }

    private fun rhythm(pattern: Interaction): List<Beat> = when (pattern) {
        Interaction.TICK -> listOf(Beat(Primitive.TICK, .35f, 0))
        Interaction.TAP -> listOf(Beat(Primitive.CLICK, .5f, 0))
        Interaction.SELECT -> listOf(Beat(Primitive.TICK, .4f, 0), Beat(Primitive.CLICK, .75f, 18))
        Interaction.TOGGLE_ON -> listOf(Beat(Primitive.TICK, .4f, 0), Beat(Primitive.CLICK, .9f, 14))
        Interaction.TOGGLE_OFF -> listOf(Beat(Primitive.CLICK, .75f, 0), Beat(Primitive.TICK, .3f, 14))
        Interaction.SKIP_NEXT -> listOf(Beat(Primitive.TICK, .4f, 0), Beat(Primitive.TICK, .55f, 16), Beat(Primitive.CLICK, .7f, 16))
        Interaction.SKIP_PREVIOUS -> listOf(Beat(Primitive.CLICK, .7f, 0), Beat(Primitive.TICK, .55f, 16), Beat(Primitive.TICK, .4f, 16))
        Interaction.RESUME -> listOf(Beat(Primitive.LOW_TICK, .5f, 0), Beat(Primitive.CLICK, .85f, 22))
        Interaction.PAUSE -> listOf(Beat(Primitive.CLICK, .85f, 0), Beat(Primitive.LOW_TICK, .4f, 22))
        Interaction.EXPAND -> listOf(Beat(Primitive.TICK, .3f, 0), Beat(Primitive.TICK, .45f, 12), Beat(Primitive.CLICK, .6f, 12))
        Interaction.COLLAPSE -> listOf(Beat(Primitive.CLICK, .6f, 0), Beat(Primitive.TICK, .45f, 12), Beat(Primitive.TICK, .3f, 12))
        Interaction.DISMISS -> listOf(Beat(Primitive.CLICK, .7f, 0), Beat(Primitive.LOW_TICK, .4f, 18))
        Interaction.HOLD_START -> listOf(Beat(Primitive.LOW_TICK, .45f, 0), Beat(Primitive.CLICK, .7f, 18))
        Interaction.HOLD_END -> listOf(Beat(Primitive.CLICK, .6f, 0), Beat(Primitive.LOW_TICK, .3f, 16))
        Interaction.SLAM -> listOf(Beat(Primitive.CLICK, 1f, 0), Beat(Primitive.LOW_TICK, .6f, 24))
    }

    private fun compile(beats: List<Beat>, level: Int): Any {
        if (Build.VERSION.SDK_INT < 26) {
            val selected = if (beats.size > 2) listOf(beats.first(), beats.last()) else beats
            return LongArray(selected.size * 2) { index ->
                if (index % 2 == 0) { if (index == 0) 0L else selected[index / 2].gap.coerceAtLeast(20) }
                else 20L
            }
        }
        val strength = .35f + .95f * level / 100f
        if (Build.VERSION.SDK_INT >= 30 && primitivesSupported) {
            var composition = VibrationEffect.startComposition()
            beats.forEach { beat ->
                val id = when (beat.primitive) {
                    Primitive.TICK -> VibrationEffect.Composition.PRIMITIVE_TICK
                    Primitive.CLICK -> VibrationEffect.Composition.PRIMITIVE_CLICK
                    Primitive.LOW_TICK -> if (Build.VERSION.SDK_INT >= 31 && lowTickSupported)
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_TICK
                }
                composition = composition.addPrimitive(id, (beat.scale * strength).coerceIn(.01f, 1f), beat.gap.toInt())
            }
            return composition.compose()
        }
        val selected = if (canScale || beats.size <= 2) beats else listOf(beats.first(), beats.last())
        val timings = LongArray(selected.size * 2)
        val amplitudes = IntArray(timings.size)
        selected.forEachIndexed { index, beat ->
            timings[index * 2] = if (index == 0) 0 else beat.gap.coerceAtLeast(if (canScale) 0 else 20)
            timings[index * 2 + 1] = if (!canScale) 20L else if (beat.primitive == Primitive.TICK) 8L else 14L
            val base = if (beat.primitive == Primitive.CLICK) 210 else if (beat.primitive == Primitive.LOW_TICK) 95 else 110
            amplitudes[index * 2 + 1] = (base * beat.scale * strength).toInt().coerceIn(1, 255)
        }
        return if (canScale) VibrationEffect.createWaveform(timings, amplitudes, -1)
            else VibrationEffect.createWaveform(timings, -1)
    }

    // handed to a thread of its own: each buzz is a call into the system, and on miui a fast spin of them stuttered the list
    private fun play(effect: Any?, fallbackMs: Long) {
        val motor = vibrator ?: return
        if (android.provider.Settings.System.getInt(resolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        HapticsThread.handler.post {
            runCatching {
                if (Build.VERSION.SDK_INT >= 26 && effect is VibrationEffect) {
                    motor.vibrate(effect)
                } else if (effect is LongArray) {
                    @Suppress("DEPRECATION")
                    motor.vibrate(effect, -1)
                } else {
                    @Suppress("DEPRECATION")
                    motor.vibrate(fallbackMs)
                }
            }
        }
    }

    // the best the motor can do, newest first: a composed primitive, a predefined effect, then a short pulse
    private fun effect(primitive: Primitive, scale: Float, predefined: Int, oneShotMs: Long, amplitude: Int): Any? {
        val motor = vibrator ?: return null
        if (Build.VERSION.SDK_INT >= 30) composed(motor, primitive, scale)?.let { return it }
        if (Build.VERSION.SDK_INT >= 29) return VibrationEffect.createPredefined(predefined)
        if (Build.VERSION.SDK_INT >= 26) {
            val strength = if (motor.hasAmplitudeControl()) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
            return VibrationEffect.createOneShot(oneShotMs, strength)
        }
        return null
    }

    @RequiresApi(30)
    private fun composed(motor: Vibrator, primitive: Primitive, scale: Float): VibrationEffect? {
        val id = when (primitive) {
            Primitive.TICK -> VibrationEffect.Composition.PRIMITIVE_TICK
            Primitive.CLICK -> VibrationEffect.Composition.PRIMITIVE_CLICK
            Primitive.LOW_TICK -> if (Build.VERSION.SDK_INT >= 31 && lowTickSupported)
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_TICK
        }
        if (!motor.areAllPrimitivesSupported(id)) return null
        return VibrationEffect.startComposition().addPrimitive(id, scale).compose()
    }

    private enum class Primitive { TICK, CLICK, LOW_TICK }
}

// one small thread for the whole app, started the first time the wheel buzzes
private object HapticsThread {
    val handler: Handler by lazy {
        val thread = HandlerThread("IpodHaptics").apply { start() }
        Handler(thread.looper)
    }
}

@Composable
fun rememberIpodHaptics(): IpodHaptics {
    val context = LocalContext.current.applicationContext
    return remember(context) { sharedIpodHaptics(context) }
}

private var sharedMotor: IpodHaptics? = null

@Synchronized
private fun sharedIpodHaptics(context: Context): IpodHaptics =
    sharedMotor ?: IpodHaptics(context).also { sharedMotor = it }
