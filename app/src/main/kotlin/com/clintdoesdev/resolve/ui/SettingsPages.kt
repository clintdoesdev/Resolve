package com.clintdoesdev.resolve.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.clintdoesdev.resolve.BuildConfig
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.data.Backups
import com.clintdoesdev.resolve.data.BadBackup
import com.clintdoesdev.resolve.data.Theme
import com.clintdoesdev.resolve.design.Card
import com.clintdoesdev.resolve.design.Choices
import com.clintdoesdev.resolve.design.Feeling
import com.clintdoesdev.resolve.design.Field
import com.clintdoesdev.resolve.design.Headline
import com.clintdoesdev.resolve.design.Icon
import com.clintdoesdev.resolve.design.Icons
import com.clintdoesdev.resolve.design.Label
import com.clintdoesdev.resolve.design.Light
import com.clintdoesdev.resolve.design.LocalCalm
import com.clintdoesdev.resolve.design.LocalLook
import com.clintdoesdev.resolve.design.Mark
import com.clintdoesdev.resolve.design.Pill
import com.clintdoesdev.resolve.design.SettingRow
import com.clintdoesdev.resolve.design.Sheet
import com.clintdoesdev.resolve.design.SlideBar
import com.clintdoesdev.resolve.design.Small
import com.clintdoesdev.resolve.design.SoftPill
import com.clintdoesdev.resolve.design.Sound
import com.clintdoesdev.resolve.design.Switch
import com.clintdoesdev.resolve.design.Txt
import com.clintdoesdev.resolve.design.canBend
import com.clintdoesdev.resolve.design.Type
import com.clintdoesdev.resolve.design.press
import com.clintdoesdev.resolve.design.type
import com.clintdoesdev.resolve.planner.Hours
import com.clintdoesdev.resolve.planner.Say
import java.time.DayOfWeek
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val SOURCE = "https://github.com/clintdoesdev/Resolve"

/** Who made this, and where to find him. */
const val MAKER = "ClintDoesDev"
const val PORTFOLIO = "https://clintdoesdev.site"
const val MAIL = "clintdoesdev@gmail.com"
const val ON_X = "https://x.com/clintdoesdev"

/** Changes a setting, and moves the alarms along with it. */
fun Shell.set(change: (com.clintdoesdev.resolve.data.Settings) -> com.clintdoesdev.resolve.data.Settings) {
    graph.settings.update(change)
    later { graph.alarms.sync() }
}

internal val listCard = PaddingValues(horizontal = 4.dp, vertical = 8.dp)

