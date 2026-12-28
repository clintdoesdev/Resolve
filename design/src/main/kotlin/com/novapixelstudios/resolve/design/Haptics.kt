package com.novapixelstudios.resolve.design

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * What a moment feels like. Phones with a good motor play the first list, one after the other. Phones with a basic one
 * get the plain pulses: on, off, on, in milliseconds.
 */
enum class Feeling(internal val pulses: LongArray, internal vararg val parts: Pair<Int, Float>) {
    TICK(longArrayOf(0, 5), TICK_ to .5f),
    TOUCH(longArrayOf(0, 7), LOW_ to .5f),
    NUDGE(longArrayOf(0, 12), LOW_ to .8f),
    /** The moment the glass comes free. */
    PASS(longArrayOf(0, 10), TICK_ to .9f),
    LET_GO(longArrayOf(0, 14), CLICK_ to .8f),
    START(longArrayOf(0, 8, 40, 8, 40, 18), TICK_ to .5f, TICK_ to .7f, CLICK_ to 1f),
    TIME_UP(longArrayOf(0, 40, 80, 40), CLICK_ to 1f, TICK_ to .7f, LOW_ to .7f),
    DONE(longArrayOf(0, 12, 40, 18), CLICK_ to .8f, RISE_ to .6f),
    DONE_MUST(longArrayOf(0, 14, 50, 30), RISE_ to .8f, THUD_ to .9f),
    SIGN(longArrayOf(0, 10, 40, 24), CLICK_ to .7f, THUD_ to 1f),
    MOVED(longArrayOf(0, 8, 60, 8), TICK_ to .7f, LOW_ to .7f),
    DROPPED(longArrayOf(0, 16), FALL_ to .7f),
    LAND(longArrayOf(0, 20, 50, 60), THUD_ to 1f, CLICK_ to .6f),
    CALL(longArrayOf(0, 40, 50, 40, 200, 60), TICK_ to .8f, TICK_ to 1f, CLICK_ to 1f),
    CALL_AGAIN(longArrayOf(0, 60, 60, 60, 60, 120, 200, 60, 60, 120), CLICK_ to .8f, CLICK_ to 1f, CLICK_ to 1f, CLICK_ to 1f),
}

private const val CLICK_ = 1
private const val THUD_ = 2
private const val RISE_ = 4
private const val FALL_ = 6
private const val TICK_ = 7
private const val LOW_ = 8

class Haptics(context: Context, private val on: () -> Boolean) {
    private val vibrator: Vibrator? = (
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
        }
    )?.takeIf { it.hasVibrator() }

    private val rich: Map<Feeling, VibrationEffect> =
        if (vibrator != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Feeling.entries.mapNotNull { feeling ->
                val ids = feeling.parts.map { it.first }.toIntArray()
                if (!vibrator.areAllPrimitivesSupported(*ids)) return@mapNotNull null
                val effect = VibrationEffect.startComposition()
                feeling.parts.forEachIndexed { i, (id, scale) -> effect.addPrimitive(id, scale, if (i == 0) 0 else 40) }
                feeling to effect.compose()
            }.toMap()
        } else {
            emptyMap()
        }

    fun play(feeling: Feeling) {
        val motor = vibrator ?: return
        if (!on()) return
        quietly { motor.vibrate(rich[feeling] ?: VibrationEffect.createWaveform(feeling.pulses, -1)) }
    }

    /** The full alarm: long pulses that get stronger with each ring. It uses the alarm channel, so silent mode does not stop it. */
    fun alarm(ring: Int, rings: Int) {
        val motor = vibrator ?: return
        val strength = (110 + 145 * ring / (rings - 1).coerceAtLeast(1)).coerceIn(1, 255)
        val times = LongArray(24) { if (it % 2 == 0) (if (it == 0) 0L else 300L) else 200L }
        val power = IntArray(24) { if (it % 2 == 0) 0 else strength }
        val effect = VibrationEffect.createWaveform(times, if (motor.hasAmplitudeControl()) power else IntArray(24) { if (it % 2 == 0) 0 else VibrationEffect.DEFAULT_AMPLITUDE }, -1)
        quietly {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        }
    }

    fun stop() = quietly { vibrator?.cancel() }
}

/** For the motor and the speaker: when a phone refuses, the app goes on without. */
internal inline fun quietly(block: () -> Unit) {
    try { block() } catch (_: RuntimeException) { }
}
