package com.novapixelstudios.resolve.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.alarm.Check
import com.novapixelstudios.resolve.alarm.Say as AlarmSay
import com.novapixelstudios.resolve.alarm.Switch
import com.novapixelstudios.resolve.data.RingRow
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Stage
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class About(val icon: ImageVector, val name: String, val good: String, val bad: String)

private fun about(switch: Switch): About = when (switch) {
    Switch.BATTERY -> About(Icons.Battery, "Battery saver", "Leaves RESOLVE alone", "Can stop RESOLVE at night")
    Switch.AUTO_START -> About(Icons.Zap, "Auto start", "You said it is on", "This phone closes apps that are not on its list")
    Switch.EXACT -> About(Icons.AlarmClock, "Exact alarms", "Rings on the minute", "Alarms can come late")
    Switch.NOTIFICATIONS -> About(Icons.BellRing, "Notifications", "All calls allowed", "Calls can not be shown")
    Switch.FULL_SCREEN -> About(Icons.Phone, "Full-screen alarm", "Shows over the lock screen", "Only a small banner would show")
    Switch.VOLUME -> About(Icons.SoundOn, "Alarm volume", "Loud enough", "Too quiet to wake you")
    Switch.DO_NOT_DISTURB -> About(Icons.Moon, "Do not disturb", "Musts get through", "Blocks every sound right now")
}

/** Opens the first page that this phone has. Makers move their own, so each one is only a try. */
private fun Context.openFirst(pages: List<Intent>) {
    for (page in pages) try {
        startActivity(page)
        return
    } catch (_: Exception) {
        // Not on this phone, or not open to other apps. The next one is more general.
    }
}

/** Every phone setting that can silence an alarm, with the button that fixes it, and a real test. */
@Composable
fun AlarmCheckPage(first: Boolean) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val context = LocalContext.current
    val health = shell.graph.health
    var round by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { round++; onPauseOrDispose { } }
    val settings by shell.graph.settings.flow.live(shell.settings)
    val checks = remember(round, settings.autoStart) { health.checks(settings.autoStart).sortedBy { it.ok } }
    val bad = checks.count { !it.ok }
    var opened by rememberSaveable { mutableStateOf(emptySet<Switch>()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> round++; if (!ok) context.openFirst(health.pages(Switch.NOTIFICATIONS)) }

    fun fix(switch: Switch) {
        when {
            switch == Switch.VOLUME -> { health.raiseVolume(); round++ }
            switch == Switch.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> { opened = opened + switch; context.openFirst(health.pages(switch)) }
        }
    }

    fun leave() {
        if (first) { shell.nav.start(Route.Today); shell.guide.tour() } else shell.nav.back()
    }
    Page(gap = 18.dp, foot = if (!first) null else ({ Pill(if (bad == 0) "Go to my day" else "Later", Modifier.fillMaxWidth(), onClick = ::leave) })) {
        BackBar("Alarm check", onBack = ::leave) { if (!first) RoundButton(Icons.Checks, "Alarm log", iconSize = 20.dp) { shell.nav.go(Route.AlarmLog) } }
        when (bad) {
            0 -> Headline("Every setting", "lets alarms through")
            1 -> Headline("One setting can", "silence your alarms")
            else -> Headline("${Say.count(bad)} settings can", "silence your alarms")
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            checks.forEach { check ->
                // Someone who comes back without having found it gets told what to look for.
                val help: (@Composable () -> Unit)? = if (check.ok || check.switch !in opened) null else when (check.switch) {
                    Switch.AUTO_START -> ({
                        Small("Switch RESOLVE on in the list, or look for Auto start on its own page, and for Background launch under Other permissions. The app can’t check it, so say it here.", size = 15)
                        SoftPill("It is on", Modifier.fillMaxWidth(), Icons.Check) { shell.graph.settings.update { it.copy(autoStart = true) }; shell.tick() }
                    })
                    Switch.BATTERY -> ({
                        Small(
                            // Newer phones hide the choice behind the words next to a switch.
                            if (Build.VERSION.SDK_INT >= 35) "Choose RESOLVE in the list. Tap the words Allow background usage, not the switch, and then Unrestricted."
                            else "Choose RESOLVE in the list, then Unrestricted or Don’t optimise. If it is not there, switch the list to All apps.",
                            size = 15,
                        )
                    })
                    else -> null
                }
                CheckRow(check, onFix = { fix(check.switch) }, extra = help)
            }
        }
        TryIt(shell)
    }
}

@Composable
private fun CheckRow(check: Check, onFix: () -> Unit, extra: (@Composable () -> Unit)?) {
    val look = LocalLook.current
    val about = about(check.switch)
    Column(Modifier.fillMaxWidth().surface(RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(if (check.ok) look.limeWash else look.emberWash), Alignment.Center) { Icon(about.icon, size = 20.dp, color = if (check.ok) look.limeInk else look.emberInk) }
            Column(Modifier.weight(1f)) { Txt(about.name, Type.title); Small(if (check.ok) about.good else about.bad) }
            if (check.ok) Icon(Icons.Check, size = 20.dp, color = look.limeInk, label = "On")
            else Box(Modifier.press("Fix ${about.name.lowercase()}", onClick = onFix).heightIn(min = 44.dp).clip(CircleShape).background(look.solid).padding(horizontal = 18.dp), Alignment.Center) { Txt("Fix", type(15, 560), color = look.onSolid) }
        }
        extra?.invoke()
    }
}