/** The shape of the day, the theme, and everything that is set once. */
@Composable
fun SettingsPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val s by shell.graph.settings.flow.live(shell.settings)
    val bad = remember(shell.now, s.autoStart) { shell.graph.health.checks(s.autoStart).count { !it.ok } }
    val go = { to: Route -> shell.nav.go(to) }
    var closing by remember { mutableStateOf(false) }

    Page(gap = 18.dp) {
        BackBar("Settings")
        Card(Modifier.press("Your day, ${Say.time(s.hours.wake)} to ${Say.time(s.hours.sleep)}") { go(Route.DayShape) }, radius = 30.dp, padding = PaddingValues(20.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                DayRing(s.hours, 84.dp, 7.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Txt("${Say.time(s.hours.wake)} to ${Say.time(s.hours.sleep)}", type(21, 560, 1.2f, -.01f))
                    Small("${Say.minutes(s.hours.awakeMinutes)} awake. Quiet at night.", size = 15)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Theme")
            Choices(listOf(Triple(Theme.DARK, "Dark", Icons.Moon), Triple(Theme.LIGHT, "Light", Icons.Sun), Triple(Theme.AUTO, "Auto", Icons.SunMoon)), s.theme) { t -> shell.tick(); shell.graph.settings.update { it.copy(theme = t) } }
        }
        Card(radius = 30.dp, padding = listCard) {
            val light = Light.of(s.lightOn(shell.today))
            SettingRow(Icons.Drop, "Light", light.title, sub = if (s.light == null) "Changes with the quarter" else null) { go(Route.QuarterLight) }
        }
        Card(radius = 30.dp, padding = listCard) {
            SettingRow(Icons.AlarmCheck, "Alarm check", if (bad == 0) "All good" else "$bad to fix", warn = bad > 0) { go(Route.AlarmCheck()) }
            SettingRow(Icons.SoundOn, "Sounds", if (s.sound) "On" else "Only alerts") { go(Route.Sounds) }
            SettingRow(Icons.Sunset, "Close the day", Say.time(s.hours.close)) { closing = true }
            SettingRow(Icons.Leaf, "Rest days", restSaid(s.hours.restDays)) { go(Route.DayShape) }
            SettingRow(Icons.LinkIcon, "Evening save", sub = "Half an hour before closing time, and only when a chain of days would end", end = { Switch(s.eveningSave) }) { shell.tick(); shell.set { it.copy(eveningSave = !it.eveningSave) } }
        }
        Card(radius = 30.dp, padding = listCard) {
            SettingRow(Icons.Coins, "The jar", if (s.jar.on) "On" else "Off", sub = "Money that a missed must costs you") { go(Route.Coins) }
        }
        Card(radius = 30.dp, padding = listCard) {
            WakeUp()
            if (canBend) SettingRow(Icons.Drop, "Simple glass", sub = "Easier for a slow phone. The glass is painted, and bends less", end = { Switch(s.plainGlass == true) }) {
                shell.tick()
                shell.graph.settings.update { it.copy(plainGlass = it.plainGlass != true) }
            }
        }
        Card(radius = 30.dp, padding = listCard) {
            SettingRow(Icons.Save, "Backup", if (s.backupFolder != null) "Every week" else if (s.lastBackup > 0) Say.shortDate(shell.graph.now.localAt(s.lastBackup).toLocalDate()) else "Off") { go(Route.BackupPage) }
            SettingRow(Icons.Checks, "Alarm log") { go(Route.AlarmLog) }
            SettingRow(Icons.Info, "Show the tips again") { shell.guide.replay() }
            SettingRow(Icons.User, "About", "By $MAKER") { go(Route.About) }
        }
    }
    if (closing) TimeSheet("When do you close the day?", s.hours.close, onClose = { closing = false }) { t -> closing = false; shell.set { it.copy(hours = it.hours.copy(close = t)) } }
}

/** The switch for the wake-up alarm. RESOLVE is the only alarm app its owner needs, so it is offered wherever that time is set. */
@Composable
fun WakeUp() {
    val shell = LocalShell.current
    val s by shell.graph.settings.flow.live(shell.settings)
    SettingRow(Icons.AlarmClock, "Wake-up alarm", sub = "Three rounds from ${Say.time(s.hours.wake)}. Not on rest days", end = { Switch(s.wakeAlarm) }) { shell.tick(); shell.set { it.copy(wakeAlarm = !it.wakeAlarm) } }
}

private fun restSaid(days: Set<DayOfWeek>): String = when (days.size) {
    0 -> "None"
    1 -> days.first().name.lowercase().replaceFirstChar { it.uppercase() }
    else -> days.sorted().joinToString(" ") { it.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() } }
}

