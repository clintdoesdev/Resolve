package com.novapixelstudios.resolve.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Field
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Haptics
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Tag
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.glassBall
import com.novapixelstudios.resolve.design.lightArc
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Stop
import com.novapixelstudios.resolve.planner.Walk
import java.security.SecureRandom
import kotlin.math.PI
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Stop.said: String
    get() = when (this) { Stop.SWIPE -> "Swipe up"; Stop.STEPS -> "Walk ${Walk.ENOUGH} steps"; Stop.CODE -> "Scan a code"; Stop.PHOTO -> "Take a photo" }

private val Stop.icon: ImageVector
    get() = when (this) { Stop.SWIPE -> Icons.ChevronsUp; Stop.STEPS -> Icons.Footprints; Stop.CODE -> Icons.Scan; Stop.PHOTO -> Icons.Camera }

private val Stop.looks: Boolean get() = this == Stop.CODE || this == Stop.PHOTO

private fun Context.steps(): Sensor? = getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

/**
 * What really ends the alarm on this phone, right now. When the camera is not allowed, or there is no code to look for, it
 * is a swipe after all: an alarm that can not be ended is worse than one that ends too easily.
 */
fun Stop.orSwipe(context: Context, code: String?): Stop = when (this) {
    Stop.SWIPE -> this
    Stop.STEPS -> if (context.steps() != null) this else Stop.SWIPE
    Stop.CODE -> if (code != null && context.hasCamera() && context.mayUse(CAMERA)) this else Stop.SWIPE
    Stop.PHOTO -> if (context.hasCamera() && context.mayUse(CAMERA)) this else Stop.SWIPE
}

/** Asks for [permission] at the moment it is needed. When Android does not ask any more, it shows the way to the settings. */
@Composable
fun rememberAsk(permission: String, without: String, onYes: () -> Unit): () -> Unit {
    val shell = LocalShell.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val yes by rememberUpdatedState(onYes)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        when {
            ok -> yes()
            activity?.shouldShowRequestPermissionRationale(permission) == true -> shell.say(without)
            else -> shell.say(without, "Settings") { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    return { if (context.mayUse(permission)) yes() else ask.launch(permission) }
}

/** Opens the ways an alarm can end. */
@Composable
fun StopField(stop: Stop, onClick: () -> Unit) {
    val shell = LocalShell.current
    val context = LocalContext.current
    val settings by shell.graph.settings.flow.live(shell.settings)
    Field(Icons.AlarmClock, "How it stops", Modifier.fillMaxWidth(), value = stop.said, arrow = true, onClick = onClick)
    if (stop.orSwipe(context, settings.stopCode) != stop) Small(
        if (stop == Stop.CODE && settings.stopCode == null) "There is no code yet, so a swipe still ends it." else "The camera is not allowed, so a swipe still ends it.",
        Modifier.padding(horizontal = 4.dp), color = LocalLook.current.emberInk,
    )
}

@Composable
fun StopSheet(stop: Stop, onClose: () -> Unit, onPick: (Stop) -> Unit) {
    val shell = LocalShell.current
    val context = LocalContext.current
    val settings by shell.graph.settings.flow.live(shell.settings)
    var asked by remember { mutableStateOf(Stop.CODE) }
    fun take(next: Stop) {
        shell.tick()
        onPick(next)
        if (next == Stop.CODE && settings.stopCode == null) shell.nav.go(Route.StopCode)
    }
    val ask = rememberAsk(CAMERA, "Without the camera it stays a swipe") { take(asked) }
    val all = Stop.entries.filter { if (it.looks) context.hasCamera() else it == Stop.SWIPE || context.steps() != null }
    Sheet(onClose, "How it stops") {
        Column {
            for (one in all) StopRow(one, one == stop, onCode = if (one == Stop.CODE && settings.stopCode != null) ({ shell.nav.go(Route.StopCode) }) else null) {
                if (one.looks) { asked = one; ask() } else take(one)
            }
        }
        Small("Only for this one, and only when it is a must. You can always move it or drop it instead.", Modifier.padding(horizontal = 4.dp), size = 15)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            SoftPill("Try it", Modifier.weight(1f), height = 58.dp, enabled = stop.orSwipe(context, settings.stopCode) == stop) { shell.nav.go(Route.TryStop(stop.name)) }
            Pill("Done", Modifier.weight(1f), onClick = onClose)
        }
    }
}

@Composable
private fun StopRow(stop: Stop, on: Boolean, onCode: (() -> Unit)?, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.press(role = Role.RadioButton, state = if (on) "Chosen" else null, onClick = onClick).fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(look.card2, CircleShape), Alignment.Center) { Icon(stop.icon, size = 20.dp) }
        Column(Modifier.weight(1f)) {
            Txt(stop.said, Type.title)
            Small(
                when (stop) {
                    Stop.SWIPE -> "The way it is now"
                    Stop.STEPS -> "Gets you out of bed"
                    Stop.CODE -> "One on your coffee, a book or the fridge"
                    Stop.PHOTO -> "Of the shoes, the desk, the open book"
                },
            )
        }
        if (onCode != null) RoundButton(Icons.Code2D, "Change the code", iconSize = 19.dp, onClick = onCode)
        Box(Modifier.size(26.dp).border(if (on) 8.dp else 1.75.dp, if (on) look.ink else look.ink3, CircleShape))
    }
}