/** One real alarm over the lock screen. Nothing else shows as plainly whether this phone can be trusted. */
@Composable
private fun TryIt(shell: Shell) {
    val rings by remember { shell.store.rings(40) }.live(emptyList())
    var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(left) { if (left > 0) { delay(1000); left-- } }
    val last = rings.firstOrNull { it.stage == Stage.TEST.name && it.loud }
    Card(radius = 30.dp, padding = PaddingValues(horizontal = 18.dp, vertical = 20.dp), gap = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt("Try it for real", type(20, 560, 1.2f, -.01f))
            Small(
                if (left > 0) "Lock the phone now. It rings in $left second${if (left == 1) "" else "s"}."
                else if (last != null) "The last test rang ${late(last).lowercase()}."
                else "Lock the phone. It rings in ten seconds.",
                size = 15,
            )
        }
        Pill("Ring a test", Modifier.fillMaxWidth(), height = 54.dp, enabled = left == 0) { shell.graph.alarms.test(TEST); left = TEST.toInt() }
    }
}

private const val TEST = 10L

/** "On time", "12 seconds late", "4 min late". */
private fun late(row: RingRow): String {
    val s = (row.rang - row.due) / 1000
    return when {
        s <= 2 -> "On time"
        s < 90 -> "$s seconds late"
        else -> "${Say.minutes(((s + 30) / 60).toInt())} late"
    }
}

/** When each alarm was due and when it rang, and a test for the whole night. */
@Composable
fun AlarmLogPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val context = LocalContext.current
    val rings by remember { shell.store.rings() }.live(null)
    val list = rings ?: return
    val now = shell.graph.now
    val slow = list.filter { it.rang - it.due > 60_000 }
    val worst = list.maxByOrNull { it.rang - it.due }
    var round by remember { mutableIntStateOf(0) }
    val night = remember(round, shell.now) { shell.graph.alarms.nightTests() }

    Page(gap = 18.dp) {
        BackBar("Alarm log") {
            if (list.isNotEmpty()) RoundButton(Icons.Share, "Share the log", iconSize = 20.dp) {
                shell.act { withContext(Dispatchers.IO) { shareLog(context, shell, list) } }
            }
        }
        when {
            list.isEmpty() -> Headline("Nothing rang yet.", "It will be listed here.")
            slow.isEmpty() -> Headline("${list.size} alarm${if (list.size == 1) "" else "s"},", "all within a minute")
            else -> Headline("${Say.things(slow.size, "alarm")} came late.", "The worst: ${late(worst!!).lowercase()}.")
        }
        Card(radius = 30.dp, padding = PaddingValues(horizontal = 18.dp, vertical = 20.dp), gap = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Txt("Test a whole night", type(20, 560, 1.2f, -.01f))
                Small(
                    if (night.isEmpty()) "Twenty silent alarms until you wake up. In the morning this page shows how late the phone was. Leave it on your table, not on the charger."
                    else "${Say.things(night.size, "silent alarm")} left. The last one is at ${Say.time(night.last().toLocalTime())}.",
                    size = 15,
                )
            }
            if (night.isEmpty()) Pill("Start the test", Modifier.fillMaxWidth(), height = 54.dp) { shell.act { shell.graph.alarms.testNight(); round++; shell.tick(); shell.say("The test runs until you wake up") } }
            else SoftPill("Stop the test", Modifier.fillMaxWidth(), height = 54.dp) { shell.act { shell.graph.alarms.cancelNight(); round++; shell.tick() } }
        }
        list.groupBy { now.localAt(it.due).toLocalDate() }.forEach { (date, rows) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(dayName(date, shell.today), Modifier.padding(top = 4.dp))
                Card(radius = 30.dp, padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                            Txt(Say.time(now.localAt(row.due).toLocalTime()), Type.figure, color = look.ink2)
                            Column(Modifier.weight(1f)) {
                                val stage = Stage.entries.firstOrNull { it.name == row.stage }?.let(AlarmSay::stage) ?: row.stage
                                Txt(if (row.itemId == null) stage else row.title, Type.title, lines = 1)
                                Small(listOfNotNull(if (row.itemId == null) null else stage, row.answer?.let { a -> "$a at ${Say.time(now.localAt(row.answeredAt!!).toLocalTime())}" }).joinToString(". ").ifEmpty { if (row.loud) "Rang" else "Silent" }, lines = 2)
                            }
                            Small(late(row), color = if (row.rang - row.due > 60_000) look.emberInk else look.ink2)
                        }
                    }
                }
            }
        }
    }
}

private fun dayName(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> Say.longDate(date)
}

/** A plain table, so anyone can check how this phone behaves. Titles stay out of it. */
private fun shareLog(context: Context, shell: Shell, rows: List<RingRow>) {
    val now = shell.graph.now
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "resolve-alarms.csv")
    file.printWriter().use { out ->
        out.println("# ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        out.println("stage,due,rang,seconds_late,answer,answered")
        rows.forEach { r -> out.println(listOf(r.stage, now.localAt(r.due), now.localAt(r.rang), (r.rang - r.due) / 1000, r.answer.orEmpty(), r.answeredAt?.let(now::localAt) ?: "").joinToString(",")) }
    }
    QuarterCard.send(context, file, "text/csv")
}
