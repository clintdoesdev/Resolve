package com.novapixelstudios.resolve.guide

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.ui.LocalShell
import com.novapixelstudios.resolve.ui.Shell
import kotlinx.coroutines.flow.first

/** One pop-up: the thing it points at, the page that thing is on, and what it says. */
data class Tip(val spot: String?, val title: String, val text: String, val page: Route? = null)

/**
 * The pop-ups that show a new user around.
 *
 * There are two kinds. The tour runs once after the first start and walks through the four tabs. The others wait until
 * something happens for the first time, such as signing a day, and say one thing. Both can be replayed from Settings.
 */
@Stable
class Guide(private val shell: Shell) {
    internal class Spot(val scroll: BringIntoViewRequester) {
        var at by mutableStateOf(Rect.Zero)
    }

    private val spots = mutableStateMapOf<String, Spot>()
    var tips: List<Tip> by mutableStateOf(emptyList())
        private set
    var at by mutableIntStateOf(0)
        private set
    private var name: String? = null

    val tip: Tip? get() = tips.getOrNull(at)
    val last: Boolean get() = at == tips.lastIndex

    /** Where the thing of this pop-up is on the screen, or null when it is not there. */
    val rect: Rect? get() = tip?.spot?.let { spots[it]?.at }?.takeIf { it.width > 0 && it.height > 0 }

    /** Shows a new user around. The ring only exists on a signed day, so it is introduced when there is one. */
    fun tour() {
        shell.later {
            val signed = shell.store.day(shell.today).first().signed
            show(TOUR, if (signed) Tour else Tour - Ring)
        }
    }

    /** Shows [tips] the first time [name] comes by, and never again. */
    fun once(name: String, vararg tips: Tip) {
        if (name in shell.settings.seen || this.tip != null) return
        show(name, tips.toList())
    }

    private fun show(name: String, tips: List<Tip>) {
        this.name = name
        this.tips = tips
        at = 0
        arrive()
    }

    fun next() {
        // The card fades out for a moment after the last one, and can still be touched.
        if (tip == null) return
        if (last) end() else { at++; arrive() }
    }

    fun back() {
        if (tip != null && at > 0) { at--; arrive() }
    }

    fun end() {
        val done = name
        if (done != null) shell.graph.settings.update { it.copy(seen = it.seen + done + (if (Ring in tips) setOf("ring") else emptySet())) }
        name = null
        val toured = done == TOUR
        tips = emptyList()
        at = 0
        if (toured) shell.nav.start(Route.Today)
    }

    /** Forgets what was shown, so every pop-up comes by again. */
    fun replay() {
        shell.graph.settings.update { it.copy(seen = it.seen.filter { name -> Moments.any(name::startsWith) }.toSet()) }
        shell.nav.start(Route.Today)
        tour()
    }

    private fun arrive() {
        val tip = tip ?: return
        val page = tip.page
        if (page != null && shell.nav.top != page) shell.nav.go(page)
    }

    internal suspend fun reveal() { tip?.spot?.let { spots[it] }?.scroll?.bringIntoView() }

    @Composable
    internal fun place(key: String): Spot {
        val spot = remember(key) { Spot(BringIntoViewRequester()) }
        DisposableEffect(key) {
            spots[key] = spot
            onDispose { if (spots[key] === spot) spots.remove(key) }
        }
        return spot
    }

    companion object {
        const val TOUR = "tour"

        /** These are remembered in the same place, but are not tips: a year that has begun, a quarter that was opened or planned. */
        private val Moments = listOf("light-", "turn-", "plan-")

        val Ring = Tip("ring", "One ring for the whole day", "It fills each time you finish, move or drop something. When it is whole, the day is resolved.", Route.Today)
        val Tour = listOf(
            Tip("now", "Your day starts here", "Each morning you pick what matters and sign it. After that, this card shows what is on now.", Route.Today),
            Ring,
            Tip("add", "Add anything here", "Type it the way you say it: “Call landlord tomorrow 10am 15 min”. The date, time and length fill themselves in.", Route.Today),
            Tip("tab-Calendar", "Every day in one place", "Look back, plan ahead, or mark a rest day.", Route.Calendar),
            Tip("tab-Goals", "Goals fill your days", "Give a goal a number for this quarter and a step to repeat. The step then shows up in your days by itself.", Route.Goals),
            Tip("tab-Insights", "What gets in the way", "Once you have a few days behind you, this shows why things move and how long they really take.", Route.Insights),
            Tip("bell", "Will your alarms ring?", "Some phones close apps at night. This checks yours and shows you what to fix.", Route.Today),
            Tip("you", "Make it yours", "Your hours, the theme, sounds and backup are behind this. You can replay these tips there too.", Route.Today),
        )
        val Signing = Tip("dome", "Pull the glass up to sign", "Signing locks the list. You can still add to it, but everything on it needs an answer by tonight.")
        val Picking = Tip("must", "Choose three musts", "Tap Must on the things that matter most. Only a must can ring until you answer it.")
        val Calling = Tip("now", "This one is due", "Start it, or let it call again. A must keeps coming back until it has an answer. “10 min” on the notification works twice.")
        val Timing = Tip("clock", "The ring is the time left", "It keeps counting on your lock screen, so you can leave the app.")
        val Answering = Tip("answers", "One answer for each thing", "Done, moved or dropped. Nothing is left hanging, and a move is never held against you.")
        val Sliding = Tip(null, "Slide to look back", "Every link is a day you closed. A rest day keeps the chain, and every seven days earn a spare link that holds it when you miss one.")
        val Weeks = Tip("weeks", "What a number costs", "Slide a number and see what it takes out of a week. Your steps change with it, and nothing counts until you sign.")
        val Parts = Tip("clock", "One thing after another", "The ring is the thing you are in now. The marks around it are all of them, and it goes on to the next one by itself.")
        val Hours = Tip(null, "Go around the day", "Slide along the marks. Each one is an hour, and it is longer the more of what you planned there got done.")
        val Near = Tip(null, "The nearer, the bigger", "Tap a small glass to bring it to the front. The work before it goes on days that have room.")
        val Pacing = Tip("ways", "Three honest ways out", "Do more, take longer or aim lower. Pick one and your plan changes with it.")
    }
}

/** Marks something a pop-up can point at. */
@Composable
fun Modifier.spot(key: String): Modifier {
    val spot = LocalShell.current.guide.place(key)
    return bringIntoViewRequester(spot.scroll).onGloballyPositioned { spot.at = it.boundsInRoot() }
}

/** Shows a pop-up the first time this page is seen, once the page has settled. */
@Composable
fun FirstTime(name: String, vararg tips: Tip, ready: Boolean = true) {
    val shell = LocalShell.current
    LaunchedEffect(name, ready) {
        if (!ready || name in shell.settings.seen) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        shell.guide.once(name, *tips)
    }
}