/** The day as a ring of 24 hours, with midnight at the top. The lit part is when the app may make a sound. */
@Composable
fun DayRing(hours: Hours, size: Dp, width: Dp, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Canvas(modifier.size(size)) {
        val w = width.toPx()
        val box = Size(this.size.width - w, this.size.height - w)
        drawArc(look.track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
        val from = hours.wake.toSecondOfDay() / 86_400f * 360 - 90
        drawArc(look.ember, from, hours.awakeMinutes / 1440f * 360, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** When the day starts, closes and goes quiet, how much of it is free, and which days are for rest. */
@Composable
fun DayShapePage() {
    val shell = LocalShell.current
    val s by shell.graph.settings.flow.live(shell.settings)
    var sheet by remember { mutableStateOf<String?>(null) }
    Page(gap = 18.dp) {
        BackBar("Your day")
        Headline("${Say.minutes(s.hours.awakeMinutes)} awake,", "${Say.minutes(s.freeMinutes)} to plan")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(Icons.Sunrise, "Wake up", Modifier.fillMaxWidth(), Say.time(s.hours.wake), arrow = true) { sheet = "wake" }
            Field(Icons.Sunset, "Close the day", Modifier.fillMaxWidth(), Say.time(s.hours.close), arrow = true) { sheet = "close" }
            Field(Icons.Moon, "Go quiet", Modifier.fillMaxWidth(), Say.time(s.hours.sleep), arrow = true) { sheet = "sleep" }
            Card(radius = 30.dp, padding = listCard) { WakeUp() }
            Small("Between going quiet and waking up, nothing makes a sound.", Modifier.padding(horizontal = 4.dp), size = 15)
        }
        FreeHours(s.freeMinutes) { m -> shell.haptics.play(Feeling.TICK); shell.graph.settings.update { it.copy(freeMinutes = m) } }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Rest days, every week")
            WeekDays(s.hours.restDays) { d -> shell.tick(); shell.set { it.copy(hours = it.hours.copy(restDays = if (d in it.hours.restDays) it.hours.restDays - d else it.hours.restDays + d)) } }
            Small("Nothing rings on a rest day, and it never counts against you. One free day can be set in the calendar.", Modifier.padding(horizontal = 4.dp), size = 15)
        }
    }
    val close = { sheet = null }
    when (sheet) {
        "wake" -> TimeSheet("When do you wake up?", s.hours.wake, close) { t -> close(); shell.set { it.copy(hours = it.hours.copy(wake = t)) } }
        "close" -> TimeSheet("When do you close the day?", s.hours.close, close) { t -> close(); shell.set { it.copy(hours = it.hours.copy(close = t)) } }
        "sleep" -> TimeSheet("When does it go quiet?", s.hours.sleep, close) { t -> close(); shell.set { it.copy(hours = it.hours.copy(sleep = t)) } }
    }
}

@Composable
fun FreeHours(minutes: Int, onChange: (Int) -> Unit) = Column {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Label("Free time on a normal day")
        Txt(Say.minutes(minutes), type(17, 530), Modifier.padding(end = 4.dp))
    }
    SlideBar(minutes.coerceIn(60, 720), 60..720 step 30, "Free time on a normal day", say = Say::minutes, onChange = onChange)
    Small("Work, school and meals are not free time. The app won’t let you plan more than this without asking.", Modifier.padding(horizontal = 4.dp), size = 15)
}

private val groups = listOf(
    "Alerts, always on" to listOf(
        Triple(Sound.HEADS_UP, "Heads-up", "10 minutes before"), Triple(Sound.CALL, "First call", "At the time"), Triple(Sound.CALL_AGAIN, "Second call", "3 minutes late"),
        Triple(Sound.ALARM_RING, "Full alarm", "A must, 6 minutes late, until you act"), Triple(Sound.TIME_UP, "Time is up", "The planned time has passed"),
    ),
    "Moments" to listOf(Triple(Sound.DONE, "Done", "One item"), Triple(Sound.SIGN, "Day signed", "Once, in the morning"), Triple(Sound.DAY_RESOLVED, "Day resolved", "Once, when nothing is left open")),
)

/** The eight sounds of the app, and the switches for them. Taps, sliders and pages are silent on purpose. */
@Composable
fun SoundsPage() {
    val shell = LocalShell.current
    val s by shell.graph.settings.flow.live(shell.settings)
    var playing by remember { mutableStateOf<Sound?>(null) }
    LaunchedEffect(playing) { playing?.let { delay(it.ms.toLong()); playing = null } }
    Page(gap = 18.dp) {
        BackBar("Sounds")
        Headline("Quiet,", "until something is due")
        Card(radius = 30.dp, padding = listCard) {
            SettingRow(Icons.SoundOn, "Moments", sub = "Done, day signed and day resolved", end = { Switch(s.sound) }) { shell.graph.settings.update { it.copy(sound = !it.sound) }; shell.tick() }
            SettingRow(Icons.Vibrate, "Vibration", sub = "A light tick for choices and sliders", end = { Switch(s.vibrate) }) { shell.graph.settings.update { it.copy(vibrate = !it.vibrate) }; shell.tick() }
            SettingRow(Icons.Bell, "Plain alarm tone", sub = "A low beep in place of the piano, for heavy sleepers", end = { Switch(s.plainAlarm) }) { shell.graph.settings.update { it.copy(plainAlarm = !it.plainAlarm) }; shell.tick() }
        }
        groups.forEach { (name, sounds) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(name)
                Card(radius = 30.dp, padding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)) {
                    sounds.forEach { (sound, title, sub) -> SoundRow(title, sub, sound == playing) { shell.sound.preview(sound); playing = sound } }
                }
            }
        }
    }
}

