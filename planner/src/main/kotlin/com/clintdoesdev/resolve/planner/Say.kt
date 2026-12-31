package com.clintdoesdev.resolve.planner

import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** Small words the whole app shares, so "1 h 30 min" is written the same way on a widget and in an alarm. */
object Say {
    private val words = listOf("No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve")

    fun count(n: Int): String = words.getOrNull(n) ?: n.toString()

    /** "Six things", "One thing". */
    fun things(n: Int, one: String = "thing", many: String = "${one}s"): String = "${count(n)} ${if (n == 1) one else many}"

    /** The length of something, or null when none was set. */
    fun length(minutes: Int): String? = minutes.takeIf { it > 0 }?.let(::minutes)

    fun minutes(total: Int): String {
        val h = total / 60
        val m = total % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }

    /** "13 days", "1 day". */
    fun days(n: Int): String = if (n == 1) "1 day" else "${number(n.toDouble())} days"

    /** "4", "5.2", "1,200". */
    fun number(x: Double): String =
        if (abs(x - floor(x + 0.5)) < 0.005) String.format(Locale.UK, "%,d", floor(x + 0.5).toLong()) else String.format(Locale.UK, "%,.1f", x)

    /** "Four case studies", "36 runs". */
    fun amount(n: Double, unit: String): String = (if (n in 1.0..12.0 && n == floor(n)) count(n.toInt()) else number(n)) + " " + if (n == 1.0) one(unit) else unit

    /** "runs" to "run", "case studies" to "case study". Units are typed in the plural. */
    private fun one(unit: String): String = when {
        unit.endsWith("ies") -> unit.dropLast(3) + "y"
        unit.endsWith("s") && !unit.endsWith("ss") && unit.length > 3 -> unit.dropLast(1)
        else -> unit
    }

    /** "4 a week", or "one every 3 weeks" for slow ones. */
    fun perWeek(rate: Double): String =
        if (rate >= 0.95) "${number(rate)} a week" else floor(1 / rate + 0.5).toInt().let { if (it <= 1) "1 a week" else "one every $it weeks" }

    fun time(t: LocalTime): String = t.format(CLOCK)

    /** "Tuesday, 9 February", "Tue 9", "9 Feb", "Tuesday". */
    fun longDate(d: LocalDate): String = d.format(LONG)
    fun shortDay(d: LocalDate): String = d.format(SHORT_DAY)
    fun shortDate(d: LocalDate): String = d.format(SHORT)
    fun date(d: LocalDate): String = d.format(FULL)
    fun weekday(d: LocalDate): String = d.format(WEEKDAY)
    fun month(m: Month): String = m.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)

    /** "today", "tomorrow", a weekday inside a week, or the date. */
    fun near(d: LocalDate, today: LocalDate): String = when (d.toEpochDay() - today.toEpochDay()) {
        0L -> "today"
        1L -> "tomorrow"
        in 2..6 -> weekday(d)
        else -> if (d == SOMEDAY) "someday" else shortDate(d)
    }

    fun reason(r: Reason): String = when (r) {
        Reason.OUT_OF_TIME -> "Out of time"
        Reason.TOO_TIRED -> "Too tired"
        Reason.BLOCKED -> "Blocked"
        Reason.TOO_BIG -> "Too big"
        Reason.FORGOT -> "Forgot"
        Reason.NOT_NEEDED -> "Not needed"
        Reason.ROUGH_DAY -> "Rough day"
    }

    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val LONG = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.UK)
    private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE d", Locale.UK)
    private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val FULL = DateTimeFormatter.ofPattern("d MMMM", Locale.UK)
    private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.UK)
}
