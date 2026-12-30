package com.novapixelstudios.resolve.ui

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.novapixelstudios.resolve.data.Backups
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.planner.Goal
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Longer than this nobody listens to at six in the morning. */
private const val LONGEST = 20_000

/** Shorter than this it was a tap. */
private const val SHORTEST = 900

/** One recording: it listens to the microphone, plays what it heard, and says how loud it is right now. */
private class Memo(private val context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val speech = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).setAudioAttributes(speech).build()
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var meter: Visualizer? = null

    /** Whoever calls this has asked for the microphone first. */
    @SuppressLint("MissingPermission")
    fun record(to: File, onFull: () -> Unit): Boolean {
        stop()
        manager.requestAudioFocus(focus)
        val made = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        recorder = made
        return quietly {
            made.setAudioSource(MediaRecorder.AudioSource.MIC)
            made.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            made.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            made.setAudioChannels(1)
            made.setAudioSamplingRate(44_100)
            made.setAudioEncodingBitRate(96_000)
            made.setMaxDuration(LONGEST)
            made.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onFull() }
            made.setOutputFile(to.path)
            made.prepare()
            made.start()
            true
        } ?: false.also { stop() }
    }

    fun play(file: File, onEnd: () -> Unit): Boolean {
        stop()
        manager.requestAudioFocus(focus)
        val made = MediaPlayer()
        player = made
        return quietly {
            made.setAudioAttributes(speech)
            made.setDataSource(file.path)
            made.setOnCompletionListener { onEnd() }
            made.prepare()
            made.start()
            // Not every phone lets an app measure what it plays. Then the light breathes by itself.
            meter = quietly { Visualizer(made.audioSessionId).apply { measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS; enabled = true } }
            true
        } ?: false.also { stop() }
    }

    /** From 0 to 1, or null when nobody knows. */
    fun loud(): Float? = quietly {
        recorder?.let { sqrt(it.maxAmplitude / 20_000f).coerceIn(0f, 1f) } ?: meter?.let { on ->
            val now = Visualizer.MeasurementPeakRms()
            if (on.getMeasurementPeakRms(now) != Visualizer.SUCCESS) null else 10f.pow(now.mRms / 100f / 20f).let { sqrt(it * 4.2f).coerceIn(0f, 1f) }
        }
    }

    /** Ends whatever is on. False when there was nothing in the recording. */
    fun stop(): Boolean {
        val whole = recorder?.let { quietly { it.stop(); true } } ?: false
        recorder?.release()
        recorder = null
        quietly { meter?.release() }
        meter = null
        player?.release()
        player = null
        manager.abandonAudioFocusRequest(focus)
        return whole
    }

    /** The microphone can be busy, and a recording that was too short throws when it ends. */
    private fun <T> quietly(work: () -> T): T? = try {
        work()
    } catch (e: java.io.IOException) {
        Log.w("RESOLVE", "The recording did not work", e)
        null
    } catch (e: RuntimeException) {
        Log.w("RESOLVE", "The recording did not work", e)
        null
    }
}

/** How long a recording is, in milliseconds. 0 when there is none. */
private fun lengthOf(file: File?): Int {
    if (file == null || !file.exists()) return 0
    val player = MediaPlayer()
    return try {
        player.setDataSource(file.path)
        player.prepare()
        player.duration.coerceAtLeast(0)
    } catch (_: java.io.IOException) {
        0
    } catch (_: IllegalStateException) {
        0
    } finally {
        player.release()
    }
}

private enum class Talk { WAITS, LISTENS, PLAYS }

private const val BARS = 72