// ---- the alarm that asks for more

/**
 * What a tougher alarm shows instead of the big clock: what is due, what it takes, and that in the middle of the screen.
 * The glass at the bottom stays shut until [open].
 */
@Composable
fun LockedAlarm(
    tag: String, title: String, stop: Stop, code: String?, open: Boolean, haptics: Haptics, onOpen: (ByteArray?) -> Unit,
    end: @Composable BoxScope.() -> Unit, below: (@Composable RowScope.() -> Unit)? = null,
) {
    val look = LocalLook.current
    var note by remember { mutableStateOf<String?>(null) }
    var noted by remember { mutableIntStateOf(0) }
    LaunchedEffect(noted) { delay(2600); note = null }
    fun say(text: String) { note = text; noted++ }
    var broken by remember { mutableStateOf(false) }
    val sub = when {
        broken -> "The camera does not open, so a swipe will do"
        open -> when (stop) { Stop.STEPS -> "You are up. Now begin"; Stop.CODE -> "That is the one. Now begin"; else -> "Kept. Now begin" }
        note != null -> note!!
        stop == Stop.STEPS -> "Walk ${Walk.ENOUGH} steps to stop it"
        stop == Stop.CODE -> "Scan your code to stop it"
        else -> "Take a photo to stop it"
    }
    val gate = @Composable { it: Modifier ->
        Gate(stop, code, open, haptics, it, onOpen = { haptics.play(Feeling.LAND); onOpen(it) }, onFail = { broken = true; onOpen(null) }, onSay = ::say)
    }
    val words = @Composable {
        Txt(title, type(33, 550, 1.1f, -.025f), Modifier.widthIn(max = 340.dp).semantics { heading() }, align = TextAlign.Center, lines = 2)
        Small(sub, Modifier.padding(top = 10.dp).widthIn(max = 320.dp).semantics { liveRegion = LiveRegionMode.Polite }, size = 17, align = TextAlign.Center)
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)).padding(bottom = 176.dp + bottomInset()), Alignment.TopCenter) {
        val beside = maxWidth > maxHeight * 1.9f
        Column(Modifier.widthIn(max = if (beside) 900.dp else 560.dp).fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 48.dp)) {
                Tag(tag, look.emberWash, look.emberInk, Modifier.align(Alignment.Center), height = 34.dp, size = 15)
                end()
            }
            if (beside) Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                gate(Modifier.weight(1f))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { words(); below?.let { Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), content = it) } }
            } else {
                Column(Modifier.padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { words() }
                gate(Modifier.weight(1f).fillMaxWidth())
                below?.let { Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp), content = it) }
            }
        }
    }
}

/** The thing itself: a ring that fills with steps, or the camera behind glass. */
@Composable
private fun Gate(stop: Stop, code: String?, open: Boolean, haptics: Haptics, modifier: Modifier, onOpen: (ByteArray?) -> Unit, onFail: () -> Unit, onSay: (String) -> Unit) = BoxWithConstraints(modifier, Alignment.Center) {
    val r = min(min(maxWidth.value * .34f, 132f), maxHeight.value / 2 - 20).coerceAtLeast(34f)
    when {
        open -> Passed(r, stop.icon)
        stop == Stop.STEPS -> Steps(r, haptics) { onOpen(null) }
        stop == Stop.CODE -> Porthole(r) { Viewfinder(Modifier.fillMaxSize(), onCode = { if (it == code) onOpen(null) else onSay("That is another code") }, onFail = onFail) }
        else -> {
            val shutter = remember { Shutter() }
            val scope = rememberCoroutineScope()
            var busy by remember { mutableStateOf(false) }
            val small = r < 72
            Porthole(r, if (small) Modifier.offset(x = (-44).dp) else Modifier) { Viewfinder(Modifier.fillMaxSize(), shutter, onFail = onFail) }
            Box(
                Modifier.offset(if (small) (r + 12).dp else 0.dp, if (small) 0.dp else (r - 12).dp).press("Take the photo") {
                    if (busy) return@press
                    busy = true
                    haptics.play(Feeling.PASS)
                    scope.launch {
                        val picture = shutter.take()
                        busy = false
                        if (picture != null) onOpen(picture) else onSay("That did not work. Once more")
                    }
                }.size(66.dp).background(Color.White, CircleShape).border(3.dp, Color.Black.copy(alpha = .12f), CircleShape),
                Alignment.Center,
            ) { Icon(Icons.Camera, size = 25.dp, color = Look.Light.ink) }
        }
    }
}

