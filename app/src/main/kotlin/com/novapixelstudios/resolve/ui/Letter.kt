package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.YearNote
import java.time.LocalDate
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A letter to the last day of a year. The glass keeps it shut until then. */
@Composable
fun LetterPage(year: Int) {
    val shell = LocalShell.current
    val note by remember(year) { shell.store.year(year) }.live(null)
    val n = note ?: return
    var sealing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    when {
        n.opensToday(shell.today) && !sealing -> OpenLetter(n)
        n.sealed || sealing -> Sealed(n, sealing)
        else -> Writing(n) { text ->
            // Said first, because the page changes the moment the letter is written down.
            sealing = true
            scope.launch {
                if (!shell.did { shell.store.writeLetter(year, text, seal = true) }) { sealing = false; shell.glass.pullDone(); shell.glass.waitBelow() }
            }
        }
    }
}

@Composable
private fun Paper(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().surface(RoundedCornerShape(30.dp)).heightIn(min = 230.dp).padding(horizontal = 20.dp, vertical = 22.dp)) { content() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Writing(note: YearNote, onSeal: (String) -> Unit) {
    val shell = LocalShell.current
    var text by remember { mutableStateOf(note.letter) }
    val now by rememberUpdatedState(text)
    var over by remember { mutableStateOf(false) }
    val typing = WindowInsets.isImeVisible
    // What is written is kept without a button, a moment after the last letter and when the page is left.
    LaunchedEffect(text) { if (text != note.letter) { delay(900); shell.did { shell.store.writeLetter(note.year, text) } } }
    DisposableEffect(Unit) { onDispose { if (!over && now != note.letter) shell.act { shell.store.writeLetter(note.year, now) } } }
    LaunchedEffect(typing) { if (typing) shell.glass.hide() else shell.glass.waitBelow() }

    Page(gap = 14.dp, clear = if (typing) 0.dp else 150.dp) {
        BackBar("Letter to December")
        Paper {
            Line(
                text, "By now the race is run. If something did not happen, say why in one line, and rest a week before you start again.", style = type(19, 400, 1.5f), lines = 40,
                label = "Your letter", action = ImeAction.Default,
            ) { text = it }
        }
        Small("Opens on ${Say.date(note.opensOn)} ${note.year}, and not before.", Modifier.fillMaxWidth(), size = 15, align = TextAlign.Center)
        if (!typing) androidx.compose.foundation.layout.Spacer(Modifier.heightIn(min = 180.dp))
    }
    OverGlass {
        if (!typing) Dome(
            if (text.isBlank()) "Write first, then seal it" else "Swipe up to seal it", shell.glass, shell.haptics, enabled = text.isNotBlank(),
            onTap = { shell.say(if (text.isBlank()) "There is nothing in it yet" else "Pull it up to seal it") },
        ) { over = true; onSeal(text) }
    }
}

@Composable
private fun Sealed(note: YearNote, now: Boolean) {
    val shell = LocalShell.current
    val calm = LocalCalm.current
    val signed by remember { shell.store.year(note.year) }.live(note)
    Hero(
        bar = { BackBar("Letter to December") },
        foot = {
            Column(Modifier.arrive(true, if (now) 1100 else 0), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                Caption("Sealed until\n${Say.date(note.opensOn)} ${note.year}", "Nobody opens it early. You included.")
                if (signed.signed) Pill("Done", Modifier.fillMaxWidth()) { shell.nav.back() }
                else Pill("Now sign the year", Modifier.fillMaxWidth()) { shell.nav.swap(Route.YearGoals(note.year)) }
            }
        },
        onTop = { room -> Icon(Icons.Lock, Modifier.middleAt(room.x, room.y).arrive(true, if (now) 900 else 200), size = 32.dp) },
    ) { room ->
        LaunchedEffect(room) {
            val glass = shell.glass
            val r = min(min(room.width, 480f) * .22f, room.height * .42f).coerceAtMost(92f)
            if (now) {
                glass.pullDone()
                glass.become(room.y, r, arc = 0f, glow = 1f, haze = .55f, aura = 1f, x = room.x)
                glass.closeRing(900)
                delay(if (calm) 1 else 850)
                glass.shake(.06f)
                shell.haptics.play(Feeling.LAND)
                glass.ease(Part.GLOW, .35f, 2f)
            } else {
                glass.come(room.y, r, glow = .35f, haze = .55f, x = room.x)
            }
        }
    }
}

@Composable
private fun OpenLetter(note: YearNote) {
    val shell = LocalShell.current
    LaunchedEffect(Unit) { shell.glass.hide() }
    Page(gap = 18.dp) {
        BackBar("Your letter")
        Headline("From you,", "for today")
        Paper { Txt(note.letter, type(19, 400, 1.5f)) }
        note.sealedAt?.let { Small("Sealed on ${shell.graph.now.localAt(it).toLocalDate().let { d: LocalDate -> "${Say.date(d)} ${d.year}" }}.", Modifier.fillMaxWidth(), size = 15, align = TextAlign.Center) }
    }
}
