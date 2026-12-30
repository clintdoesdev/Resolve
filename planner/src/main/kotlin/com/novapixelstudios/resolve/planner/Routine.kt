package com.novapixelstudios.resolve.planner

/**
 * One small thing in a routine. [used] is how many seconds it really took, once someone went on before its time was over.
 */
data class Part(val title: String, val minutes: Int, val used: Int? = null) {
    internal val ms: Long get() = used?.let { it * 1000L } ?: (minutes * Item.MINUTE)
}

/** Where a routine is: the part that is on, how much of it has passed, and what is left of it. */
data class Spot(val index: Int, val passed: Float, val leftMs: Long)

/**
 * A few small things back to back, done as one item. They are kept as plain lines: "10 Read ten pages". One that was cut
 * short has its seconds after the minutes: "10/140 Read ten pages".
 */
object Routine {
    const val MAX = 8

    fun write(parts: List<Part>): String? = parts.filter { it.title.isNotBlank() }.takeIf { it.isNotEmpty() }
        ?.joinToString("\n") { "${it.minutes}${it.used?.let { s -> "/$s" }.orEmpty()} ${it.title.replace('\n', ' ').trim()}" }

    fun read(text: String?): List<Part> = text.orEmpty().lines().mapNotNull { line ->
        val time = line.substringBefore(' ').split('/')
        val minutes = time[0].toIntOrNull() ?: return@mapNotNull null
        Part(line.substringAfter(' ').trim(), minutes.coerceIn(1, 240), time.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0)).takeIf { it.title.isNotEmpty() }
    }

    /** Reads it the way someone types it: one thing a line, with its minutes behind or in front. Five when there are none. */
    fun typed(text: String): List<Part> = text.lines().map { it.trim().trimStart('-', '*').trim() }.filter { it.isNotEmpty() }.take(MAX).map { line ->
        val behind = Behind.matchEntire(line)
        val front = if (behind == null) Front.matchEntire(line) else null
        val (title, minutes) = behind?.destructured?.let { (t, n) -> t to n } ?: front?.destructured?.let { (n, t) -> t to n } ?: (line to "$USUAL")
        Part(title.trim().trimEnd(',', ':').replaceFirstChar { it.uppercase() }, (minutes.toIntOrNull() ?: USUAL).coerceIn(1, 240))
    }

    /** The other way around, to change it. */
    fun text(parts: List<Part>): String = parts.joinToString("\n") { "${it.title} ${it.minutes} min" }

    private const val USUAL = 5
    private const val UNIT = """(?:\s*(?:m|min|mins|minutes?))"""
    private val Behind = Regex("""(.*\D)\s+(\d{1,3})$UNIT?\.?""", RegexOption.IGNORE_CASE)
    private val Front = Regex("""(\d{1,3})$UNIT\s+(.+)""", RegexOption.IGNORE_CASE)

    fun minutes(parts: List<Part>): Int = parts.sumOf { it.minutes }
    internal fun ms(parts: List<Part>): Long = parts.sumOf { it.ms }

    /** The parts as they were planned. */
    fun fresh(parts: List<Part>): List<Part> = parts.map { if (it.used == null) it else it.copy(used = null) }

    /** The parts that still fit in [minutes], from the first one on. */
    fun fit(parts: List<Part>, minutes: Int): List<Part> {
        var left = minutes
        return parts.takeWhile { left -= it.minutes; left >= 0 }.ifEmpty { parts.take(1).map { it.copy(minutes = minutes) } }
    }

    /** Which part is on after [workedMs]. Null when all of them are over. */
    fun at(parts: List<Part>, workedMs: Long): Spot? {
        var from = 0L
        for ((i, part) in parts.withIndex()) {
            val gone = workedMs - from
            if (gone < part.ms) return Spot(i, (gone.toFloat() / part.ms).coerceIn(0f, 1f), part.ms - gone)
            from += part.ms
        }
        return null
    }

    /** Goes on to the next part after [workedMs], and keeps how long this one took. On the last one nothing changes. */
    internal fun skip(parts: List<Part>, workedMs: Long): List<Part> {
        val spot = at(parts, workedMs) ?: return parts
        if (spot.index == parts.lastIndex) return parts
        val gone = ((parts[spot.index].ms - spot.leftMs) / 1000).toInt()
        return parts.mapIndexed { i, part -> if (i == spot.index) part.copy(used = gone) else part }
    }
}
