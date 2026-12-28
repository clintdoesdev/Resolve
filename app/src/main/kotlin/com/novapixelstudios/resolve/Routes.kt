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
    @Serializable data class GoalForm(val target: Long? = null, val goal: Long? = null, val quarter: Int? = null) : Route
    @Serializable data class StepForm(val target: Long? = null, val step: Long? = null) : Route
    @Serializable data class Review(val target: Long) : Route
    @Serializable data object Week : Route
    @Serializable data object Record : Route

    // settings
    @Serializable data object Settings : Route
    @Serializable data object DayShape : Route
    @Serializable data class AlarmCheck(val first: Boolean = false) : Route
    @Serializable data object AlarmLog : Route
    @Serializable data object Sounds : Route
    @Serializable data object BackupPage : Route
    @Serializable data object About : Route

    companion object {
        val tabs = listOf(Today, Calendar, Goals, Insights)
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