@Composable
private fun SoundRow(title: String, sub: String, playing: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.press("Play $title", onClick = onClick).fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(look.card2), Alignment.Center) { Icon(Icons.Play, size = 18.dp) }
        Column(Modifier.weight(1f)) { Txt(title, Type.title); Small(sub) }
        if (playing) Wave()
    }
}

/** Four small bars that move while a sound plays. */
@Composable
private fun Wave() {
    val look = LocalLook.current
    val calm = LocalCalm.current
    var t by remember { mutableFloatStateOf(0f) }
    if (!calm) LaunchedEffect(Unit) { while (true) androidx.compose.runtime.withFrameNanos { t = it / 1e9f % 1000 } }
    Canvas(Modifier.width(26.dp).height(20.dp)) {
        for (i in 0..3) {
            val h = size.height * (.35f + .6f * kotlin.math.abs(sin(t * 7 + i * 1.3f)))
            val x = 3.dp.toPx() + i * 6.5.dp.toPx()
            drawLine(look.ember, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Everything in one file, where the user wants it. */
@Composable
fun BackupsPage() {
    val shell = LocalShell.current
    val context = LocalContext.current
    val s by shell.graph.settings.flow.live(shell.settings)
    var sure by remember { mutableStateOf<Uri?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backups.MIME)) { uri ->
        if (uri != null) shell.act {
            val ok = runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { shell.graph.backups.save(it) } } }.isSuccess
            if (ok) { shell.graph.settings.update { it.copy(lastBackup = shell.graph.now.ms()) }; shell.tick() }
            shell.say(if (ok) "Saved" else "That place can not be written to")
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { sure = it }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) shell.act {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Then the first backup below fails, and says so.
            }
            shell.graph.settings.update { it.copy(backupFolder = uri.toString()) }
            val ok = shell.graph.weekly.save()
            shell.tick()
            shell.say(if (ok) "Saved. The next one comes in a week" else "That folder can not be written to")
            if (!ok) shell.graph.settings.update { it.copy(backupFolder = null) }
        }
    }
    fun launch(block: () -> Unit) {
        try { block() } catch (_: ActivityNotFoundException) { shell.say("This phone has no file picker") }
    }

    Page(gap = 18.dp, foot = { Pill("Save a backup", Modifier.fillMaxWidth(), Icons.Save) { launch { save.launch(Backups.fileName(shell.today)) } } }) {
        BackBar("Backup")
        Headline("One file,", "yours to keep")
        Small("Your goals, days, proof and alarm log go into one normal zip file. Nothing is sent anywhere: RESOLVE has no internet access.", size = 16)
        Card(radius = 30.dp, padding = listCard) {
            SettingRow(Icons.Folder, "Every week", if (s.backupFolder == null) "Pick a folder" else "On", sub = s.backupFolder?.let { folderName(it) }) {
                if (s.backupFolder == null) launch { folder.launch(null) } else { shell.tick(); shell.graph.settings.update { it.copy(backupFolder = null) }; shell.say("Weekly backups are off") }
            }
            SettingRow(Icons.Restore, "Bring back a backup", sub = "Replaces everything in the app") { launch { open.launch(arrayOf(Backups.MIME, "application/octet-stream", "application/x-zip-compressed")) } }
        }
        Small(if (s.lastBackup > 0) "Last backup: ${Say.longDate(shell.graph.now.localAt(s.lastBackup).toLocalDate())}, ${Say.time(shell.graph.now.localAt(s.lastBackup).toLocalTime())}." else "No backup yet.", Modifier.padding(horizontal = 4.dp), size = 15)
    }
    sure?.let { uri ->
        Sheet({ sure = null }, "Replace everything?") {
            Small("What is in the app now will be gone. The file takes its place.", size = 16)
            Pill("Replace it", Modifier.fillMaxWidth()) {
                sure = null
                shell.act {
                    val says = try {
                        val back = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { shell.graph.backups.restore(it) } } ?: throw BadBackup("This file could not be read")
                        shell.drafts.clear()
                        shell.tick()
                        "${Say.things(back.items, "item")} and ${Say.things(back.goals, "goal").lowercase()} are back"
                    } catch (e: BadBackup) { e.message!! } catch (_: Exception) { "This file could not be read" }
                    shell.say(says)
                }
            }
            SoftPill("Keep what I have", Modifier.fillMaxWidth()) { shell.tick(); sure = null }
        }
    }
}