/** It is done: the ring is whole and lime. */
@Composable
private fun Passed(r: Float, icon: ImageVector) {
    val dark = LocalLook.current.dark
    val calm = LocalCalm.current
    var there by remember { mutableStateOf(calm) }
    LaunchedEffect(Unit) { there = true }
    val part by animateFloatAsState(if (there) 1f else 0f, spring(stiffness = 90f), label = "passed")
    Box(Modifier.size(((r + 20) * 2).dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { glassBall(r + 20, r + 20, r, Light.LIME, part, 1f, 1f, dark, aura = .6f, haze = .2f) }
        Icon(icon, size = (r * .5f).dp)
    }
}

@Composable
private fun Steps(r: Float, haptics: Haptics, onEnough: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val look = LocalLook.current
    val enough by rememberUpdatedState(onEnough)
    var steps by rememberSaveable { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val before = steps
        val walk = Walk()
        val ear = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = min(Walk.ENOUGH, before + walk.feel(event.timestamp / 1_000_000, event.values[0], event.values[1], event.values[2]))
                if (now == steps) return
                steps = now
                view.keepScreenOn = true
                haptics.play(Feeling.TICK)
                if (now == Walk.ENOUGH) enough()
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensors.registerListener(ear, context.steps(), SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { sensors.unregisterListener(ear) }
    }
    val part by animateFloatAsState(steps / Walk.ENOUGH.toFloat(), spring(stiffness = 160f), label = "steps")
    Box(Modifier.size(((r + 20) * 2).dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { 
            glassBall(r + 20, r + 20, r, look.accent.light, part, 1f, 1f, look.dark, aura = .25f + .35f * part, haze = .2f)
            // Where the light still has to go.
            if (part < .99f) drawArc(look.track, -90f + 360 * part, 360 * (1 - part), false, Offset(center.x - (r * .835f).dp.toPx(), center.y - (r * .835f).dp.toPx()), Size((r * 1.67f).dp.toPx(), (r * 1.67f).dp.toPx()), style = Stroke((r * .05f).dp.toPx()))
        }
        GlassNumber("$steps", sub = "of ${Walk.ENOUGH}", size = (r * .72f).toInt().coerceIn(24, 76), subSize = if (r < 60) 12 else 15)
    }
}

/** A round window. The dark edge and the light on it make a flat picture look like it is behind glass. */
@Composable
fun Porthole(r: Float, modifier: Modifier = Modifier, light: Light = LocalLook.current.accent.light, content: @Composable BoxScope.() -> Unit) = Box(modifier.size(((r + 20) * 2).dp), Alignment.Center) {
    Box(Modifier.size((r * 2).dp).clip(CircleShape).background(Color(0xFF0B0A0D)), Alignment.Center, content = content)
    Canvas(Modifier.fillMaxSize()) {
        val side = r.dp.toPx()
        drawCircle(Brush.radialGradient(.70f to Color.Transparent, .90f to Color.Black.copy(alpha = .22f), 1f to Color.Black.copy(alpha = .55f), center = center, radius = side), side)
        lightArc(r + 20, r + 20, r - 2, 3.4f, 0f, 2 * PI.toFloat(), light, .9f)
        lightArc(r + 20, r + 20, r - 13, 2.4f, (PI * 1.12).toFloat(), .85f, Light.PEARL, .30f)
    }
}

/** Lets someone find out how it ends before it is six in the morning, and whether this phone can do it. */
@Composable
fun TryStopPage(stop: Stop) {
    val shell = LocalShell.current
    val settings by shell.graph.settings.flow.live(shell.settings)
    var open by remember { mutableStateOf(stop == Stop.SWIPE) }
    LaunchedEffect(open) { if (open) shell.glass.alarm() else shell.glass.waitBelow() }
    LockedAlarm(
        "Test", "This is how it ends", stop, settings.stopCode, open, shell.haptics, onOpen = { open = true },
        end = { RoundButton(Icons.Close, "Leave the test", Modifier.align(Alignment.CenterEnd), iconSize = 20.dp) { shell.nav.back() } },
    )
    OverGlass {
        Dome(if (open) "Swipe up to end it" else "Still locked", shell.glass, shell.haptics, strong = true, enabled = open) {
            shell.haptics.play(Feeling.LAND)
            shell.glass.pullDone()
            shell.nav.back()
            shell.say("That is how it ends")
        }
    }
}

// ---- the code

/** Takes any code that is around the house, or makes one to print. There is one for the whole app, so it can not be the wrong one at six. */
@Composable
fun StopCodePage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.mayUse(CAMERA)) }
    var failed by remember { mutableStateOf(false) }
    var found by rememberSaveable { mutableStateOf<String?>(null) }
    var seen by remember { mutableStateOf<String?>(null) }
    var card by remember { mutableStateOf<Bitmap?>(null) }
    val ask = rememberAsk(CAMERA, "Without the camera it stays a swipe") { allowed = true }
    fun keep(code: String) = shell.graph.settings.update { it.copy(stopCode = code) }
    fun make() {
        // The same one every time, so a page that is on the fridge already goes on working.
        val code = shell.settings.stopCode?.takeIf { it.startsWith(OWN) } ?: (OWN + List(8) { LETTERS[SecureRandom().nextInt(LETTERS.length)] }.joinToString(""))
        shell.tick()
        keep(code)
        card = codeCard(context, code)
    }
    Hero(
        bar = { BackBar("Your code", close = true) },
        foot = {
            val now = found
            when {
                now != null -> Caption("This one?", "“${if (now.length > 40) now.take(38) + "…" else now}”\nThen only this one ends the alarm.")
                !allowed || failed -> Caption("Any code will do", if (failed) "The camera does not open. You can still make one to print." else "It takes the camera to scan it. Nothing is kept but the text in it.")
                else -> Caption("Point it at a code", "One on your coffee, a book or the fridge. Best where you have to get up for it.")
            }
        },
        button = {
            when {
                found != null -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    SoftPill("Another one", Modifier.weight(1f), height = 58.dp) { shell.tick(); found = null; seen = null }
                    Pill("Use this one", Modifier.weight(1f)) { shell.tick(); keep(found!!); shell.nav.back(); shell.say("Now only that code ends it") }
                }
                !allowed && !failed -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    Pill("Allow the camera", Modifier.fillMaxWidth(), Icons.Camera, onClick = ask)
                    SoftPill("Make one to print", Modifier.fillMaxWidth(), Icons.Code2D, onClick = ::make)
                }
                else -> SoftPill("Make one to print", Modifier.fillMaxWidth(), Icons.Code2D, height = 58.dp, onClick = ::make)
            }
        },
    ) { room ->
        val r = min(min(room.width, 480f) * .37f, room.height * .45f)
        Box(Modifier.middleAt(room.x, room.y)) {
            if (found != null) Passed(r, Icons.Code2D)
            else Porthole(r) {
                if (allowed && !failed) Viewfinder(
                    Modifier.fillMaxSize(),
                    // The same text twice in a row, because one look can be a wrong one.
                    onCode = { text -> if (text == seen && found == null) { found = text; shell.haptics.play(Feeling.LAND) } else seen = text },
                    onFail = { failed = true },
                ) else Icon(Icons.Code2D, size = (r * .5f).dp, color = look.slabInk2)
            }
        }
    }
    card?.let { SharePicture(it, "Your code", "code") { card = null; shell.nav.back() } }
}

private const val OWN = "RESOLVE-"
private const val LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

/** A light page, because it is going to be printed. */
private fun codeCard(context: Context, code: String): Bitmap = Poster(context, 1080, 1350).run {
    val ink = 0xFF151317.toInt()
    canvas.drawColor(android.graphics.Color.WHITE)
    canvas.drawBitmap(Codes.write(code, 720, ink, android.graphics.Color.WHITE), 180f, 170f, null)
    centred("Scan me to end the alarm", 1040f, 58f, 560, ink, track = -.015f)
    centred("Put me where you have to get up for me.", 1112f, 36f, 430, 0xFF5E5862.toInt())
    centred("RESOLVE", 1250f, 34f, 620, 0xFF8B8590.toInt(), track = .14f)
    picture
}
