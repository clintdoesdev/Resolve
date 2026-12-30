package com.novapixelstudios.resolve.ui

import android.database.SQLException
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novapixelstudios.resolve.Graph
import com.novapixelstudios.resolve.Nav
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.data.Settings
import com.novapixelstudios.resolve.data.Store
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Haptics
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.design.Notice
import com.novapixelstudios.resolve.design.SoundKit
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.planner.History
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.RuleBroken
import com.novapixelstudios.resolve.planner.Step
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What every page can reach: the data, the glass, the sounds, the way around, and a place to say something short. */
@Stable
class Shell(val graph: Graph, val nav: Nav, val glass: LensDriver, private val scope: CoroutineScope) {
    val store: Store get() = graph.store
    val sound: SoundKit get() = graph.sound
    val haptics: Haptics get() = graph.haptics
    val settings: Settings get() = graph.settings.now
    val guide = Guide(this)

    /** The time, to the minute. Everything that says "late" or "left" follows it. */
    var now: LocalDateTime by mutableStateOf(graph.now.local())
        internal set
    val today: LocalDate get() = now.toLocalDate()

    /** Every target, loaded once and shared, because half of the pages name a goal. */
    var aims: List<Aim> by mutableStateOf(emptyList())
        internal set

    /** How every day went so far. The chain, the record and the year all read from it. */
    var history: History by mutableStateOf(History.empty(graph.now.today()))
        internal set

    /** The lights that pages ask for while they show another quarter. The last page wins, also while the one before it leaves. */
    internal val lamps = mutableStateListOf<Lamp>()

    /** What the page on top draws over the glass. */
    internal val over = mutableStateListOf<Over>()

    var notice: Notice? by mutableStateOf(null)
        internal set

    /** The picks for a day that is not signed yet, shared by the two pages that change them. */
    internal val drafts = mutableStateMapOf<LocalDate, DraftModel>()

    /** The page the glass took away. The next one is there already, so this one does not show itself again to leave. */
    internal var swept: Route? by mutableStateOf(null)

    /** True while the signing plays out, so nothing else moves the glass. */
    var signing: Boolean by mutableStateOf(false)
        internal set

    /** True while a finished timer closes its ring. */
    var finishing: Boolean by mutableStateOf(false)
        internal set

    /** How far the welcome has come, and where on the screen its name is, in dp. */
    var hello: Hello by mutableStateOf(Hello.WAITS)
        internal set
    internal var nameAt = 0f

    /** The day the calendar opens on. */
    internal var calendarDay: LocalDate? = null

    /** Where the timer's glass should come from, when it grows out of something on the page before. */
    internal var from: Triple<Float, Float, Float>? = null

    /** What a choice or a step of a slider feels like. Nothing on a page makes a sound for being touched. */
    fun tick() = haptics.play(Feeling.TICK)

    fun say(text: String, action: String? = null, onAction: () -> Unit = {}) { notice = Notice(text, action, onAction) }

    /** Does something to the data. A broken rule is not an error: it is said in the app's own words. */
    fun act(block: suspend () -> Unit) = scope.launch { did(block) }

    /** The same, for when more follows. False when it was not done, and by then it has been said why. */
    suspend fun did(block: suspend () -> Unit): Boolean {
        try {
            block()
            return true
        } catch (e: RuleBroken) {
            say(e.message ?: "That does not work")
        } catch (e: SQLException) {
            Log.w("RESOLVE", "Not saved", e)
            say("That was not saved. The phone may be full")
        }
        return false
    }

    fun later(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)

    /** Sets the musts in the phone's own Clock app as well, when that is switched on. Set by the activity. */
    var copyMusts: (List<Item>) -> Unit = {}

    fun aimOf(stepId: Long?): Aim? = if (stepId == null) null else aims.firstOrNull { aim -> aim.steps.any { it.id == stepId } }
    fun aimOf(item: Item): Aim? = aimOf(item.stepId)
    fun stepOf(item: Item): Step? = aimOf(item)?.steps?.firstOrNull { it.id == item.stepId }
}

val LocalShell = staticCompositionLocalOf<Shell> { error("No shell around this page") }

/** The latest value of a flow, for as long as the page can be seen. */
@Composable
fun <T> Flow<T>.live(first: T): State<T> = collectAsStateWithLifecycle(first, context = Dispatchers.Main.immediate)

/**
 * Takes in what a flow brings, always on the main thread, where the pages are put together. A page that is just being put
 * together can miss a change that is made on another thread.
 */
suspend fun <T> Flow<T>.follow(take: suspend (T) -> Unit) = withContext(Dispatchers.Main.immediate) { collect { take(it) } }
