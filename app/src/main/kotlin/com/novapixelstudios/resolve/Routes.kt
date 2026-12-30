package com.novapixelstudios.resolve

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.navigation3.runtime.NavKey
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Every page of the app. Days travel as days since 1970. */
@Serializable
sealed interface Route : NavKey {
    @Serializable data object Welcome : Route
    @Serializable data object SetUp : Route

    // the four tabs
    @Serializable data object Today : Route
    @Serializable data object Calendar : Route
    @Serializable data object Goals : Route
    @Serializable data object Insights : Route

    // the day
    @Serializable data class Sign(val day: Long) : Route
    @Serializable data class Pick(val day: Long) : Route
    @Serializable data class Focus(val item: Long) : Route
    @Serializable data class ProofOf(val item: Long) : Route

    /** One answer for one item, or for everything that is open on a day. */
    @Serializable data class Answer(val item: Long? = null, val day: Long? = null) : Route
    @Serializable data class Resolved(val day: Long) : Route
    @Serializable data object Rough : Route
    @Serializable data class Add(val item: Long? = null, val day: Long? = null, val text: String? = null) : Route

    // the year
    @Serializable data class GoalPage(val target: Long) : Route

    /** A new goal, a change to one, or with [goal] one more quarter for a goal that is there. */
    @Serializable data class GoalForm(val target: Long? = null, val goal: Long? = null, val quarter: Int? = null, val year: Int? = null) : Route
    @Serializable data class StepForm(val target: Long? = null, val step: Long? = null) : Route
    @Serializable data class Review(val target: Long) : Route
    @Serializable data object Week : Route
    @Serializable data object Record : Route

    // the chain
    @Serializable data object Streak : Route
    @Serializable data object Activity : Route
    @Serializable data object Spares : Route
    @Serializable data class Milestones(val days: Int? = null) : Route

    // the last day of a year, and the first ones of the next
    @Serializable data object Eve : Route
    @Serializable data object FirstLight : Route
    @Serializable data class YearBook(val year: Int) : Route
    @Serializable data class Letter(val year: Int) : Route
    @Serializable data class YearGoals(val year: Int) : Route

    /** The goals a year keeps, the ones that come along from the year before, and the ones it lets go. */
    @Serializable data class YearSign(val year: Int, val keep: List<Long>, val carry: List<Long>, val leave: List<Long>) : Route

    // a quarter
    /** The year as a wheel. With [opening] it turns into the quarter that has just begun. */
    @Serializable data class Turn(val opening: Boolean = false) : Route
    @Serializable data class CloseQuarter(val year: Int, val quarter: Int) : Route
    @Serializable data class PlanQuarter(val year: Int, val quarter: Int) : Route
    @Serializable data object QuarterLight : Route

    // the extras
    @Serializable data object BestHours : Route
    @Serializable data object Coins : Route
    @Serializable data class BigDays(val first: Long? = null) : Route
    @Serializable data class BigDayForm(val id: Long? = null) : Route

    /** Two minutes of something that keeps being moved. */
    @Serializable data class Two(val item: Long) : Route

    /** Why a goal matters, in the user's own voice. */
    @Serializable data class Voice(val goal: Long) : Route
    @Serializable data object StopCode : Route
    @Serializable data class TryStop(val stop: String) : Route

    // settings
    @Serializable data object Settings : Route
    @Serializable data object DayShape : Route
    @Serializable data class AlarmCheck(val first: Boolean = false) : Route
    @Serializable data object AlarmLog : Route
    @Serializable data object Sounds : Route
    @Serializable data object BackupPage : Route
    @Serializable data object About : Route

    /** These pages move the glass themselves. */
    val placesGlass: Boolean
        get() = when (this) {
            Welcome, is Focus, is Resolved, Streak, is Milestones, Eve, FirstLight, is YearBook, is Letter, is YearGoals, is YearSign, is Turn, QuarterLight, BestHours, Coins, is BigDays, is Two, is Voice, is TryStop -> true
            else -> false
        }

    /** The turn of a year happens at night, also for someone who uses the light theme. */
    val night: Boolean
        get() = when (this) {
            Eve, FirstLight, is YearBook, is Letter, is YearGoals, is YearSign -> true
            else -> false
        }

    companion object {
        /** Not made until someone asks for it. While the first page is being loaded, that page is not there yet. */
        val tabs: List<Route> by lazy { listOf(Today, Calendar, Goals, Insights) }
    }
}

/**
 * Where the user is, and how they got there. The first page is always a tab, or the welcome. Every change lands in one
 * piece, so nothing is ever drawn from a stack that is empty for a moment.
 */
@Stable
class Nav(first: List<Route>) {
    val stack = mutableStateListOf<Route>().apply { addAll(first) }
    val top: Route get() = stack.last()

    fun go(to: Route): Unit = Snapshot.withMutableSnapshot {
        when {
            to == top -> Unit
            to in Route.tabs -> start(to)
            else -> stack += to
        }
    }

    /** Opens [to] in place of the page that is there now. */
    fun swap(to: Route): Unit = Snapshot.withMutableSnapshot {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else if (to in Route.tabs) stack.clear()
        if (stack.lastOrNull() != to) stack += to
    }

    fun back(): Unit = Snapshot.withMutableSnapshot {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else if (top != Route.Today && top != Route.Welcome) start(Route.Today)
    }

    /** Starts over from these pages. */
    fun start(vararg pages: Route): Unit = Snapshot.withMutableSnapshot {
        stack.clear()
        stack += pages
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val pages = ListSerializer(Route.serializer())
        val Saver = Saver<Nav, String>(
            save = { json.encodeToString(pages, it.stack.toList()) },
            restore = { text -> runCatching { Nav(json.decodeFromString(pages, text)) }.getOrNull() },
        )
    }
}

@Composable
fun rememberNav(vararg first: Route): Nav = rememberSaveable(saver = Nav.Saver) { Nav(first.toList()) }

val LocalDate.route: Long get() = toEpochDay()
val Long.asDate: LocalDate get() = LocalDate.ofEpochDay(this)