/** The last part of a picked folder's path: "primary:Documents/RESOLVE" becomes "Documents/RESOLVE". */
private fun folderName(uri: String): String = Uri.decode(uri.substringAfterLast('/')).substringAfter(':').ifEmpty { "Your storage" }

/** What this is, who made it and how to work with him, and whose work is in it. */
@Composable
fun AboutPage() {
    val shell = LocalShell.current
    val context = LocalContext.current
    val go = { url: String -> context.web(url) { shell.say("This phone has no browser") } }
    fun write() = try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$MAIL?subject=${Uri.encode("I saw RESOLVE and want to work with you")}".toUri()))
    } catch (_: ActivityNotFoundException) { shell.say("No mail app here. Write to $MAIL") }
    Page(gap = 18.dp, foot = { Pill("See my portfolio", Modifier.fillMaxWidth(), Icons.Globe) { go(PORTFOLIO) } }) {
        BackBar("About")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Mark(Modifier.size(64.dp))
            Column { Txt("RESOLVE", type(26, 560, 1.15f, -.01f)); Small("Version ${BuildConfig.VERSION_NAME}", size = 15) }
        }
        Txt("Plan the year. Finish the day.", type(20, 400))
        Small("No account, no ads and no internet access. Everything stays on this phone, also a photo or a recording. The code is open, so anyone can check that.", size = 16)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Made by $MAKER")
            Card(radius = 30.dp, padding = listCard) {
                Small("I’m Clinton, a full-stack developer. I designed and built RESOLVE, and I’m open for work.", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), size = 16)
                SettingRow(Icons.Mail, "Work with me", sub = MAIL) { write() }
                SettingRow(Icons.Message, "Message me on X", sub = "@clintdoesdev") { go(ON_X) }
            }
        }
        Card(radius = 30.dp, padding = listCard) {
            SettingRow(Icons.Code, "Source code", "GitHub") { go(SOURCE) }
            SettingRow(Icons.Alert, "An alarm did not ring?", "Report it") { go("$SOURCE/issues/new/choose") }
            SettingRow(Icons.Scale, "Licence", "GPL-3.0") { go("$SOURCE/blob/main/LICENSE") }
        }
        Small(
            "The sounds are recordings from the Versilian Community Sample Library (CC0), arranged for this app. " +
                "The typeface is Google Sans Flex (SIL Open Font License 1.1). The icons are from Lucide (ISC). ZXing (Apache 2.0) reads the codes that end an alarm.",
            Modifier.padding(horizontal = 4.dp), size = 15,
        )
    }
}

fun Context.web(url: String, onNone: () -> Unit) = try { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } catch (_: ActivityNotFoundException) { onNone() }
