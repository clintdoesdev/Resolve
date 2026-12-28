package com.novapixelstudios.resolve.design

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.annotation.RawRes

/**
 * Every sound in the app: five alerts and three moments. All of them are arrangements of real recordings (see
 * tools/make_sounds.py).
 *
 * Nothing else makes a sound. A planner that clicks and chimes at every touch is a toy, so taps, sliders, pages and the
 * glass are silent. The alerts are three chords of one phrase, and only finishing something resolves it, which is why
 * [DONE], [SIGN] and [DAY_RESOLVED] are never played for anything else.
 */
enum class Sound(@RawRes val file: Int, val ms: Int, val feel: Feeling? = null, /** When the last chord hits, so the picture can land with it. */ val lands: Int = 0) {
    HEADS_UP(R.raw.heads_up, 2000, Feeling.NUDGE),
    CALL(R.raw.call, 3100, Feeling.CALL),
    CALL_AGAIN(R.raw.call_again, 3700, Feeling.CALL_AGAIN),
    ALARM_RING(R.raw.alarm_ring, 12600),
    TIME_UP(R.raw.time_up, 3400, Feeling.TIME_UP),
    DONE(R.raw.done, 2200, Feeling.DONE, lands = 85),
    SIGN(R.raw.sign, 4400, lands = 1140),
    DAY_RESOLVED(R.raw.day_resolved, 6980, lands = 1780),
}

/** Plays the three moments. They follow the phone's own touch volume, so they are silent when the phone is. Alerts have their own player. */
class SoundKit(private val context: Context, private val haptics: Haptics, private val on: () -> Boolean) {
    private val touch = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var player: MediaPlayer? = null

    fun play(sound: Sound) {
        sound.feel?.let(haptics::play)
        if (on()) start(sound, touch, GAIN)
    }

    /** Lets the user hear a sound from the list in Settings, whatever is switched off. */
    fun preview(sound: Sound) = start(sound, media, 1f)

    private fun start(sound: Sound, how: AudioAttributes, gain: Float) {
        stop()
        quietly {
            val next = MediaPlayer()
            player = next
            next.setAudioAttributes(how)
            context.resources.openRawResourceFd(sound.file).use(next::setDataSource)
            next.setVolume(gain, gain)
            next.setOnCompletionListener { it.release(); if (player === it) player = null }
            // Getting ready off the main thread keeps the ring on the screen smooth.
            next.setOnPreparedListener { it.start() }
            next.prepareAsync()
        }
    }

    fun stop() {
        quietly { player?.release() }
        player = null
    }

    private companion object {
        /** A moment is said softly. */
        const val GAIN = .6f
    }
}
