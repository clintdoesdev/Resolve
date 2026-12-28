package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** What the words of a line meant, so the screen can colour them. */
enum class MarkKind { WHEN, LENGTH, MUST }

data class Mark(val range: IntRange, val kind: MarkKind)

/** An item read out of one typed line. Everything the line did not say is null. */
data class Typed(
    val title: String,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val minutes: Int? = null,
    val every: Set<DayOfWeek> = emptySet(),
    val must: Boolean = false,
    val marks: List<Mark> = emptyList(),
)

/**
 * Reads lines like "Run 5 km tomorrow 6:30" or "Call landlord fri 10am 15 min".
 *
 * It runs on the phone and only knows a few patterns. Whatever it does not know stays in the title.
 */
class QuickAdd(private val today: LocalDate, private val wake: LocalTime = LocalTime.of(6, 0)) {

    fun read(line: String): Typed {
        var date: LocalDate? = null
        var time: LocalTime? = null
        var minutes: Int? = null
        var every = emptySet<DayOfWeek>()
        var must = false
        val marks = mutableListOf<Mark>()
        var rest = line

        // Takes the first match out of the line, and leaves blanks so every later range still points at the same letters.
        fun take(pattern: Regex, kind: MarkKind, use: (MatchResult) -> Boolean) {
            val found = pattern.findAll(rest).firstOrNull(use) ?: return
            marks += Mark(found.range, kind)
            rest = rest.replaceRange(found.range, " ".repeat(found.value.length))
        }

        take(EVERY, MarkKind.WHEN) { m ->
            every = when {
                m.value.contains("weekday", ignoreCase = true) -> WEEKDAYS
                m.groupValues[1].isBlank() -> DayOfWeek.entries.toSet()
                else -> DAY.findAll(m.groupValues[1]).map { dayOf(it.value) }.toSet()
            }
            every.isNotEmpty()
        }
        take(LENGTH_H, MarkKind.LENGTH) { m ->
            val hours = m.groupValues[1].replace(',', '.').toDouble()
            minutes = (hours * 60).toInt() + (m.groupValues[2].ifEmpty { "0" }).toInt()
            minutes in 1..LONGEST
        }
        if (minutes == null) take(LENGTH_WORDS, MarkKind.LENGTH) { m -> minutes = if (m.value.contains("half", true)) 30 else 60; true }
        if (minutes == null) take(LENGTH_M, MarkKind.LENGTH) { m -> minutes = m.groupValues[1].toInt(); minutes in 1..LONGEST }
        if (minutes !in 1..LONGEST) minutes = null

        take(CLOCK, MarkKind.WHEN) { m -> time = clock(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3]); time != null }
        if (time == null) take(HOUR, MarkKind.WHEN) { m -> time = clock(m.groupValues[1].toInt(), 0, m.groupValues[2]); time != null }
        if (time == null) take(AT_HOUR, MarkKind.WHEN) { m -> time = likely(m.groupValues[1].toInt()); time != null }
        if (time == null) take(NOON, MarkKind.WHEN) { time = LocalTime.NOON; true }

        if (every.isEmpty()) {
            take(NEAR, MarkKind.WHEN) { m ->
                val word = m.groupValues[1].lowercase()
                date = if (word == "today" || word == "tonight") today else today.plusDays(1)
                if (word == "tonight" && time == null) time = LocalTime.of(20, 0)
                true
            }
            if (date == null) take(IN_DAYS, MarkKind.WHEN) { m ->
                val n = m.groupValues[1].toLong()
                date = if (m.groupValues[2].startsWith("w", true)) today.plusWeeks(n) else today.plusDays(n)
                n in 1..366
            }
            if (date == null) take(DAY_MONTH, MarkKind.WHEN) { m -> date = dated(m.groupValues[1].toInt(), m.groupValues[2]); date != null }
            if (date == null) take(MONTH_DAY, MarkKind.WHEN) { m -> date = dated(m.groupValues[2].toInt(), m.groupValues[1]); date != null }
            if (date == null) take(WEEKDAY, MarkKind.WHEN) { m ->
                val next = today.with(TemporalAdjusters.next(dayOf(m.groupValues[2])))
                date = if (m.groupValues[1].isNotBlank() && next < today.plusDays(7) && next.dayOfWeek > today.dayOfWeek) next.plusWeeks(1) else next
                true
            }
        }
        take(MUST, MarkKind.MUST) { must = true; true }

