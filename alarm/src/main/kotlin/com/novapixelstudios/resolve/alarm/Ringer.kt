package com.novapixelstudios.resolve.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import com.novapixelstudios.resolve.design.Haptics
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.planner.Ladder
import java.io.File
import java.io.IOException
import kotlin.math.max

/** Plays on the alarm channel of the phone, which rings even when the phone is on silent. */
internal class Ringer(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val haptics = Haptics(context) { true }
    private val later = Handler(context.mainLooper)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()
    private var player: MediaPlayer? = null
    private var tone: AudioTrack? = null

    /** Never over a phone call. It still shows and shakes. */
    private val inCall: Boolean
        get() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION || audio.mode == AudioManager.MODE_RINGTONE

    /** Asks music to wait. In the first moments of the service Android can still say no, so it is asked once more. */
    private fun takeFocus() {
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) later.postDelayed({ audio.requestAudioFocus(focus) }, 400)
    }

    /** One call: a phrase and a shake. */
    fun call(sound: Sound, gain: Float = 1f, onEnd: () -> Unit) {
        stop()
        sound.feel?.let(haptics::play)
        if (inCall) {
            later.postDelayed(onEnd, 1500)
            return
        }
        takeFocus()
        play(sound, gain)
        later.postDelayed(onEnd, sound.ms + 200L)
    }

    /**
     * A round of the full alarm: six rings with a rest between them. The first is at half volume, the fourth at full. With a
     * [voice], its owner speaks in the rests, and a rest is as long as that takes.
     */
    fun rounds(rings: Int, plain: Boolean, voice: File? = null, onRing: (Int) -> Unit, onVoice: (Int) -> Unit = {}, onEnd: () -> Unit) {
        stop()
        takeFocus()
        fun ring(i: Int) {
            if (i >= rings) {
                onEnd()
                return
            }
            onRing(i)
            haptics.alarm(i, rings)
            if (!inCall) if (plain) playTone(Ladder.gain(i)) else play(Sound.ALARM_RING, Ladder.gain(i))
            later.postDelayed({
                silence()
                val long = if (voice == null || inCall) null else speak(voice)
                if (long != null) onVoice(i)
                if (i + 1 >= rings) later.postDelayed(onEnd, long ?: 0) else later.postDelayed({ ring(i + 1) }, max(Ladder.REST_MS, (long ?: 0) + 700))
            }, Ladder.RING_MS + 600)
        }
        ring(0)
    }

    /** Plays a recording and returns how long it is, or null when this phone can not play it. */
    private fun speak(voice: File): Long? = try {
        player = MediaPlayer().apply {
            setAudioAttributes(attributes)
            setDataSource(voice.path)
            prepare()
            start()
        }
        player!!.duration.toLong().coerceIn(0, LONGEST)
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        // Whatever is in the file, the next ring comes.
        null
    }

    private fun play(sound: Sound, gain: Float) {
        silence()
        player = try {
            MediaPlayer.create(context, sound.file, attributes, 0)?.apply {
                setVolume(gain, gain)
                start()
            }
        } catch (_: RuntimeException) {
            null
        }
        // A phone that can not play the recording still has to make a noise.
        if (player == null) playTone(gain)
    }

    /** 520 Hz, half a second on and half off: the tone that wakes the most people. Made here, it needs no file. */
    private fun playTone(gain: Float) {
        silence()
        val rate = 16_000
        val samples = ShortArray(rate) { i -> if (i >= rate / 2) 0 else if ((i * 1040 / rate) % 2 == 0) 9000 else -9000 }
        tone = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build().apply {
                    write(samples, 0, samples.size)
                    setLoopPoints(0, samples.size, -1)
                    setVolume(gain)
                    play()
                }
        } catch (_: RuntimeException) {
            // The phone has no sound at all right now. The alarm still shows and shakes.
            null
        }
    }

    private fun silence() {
        try { player?.run { stop(); release() } } catch (_: RuntimeException) { }
        player = null
        try { tone?.run { stop(); release() } } catch (_: RuntimeException) { }
        tone = null
        haptics.stop()
    }

    fun stop() {
        later.removeCallbacksAndMessages(null)
        silence()
        audio.abandonAudioFocusRequest(focus)
    }

    private companion object {
        /** A recording is twenty seconds at most. */
        const val LONGEST = 21_000L
    }
}