/** Holding the glass records why a goal matters, in the user's own voice. It plays when an alarm for it gets no answer. */
@Composable
fun VoicePage(goalId: Long) {
    val shell = LocalShell.current
    val context = LocalContext.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val goals by remember { shell.store.goals() }.live(null)
    val goal = goals?.firstOrNull { it.id == goalId } ?: return
    val folder = remember { Backups.voiceFolder(context) }
    val file = goal.voice?.let { File(folder, it) }?.takeIf { it.exists() }
    val memo = remember { Memo(context) }
    var talk by remember { mutableStateOf(Talk.WAITS) }
    var fresh by remember { mutableStateOf<File?>(null) }
    // By the clock and not by the frames, because a slow phone draws fewer of them.
    var began by remember { mutableLongStateOf(0L) }
    var since by remember { mutableFloatStateOf(0f) }
    fun spent() = SystemClock.elapsedRealtime() - began
    var short by remember { mutableStateOf(false) }
    val long = remember(file) { lengthOf(file) }
    val bars = remember { FloatArray(BARS) }
    var frame by remember { mutableIntStateOf(0) }
    var sure by remember { mutableStateOf(false) }

    fun save(goal: Goal, voice: String?) = shell.act {
        val old = goal.voice
        shell.store.save(goal.copy(voice = voice))
        if (old != null && old != voice) File(folder, old).delete()
    }
    fun end() {
        when (talk) {
            Talk.LISTENS -> {
                val made = fresh
                val whole = memo.stop()
                talk = Talk.WAITS
                fresh = null
                if (made == null) return
                if (!whole || spent() < SHORTEST) { made.delete(); short = true } else { save(goal, made.name); shell.haptics.play(Feeling.LAND) }
            }
            Talk.PLAYS -> { memo.stop(); talk = Talk.WAITS }
            Talk.WAITS -> Unit
        }
    }
    fun begin() {
        if (talk != Talk.WAITS) end()
        short = false
        val made = File(folder.apply { mkdirs() }, "goal-$goalId-${shell.graph.now.ms()}.m4a")
        since = 0f
        shell.haptics.play(Feeling.PASS)
        if (memo.record(made) { end() }) { began = SystemClock.elapsedRealtime(); fresh = made; talk = Talk.LISTENS } else { made.delete(); shell.say("The microphone is busy") }
    }
    val ask = rememberAsk(MICROPHONE, "Without the microphone there is nothing to record") { shell.say("Now hold the glass and talk") }
    val press by rememberUpdatedState { if (context.mayUse(MICROPHONE)) { begin(); true } else { ask(); false } }
    val letGo by rememberUpdatedState(::end)
    // A call or another app takes the microphone away, so nothing goes on in the background.
    LifecycleResumeEffect(Unit) { onPauseOrDispose { letGo() } }

    val live = talk != Talk.WAITS
    LaunchedEffect(live) {
        var last = 0L
        while (live || bars.any { it > .004f }) withFrameNanos { t ->
            val dt = if (last == 0L) .016f else ((t - last) / 1e9f).coerceIn(0f, .05f)
            last = t
            if (live) since = spent() / 1000f
            val loud = if (!live) 0f else memo.loud() ?: (.35f + .25f * sin(since * 5.1f) * sin(since * 1.9f + 1))
            for (i in bars.indices) {
                // Every bar has a will of its own, and the ones at the bottom are the quiet ones.
                val far = min(i, BARS - i) / (BARS / 2f)
                val to = loud * (.35f + .65f * abs(sin(i * 2.399f + since * 6))) * (1 - far * .35f)
                bars[i] += (to - bars[i]) * (1 - exp(-dt * 16))
            }
            if (live) {
                shell.glass.ease(Part.GLOW, .45f + .55f * loud, 12f)
                if (!calm) shell.glass.shake(loud * .02f)
            }
            frame++
        }
        shell.glass.ease(Part.GLOW, if (file == null) .25f else .7f)
    }

    Hero(
        bar = {
            BackBar("Why it matters") {
                if (file != null && talk != Talk.LISTENS) RoundButton(Icons.Trash, "Delete it", iconSize = 20.dp) { end(); shell.tick(); sure = true }
            }
        },
        foot = {
            when {
                talk == Talk.LISTENS -> Caption("Listening", "Let go when you are done")
                short -> Caption("Hold a little longer", "Hold the glass and talk. Ten seconds is enough.")
                file == null -> Caption("Say why it matters", "Hold the glass and talk. Ten seconds is enough.")
                else -> Caption("You said why", "Hold the glass to say it again.")
            }
            Row(Modifier.fillMaxWidth().surface(RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(look.card2, CircleShape), Alignment.Center) { Icon(Icons.AlarmClock, size = 20.dp) }
                Column(Modifier.weight(1f)) { Txt(goal.title, Type.title, lines = 1); Small("Plays in the last round of a full alarm. It stays on this phone.") }
            }
        },
        button = if (file == null || talk == Talk.LISTENS) null else ({
            Pill(if (talk == Talk.PLAYS) "Stop" else "Hear it", Modifier.fillMaxWidth(), if (talk == Talk.PLAYS) Icons.Pause else Icons.Play) {
                shell.tick()
                if (talk == Talk.PLAYS) end() else { since = 0f; if (memo.play(file) { end() }) { began = SystemClock.elapsedRealtime(); talk = Talk.PLAYS } else shell.say("This recording does not play") }
            }
        }),
        onTop = { room ->
            val r = glassOf(room)
            Box(Modifier.middleAt(room.x, room.y)) {
                if (live || file != null) GlassNumber(clock(if (live) (since * 1000).toInt() else long), size = (r * .42f).toInt().coerceIn(24, 46)) else Icon(Icons.Mic, size = (r * .40f).dp)
            }
            Box(
                Modifier.middleAt(room.x, room.y).size((r * 2).dp).clip(CircleShape)
                    .pointerInput(Unit) { detectTapGestures(onPress = { if (press()) { tryAwaitRelease(); letGo() } }) }
                    .semantics {
                        role = Role.Button
                        contentDescription = if (talk == Talk.LISTENS) "Stop recording" else "Record. Hold it, or tap twice to start and stop"
                        onClick { if (talk == Talk.LISTENS) letGo() else press(); true }
                    },
            )
        },
    ) { room ->
        val r = glassOf(room)
        LaunchedEffect(room, file == null) { shell.glass.come(room.y, r, glow = if (file == null) .25f else .7f, aura = .4f, x = room.x) }
        val quiet = look.track
        val loud = look.ember
        Box(
            Modifier.fillMaxSize().drawBehind {
                if (frame < 0) return@drawBehind
                for (i in 0 until BARS) {
                    val a = (i.toFloat() / BARS * 2 * PI - PI / 2).toFloat()
                    val v = bars[i]
                    val from = r + 14
                    val to = from + 3 + v * r * .42f
                    drawLine(
                        if (v > .03f) lerp(quiet, loud, (.35f + v * 1.4f).coerceAtMost(1f)) else quiet,
                        Offset((room.x + from * cos(a)).dp.toPx(), (room.y + from * sin(a)).dp.toPx()), Offset((room.x + to * cos(a)).dp.toPx(), (room.y + to * sin(a)).dp.toPx()),
                        3.4.dp.toPx(), StrokeCap.Round,
                    )
                }
            },
        )
    }
    if (sure) DeleteSheet({ sure = false }) { sure = false; shell.tick(); save(goal, null); shell.say("Deleted") }
}

@Composable
private fun DeleteSheet(onClose: () -> Unit, onDelete: () -> Unit) = Sheet(onClose, "Delete your recording?") {
    Small("There is no other copy, unless a backup has one.", size = 16)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        SoftPill("Delete it", Modifier.weight(1f), height = 58.dp, onClick = onDelete)
        Pill("Keep it", Modifier.weight(1f), onClick = onClose)
    }
}

private fun glassOf(room: Room): Float = min(min(room.width, 480f) * .27f, room.height * .33f)
private fun clock(ms: Int): String = "%d:%02d".format(ms / 60_000, (ms + 400) / 1000 % 60)