        val title = rest.replace(Regex("\\s+"), " ").trim().let { t ->
            var s = t
            while (true) s = DANGLING.replace(s, "").also { if (it == s) return@let s }
            @Suppress("UNREACHABLE_CODE") s
        }.replaceFirstChar { it.uppercase() }
        return Typed(title, date, time, minutes, every, must, marks.sortedBy { it.range.first })
    }

    private fun clock(hour: Int, minute: Int, half: String): LocalTime? {
        val h = when {
            half.startsWith("p", true) && hour in 1..11 -> hour + 12
            half.startsWith("a", true) && hour == 12 -> 0
            else -> hour
        }
        return if (h in 0..23 && minute in 0..59) LocalTime.of(h, minute) else null
    }

    /** "at 7" is the morning if that is after waking up, "at 5" is the afternoon. */
    private fun likely(hour: Int): LocalTime? = when {
        hour !in 0..23 -> null
        hour in 1..11 && LocalTime.of(hour, 0) < wake -> LocalTime.of(hour + 12, 0)
        else -> LocalTime.of(hour, 0)
    }

    private fun dated(day: Int, month: String): LocalDate? {
        val m = Month.entries.first { it.name.startsWith(month.take(3), ignoreCase = true) }
        if (day !in 1..m.maxLength()) return null
        val date = runCatching { LocalDate.of(today.year, m, day) }.getOrNull() ?: return null
        return if (date < today) date.plusYears(1) else date
    }

    private fun dayOf(word: String) = DayOfWeek.entries.first { it.name.startsWith(word.trim().take(3), ignoreCase = true) }

    private companion object {
        const val LONGEST = 16 * 60
        const val DAYS = "mon(?:day)?|tue(?:s|sday)?|wed(?:nesday|s)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?"
        const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec|january|february|march|april|june|july|august|september|october|november|december"
        val WEEKDAYS = DayOfWeek.entries.take(5).toSet()

        fun words(pattern: String) = Regex("(?<![\\p{L}\\d])(?:$pattern)(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)

        val DAY = words(DAYS)
        val EVERY = words("every\\s*day|daily|weekdays|every\\s+weekday|every\\s+((?:(?:$DAYS)(?:\\s*,\\s*|\\s+and\\s+|\\s+)?)+)")
        val LENGTH_H = words("(?:for\\s+)?(\\d{1,2}(?:[.,]\\d)?)\\s*(?:hours?|hrs?|h)\\s*(?:(?:and\\s+)?(\\d{1,2})\\s*(?:minutes?|mins?|m)?)?")
        val LENGTH_M = words("(?:for\\s+)?(\\d{1,3})\\s*(?:minutes?|mins?)")
        val LENGTH_WORDS = words("(?:for\\s+)?(?:half\\s+an\\s+hour|an\\s+hour)")
        val CLOCK = words("(?:at\\s+|@\\s*)?([01]?\\d|2[0-3])[:.]([0-5]\\d)\\s*(am|pm)?")
        val HOUR = words("(?:at\\s+|@\\s*)?(1[0-2]|0?[1-9])\\s*(am|pm)")
        val AT_HOUR = words("(?:at\\s+|@\\s*)([01]?\\d|2[0-3])")
        val NOON = words("(?:at\\s+)?(?:noon|midday)")
        val NEAR = words("(today|tonight|tomorrow|tmrw)")
        val IN_DAYS = words("in\\s+(\\d{1,3})\\s+(days?|weeks?)")
        val DAY_MONTH = words("(?:on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+($MONTHS)")
        val MONTH_DAY = words("(?:on\\s+)?($MONTHS)\\s+(\\d{1,2})(?:st|nd|rd|th)?")
        val WEEKDAY = words("(?:on\\s+)?(next\\s+)?($DAYS)")
        val MUST = Regex("(?<![\\p{L}\\d])must(?![\\p{L}\\d])|!+", RegexOption.IGNORE_CASE)
        val DANGLING = Regex("(?:[\\s,.;:-]+|\\s(?:at|on|for|by|from|every|in|@))$", RegexOption.IGNORE_CASE)
    }
}
