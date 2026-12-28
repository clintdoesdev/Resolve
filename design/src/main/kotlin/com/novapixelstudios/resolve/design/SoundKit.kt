package com.novapixelstudios.resolve.design

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import androidx.annotation.RawRes
import kotlin.math.max
import kotlin.random.Random

/**
 * Every sound in the app. All of them are arrangements of real recordings (see tools/make_sounds.py).
 *
 * The three calls are three chords of one phrase, and only finishing something resolves it. So [DONE], [DONE_MUST],
 * [DAY_RESOLVED] and [QUARTER_LANDED] are never played for anything else.
 */
enum class Sound(@RawRes val file: Int, val ms: Int, val feel: Feeling? = null, /** When the last chord hits, so the picture can land with it. */ val lands: Int = 0) {
    HEADS_UP(R.raw.heads_up, 2000, Feeling.NUDGE),
    CALL(R.raw.call, 3100, Feeling.CALL),
    CALL_AGAIN(R.raw.call_again, 3700, Feeling.CALL_AGAIN),
    ALARM_RING(R.raw.alarm_ring, 12600),
    START(R.raw.start, 2700, Feeling.START, lands = 250),
    TIME_UP(R.raw.time_up, 3400, Feeling.TIME_UP),
    DONE(R.raw.done, 2200, Feeling.DONE, lands = 85),
    DONE_MUST(R.raw.done_must, 3500, Feeling.DONE_MUST, lands = 230),
    SIGN(R.raw.sign, 4400, lands = 1140),
    MOVED(R.raw.moved, 2500, Feeling.MOVED),
    DROPPED(R.raw.dropped, 1220, Feeling.DROPPED),
    DAY_RESOLVED(R.raw.day_resolved, 6980, lands = 1780),
    QUARTER_LANDED(R.raw.quarter_landed, 10980, lands = 5460),
    PULL(R.raw.pull, 8000),
    LIFT(R.raw.lift, 1900, Feeling.LET_GO),
    SETTLE(R.raw.settle, 2400, Feeling.NUDGE),
    TOUCH(R.raw.touch, 600, Feeling.TOUCH),
    TAP(R.raw.tap, 200, Feeling.TOUCH),
    TICK_1(R.raw.tick1, 140, Feeling.TICK),
    TICK_2(R.raw.tick2, 140, Feeling.TICK),
    TICK_3(R.raw.tick3, 140, Feeling.TICK),
}

/** Plays the short sounds. They use the system's own touch volume, so they are silent when the phone is. */
class SoundKit(private val context: Context, private val haptics: Haptics, private val on: () -> Boolean) {
    private val touch = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(touch).build()

    // SoundPool cuts anything longer than about five seconds, so the two long ones have their own player.
    private val long = setOf(Sound.DAY_RESOLVED, Sound.QUARTER_LANDED, Sound.ALARM_RING)
    private val loaded = Sound.entries.filter { it !in long }.associateWith { pool.load(context, it.file, 1) }
    private var player: MediaPlayer? = null
    private var lastTick = 0
    private var singing = 0

    fun play(sound: Sound, gain: Float = 1f, feel: Boolean = true) {
        if (feel) sound.feel?.let(haptics::play)
        if (!on()) return
        if (sound in long) playLong(sound, gain) else pool.play(loaded.getValue(sound), gain, gain, 1, 0, 1f)
    }

    /** One of three takes of the same small click, never the same one twice in a row. */
    fun tick(gain: Float = 1f, feel: Boolean = true) {
        lastTick = (lastTick + 1 + Random.nextInt(2)) % 3
        play(listOf(Sound.TICK_1, Sound.TICK_2, Sound.TICK_3)[lastTick], gain, feel)
    }

    private fun playLong(sound: Sound, gain: Float) {
        stop()
        player = runCatching {
            MediaPlayer.create(context, sound.file, touch, 0)?.apply {
                setVolume(gain, gain)
                setOnCompletionListener { it.release(); if (player === it) player = null }
                start()
            }
        }.getOrNull()
    }

    /** The glass sings while it is held: flat and quiet at rest, in tune and open once it lets go. */
    fun sing() {
        haptics.play(Feeling.TOUCH)
        if (!on()) return
        pool.play(loaded.getValue(Sound.TOUCH), 1f, 1f, 1, 0, 1f)
        singing = pool.play(loaded.getValue(Sound.PULL), .12f, .12f, 2, 0, .944f)
    }

    fun bend(pulled: Float) {
        if (singing == 0) return
        val k = clamp(pulled / .5f)
        val volume = .12f + .88f * k * k
        pool.setVolume(singing, volume, volume)
        pool.setRate(singing, .944f + .056f * ease(k))
    }

    /** Called a few times while the note fades, with 1 down to 0. */
    fun fade(left: Float) {
        if (singing == 0) return
        val v = max(0f, left)
        pool.setVolume(singing, v, v)
        if (v == 0f) { pool.stop(singing); singing = 0 }
    }

    val sings: Boolean get() = singing != 0

    fun stop() {
        quietly { player?.run { stop(); release() } }
        player = null
    }
}
