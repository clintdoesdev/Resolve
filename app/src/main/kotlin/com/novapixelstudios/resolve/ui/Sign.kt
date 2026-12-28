package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Bar
import com.novapixelstudios.resolve.design.Chip
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.ItemRow
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.guide.spot
import com.novapixelstudios.resolve.planner.Problem
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.route
import kotlinx.coroutines.delay
import java.time.LocalDate

/** Turns the list into a promise: three musts, and the glass waiting under them. */
@Composable
fun SignPage(date: LocalDate) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val draft = shell.draft(date)
    var timeFor by remember { mutableStateOf<DraftLine?>(null) }
    val pick = { shell.sound.play(Sound.TAP); shell.nav.go(Route.Pick(date.route)) }

    LaunchedEffect(draft.signed) { if (draft.signed && !shell.signing) shell.nav.start(Route.Today) }
    Page(gap = 16.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            RoundButton(Icons.ChevronLeft, "Back", iconSize = 22.dp) { shell.sound.play(Sound.TAP); shell.nav.start(Route.Today) }
            Column(Modifier.weight(1f)) {
                Small(Say.longDate(date))
                Txt(if (date == shell.today) Say.time(shell.now.toLocalTime()) else "Tomorrow", Type.title)
            }
            RoundButton(Icons.Sliders, "Change the day", onClick = pick)
        }
        if (!draft.ready) return@Page
        val n = draft.picked.size
        val musts = draft.musts
        when {
            n == 0 -> Headline("Nothing here", "to sign yet")
            musts.isEmpty() -> Headline("${Say.things(n)} today,", "which ones matter?")
            else -> Headline("${Say.things(n)} today,", if (musts.size == n) "all of them musts" else "${Say.count(musts.size).lowercase()} that matter${if (musts.size == 1) "s" else ""}")
        }
        if (n == 0) {
            Small("Add what you want to do today, or pick from your goals.", size = 16)
            SoftPill("Add something", Modifier.fillMaxWidth(), Icons.Plus) { shell.sound.play(Sound.TAP); shell.nav.go(Route.Add(day = date.route)) }
            return@Page
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            musts.forEachIndexed { i, item ->
                val line = draft.lines.first { it.item === item }
                val passed = date == shell.today && item.start!! < shell.now.toLocalTime()
                ItemRow(
                    Say.time(item.start!!), item.title, shell.under(item, must = false) + if (passed) ", that time has passed" else "",
                    end = { Txt("${i + 1}", type(22, 350, 1.1f, figures = true), color = look.emberInk) },
                ) { shell.sound.play(Sound.TAP); timeFor = line }
            }
            if (musts.size < Rules.MUSTS && n > musts.size) SoftPill(if (musts.isEmpty()) "Pick your musts" else "Pick another must", Modifier.fillMaxWidth().padding(top = 2.dp), onClick = pick)
        }
        Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp)) {
            if (musts.size < n) Small((if (musts.isEmpty()) "" else "Also: ") + draft.others.joinToString(", ") { it.title.replaceFirstChar { c -> if (musts.isEmpty()) c.uppercaseChar() else c.lowercaseChar() } }, lines = 3)
            Bar(draft.minutes.toFloat() / draft.free.coerceAtLeast(1), if (draft.over > 0) look.ember else look.ink, Modifier.padding(vertical = 2.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Small("${Say.minutes(draft.minutes)} planned", figures = true)
                Small("${Say.minutes(draft.free)} free", figures = true)
            }
        }
        draft.problems.forEach { problem ->
            when (problem) {
                is Problem.TooMuch -> Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp)) {
                    Txt("${Say.minutes(problem.minutes)} more than you have.", Type.title, color = look.emberInk)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Cut something", false, onClick = pick)
                        Chip("Sign it anyway", draft.accepted) { shell.sound.tick(); draft.accepted = !draft.accepted }
                    }
                }
                is Problem.MustNeedsTime -> SoftPill("When do you start “${problem.item.title}”?", Modifier.fillMaxWidth()) { timeFor = draft.lines.first { it.item === problem.item } }
                else -> Unit
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(180.dp))
    }
    timeFor?.let { line -> TimeSheet("When do you start?", line.item.start, onClose = { timeFor = null }) { draft.setTime(line, it); timeFor = null } }
    FirstTime("sign", Guide.Signing, ready = draft.canSign)
}

@Composable
fun SignOnTop(date: LocalDate) {
    val shell = LocalShell.current
    val draft = shell.draft(date)
    if (shell.signing) return
    Dome(
        if (draft.canSign) "Swipe up to sign" else if (draft.over > 0) "Too much to sign" else "Nothing to sign yet", shell.glass, shell.sound, shell.haptics, Modifier.spot("dome"), enabled = draft.canSign,
        onTap = { shell.say("Pull it up to sign") },
    ) { shell.sign(draft) }
}

/** The day goes into the glass, the ring closes, and the list is locked. The ring lands with the chord. */
fun Shell.sign(draft: DraftModel) {
    if (signing) return
    signing = true
    later {
        try {
            sound.play(Sound.SIGN)
            val y = glass.height * .43f
            glass.riseTo(y, 104f, Light.EMBER)
            glass.feel(110f, 15f)
            glass.marbles.onTaken = { sound.tick(.5f, feel = false) }
            glass.marbles.gather(glass, draft.picked.size.coerceIn(3, 8), y)
            delay(240)
            glass.ease(Part.GLOW, 1f, 8f)
            glass.closeRing(Sound.SIGN.lands - 240)
            store.sign(draft.date, draft.picked, acceptTooMuch = draft.accepted)
            delay(Sound.SIGN.lands - 240L)
            glass.light(Light.LIME)
            glass.shake(.05f)
            haptics.play(com.novapixelstudios.resolve.design.Feeling.SIGN)
            delay(760)
            drafts.remove(draft.date)
            nav.start(Route.Today)
            copyMusts(draft.musts)
        } catch (e: com.novapixelstudios.resolve.planner.RuleBroken) {
            say(e.message ?: "That did not work")
            glass.waitBelow()
        } finally {
            glass.pullDone()
            glass.marbles.clear()
            signing = false
        }
    }
}

