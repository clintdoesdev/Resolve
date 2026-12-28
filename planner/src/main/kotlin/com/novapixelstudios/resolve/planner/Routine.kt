package com.novapixelstudios.resolve.planner

/** One small thing in a routine. */
data class Part(val title: String, val minutes: Int)

/** A few small things back to back, done as one item. They are kept as plain lines: "10 Read ten pages". */
object Routine {
    const val MAX = 8

    fun write(parts: List<Part>): String? = parts.filter { it.title.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.minutes} ${it.title.replace('\n', ' ').trim()}" }

    fun read(text: String?): List<Part> = text.orEmpty().lines().mapNotNull { line ->
        val minutes = line.substringBefore(' ').toIntOrNull() ?: return@mapNotNull null
        Part(line.substringAfter(' ').trim(), minutes.coerceIn(1, 240)).takeIf { it.title.isNotEmpty() }
    }

    fun minutes(parts: List<Part>): Int = parts.sumOf { it.minutes }

    /** The parts that still fit in [minutes], from the first one on. */
    fun fit(parts: List<Part>, minutes: Int): List<Part> {
        var left = minutes
        return parts.takeWhile { left -= it.minutes; left >= 0 }.ifEmpty { parts.take(1).map { it.copy(minutes = minutes) } }
    }

    /** Which part is on after [workedMs], and how much of it has passed. Null when all of them are over. */
    fun at(parts: List<Part>, workedMs: Long): Pair<Int, Float>? {
        var from = 0L
        for ((i, part) in parts.withIndex()) {
            val long = part.minutes * Item.MINUTE
            if (workedMs < from + long) return i to (workedMs - from).toFloat() / long
            from += long
        }
        return null
    }
}
