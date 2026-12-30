package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Settings
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.SettingRow
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Switch
import com.novapixelstudios.resolve.design.glassBall
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Say
import kotlin.math.min

/** The light a page asks for, for as long as it is there. */
@Stable
class Lamp(first: Light) {
    var light: Light by mutableStateOf(first)
}

/** Gives this page the light of [quarter]. Not when someone chose one light for the whole year. */
@Composable
fun InLightOf(quarter: Quarter) {
    val shell = LocalShell.current
    val settings by shell.graph.settings.flow.live(shell.settings)
    if (settings.light != null) return
    val light = Light.of(quarter.number)
    val lamp = remember { Lamp(light) }
    SideEffect { lamp.light = light }
    DisposableEffect(lamp) {
        shell.lamps += lamp
        onDispose { shell.lamps -= lamp }
    }
}

private fun monthsOf(q: Quarter): String = "${Say.month(q.start.month)} to ${Say.month(q.end.month)}"

/** Every quarter has a light of its own. It can change by itself, or stay the one that was picked. */
@Composable
fun QuarterLightPage() {
    val shell = LocalShell.current
    val settings by shell.graph.settings.flow.live(shell.settings)
    val now = Quarter.of(shell.today)
    val on = Quarter(now.year, settings.lightOn(shell.today))
    val auto = settings.light == null
    fun change(to: (Settings) -> Settings) {
        shell.tick()
        shell.graph.settings.update(to)
        // Widgets and the timer in the notifications have the same light.
        shell.later { shell.store.changed() }
    }
    Hero(
        bar = { BackBar("Light") },
        gap = 20.dp,
        foot = {
            Caption(Light.of(on.number).title, monthsOf(on))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
                for (q in 1..4) Ball(Light.of(q), q == on.number, Modifier.weight(1f)) {
                    if (q != on.number) change { it.copy(light = q.takeIf { q != now.number }) }
                }
            }
            Card(radius = 30.dp, padding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) {
                SettingRow(Icons.Repeat, "Change with the quarter", sub = "A new light in January, April, July and October", end = { Switch(auto) }) {
                    change { it.copy(light = if (auto) on.number else null) }
                }
            }
        },
        button = { Pill("See it on Today", Modifier.fillMaxWidth()) { shell.nav.start(Route.Today) } },
        onTop = { room -> GlassNumber(on.name, Modifier.middleAt(room.x, room.y).clearAndSetSemantics { }, size = (glassOf(room) * .50f).toInt().coerceIn(28, 56)) },
    ) { room ->
        LaunchedEffect(room) { shell.glass.come(room.y, glassOf(room), aura = 1f, x = room.x, sweep = true) }
        // A new light runs around the ring once.
        var before by remember { mutableStateOf(on.number) }
        LaunchedEffect(on.number) {
            if (before == on.number) return@LaunchedEffect
            before = on.number
            shell.glass.shake(.045f)
            shell.glass.set(Part.ARC, 0f)
            shell.glass.ease(Part.ARC, 1f, 4f)
        }
    }
}

private fun glassOf(room: Room): Float = min(min(room.width, 480f) * .28f, room.height * .40f)

@Composable
private fun Ball(light: Light, on: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val look = LocalLook.current
    val calm = LocalCalm.current
    val k by animateFloatAsState(if (on) 1f else 0f, if (calm) androidx.compose.animation.core.snap() else spring(dampingRatio = .7f, stiffness = 260f), label = "ball")
    Column(modifier.press(light.title, Role.RadioButton, state = if (on) "On" else "Off", onClick = onPick), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Spacer(Modifier.fillMaxWidth().height(76.dp).drawBehind { glassBall(size.width / density / 2, 38f, 24 + 7 * k, light, 1f, .75f + .25f * k, 1f, look.dark, aura = k) })
        Small(light.title, color = if (on) look.ink else look.ink2)
    }
}
