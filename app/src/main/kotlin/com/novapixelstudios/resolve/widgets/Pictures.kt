package com.novapixelstudios.resolve.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import com.novapixelstudios.resolve.R
import com.novapixelstudios.resolve.design.Accent
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.planner.DayEnd
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The drawings a widget can not make from text. */
internal object Pictures {
    /** The quiet part of a ring or a bar. */
    fun over(look: Look): Int = if (look.dark) 0x1FFFFFFF else 0x1A231228

    fun ring(part: Float, color: Int, track: Int): Bitmap {
        val side = 312
        val width = 27f
        val picture = createBitmap(side, side)
        val c = Canvas(picture)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND }
        val edge = width / 2 + 2
        p.color = track
        c.drawCircle(side / 2f, side / 2f, side / 2f - edge, p)
        if (part > 0) {
            p.color = color
            c.drawArc(edge, edge, side - edge, side - edge, -90f, 360 * part.coerceAtMost(1f), false, p)
        }
        return picture
    }

    /** The glass on the card, in the light of another quarter. */
    fun glass(context: Context, accent: Accent): Bitmap {
        val plain = BitmapFactory.decodeResource(context.resources, R.drawable.widget_glass)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = accent.onGlass?.asAndroidColorFilter() }
        return createBitmap(plain.width, plain.height).also { Canvas(it).drawBitmap(plain, 0f, 0f, paint) }
    }

    /** The last 39 days as lights, three lines of 13. */
    fun lights(g: Glimpse): Bitmap {
        val step = 30f
        val r = 11f
        val picture = createBitmap((13 * step).toInt(), (3 * step).toInt())
        val c = Canvas(picture)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 39) {
            val date = g.today.minusDays(38L - i)
            val light = g.history.work(date)?.light ?: 0f
            p.color = when {
                date == g.today && light > 0 -> g.look.ember.toArgb()
                light > 0 -> g.look.lime.copy(alpha = light).toArgb()
                else -> over(g.look)
            }
            val rest = light == 0f && g.history.ends[date] == DayEnd.REST
            if (rest) p.color = g.look.ink3.toArgb()
            c.drawCircle(i % 13 * step + step / 2, i / 13 * step + step / 2, if (rest) r * .4f else r, p)
        }
        return picture
    }

    /** One bar for each week. A week is lime when every day it had is resolved or was for rest. */
    fun weeks(g: Glimpse): Bitmap {
        val gap = 18
        val first = LocalDate.of(g.today.year, 1, 1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val last = LocalDate.of(g.today.year, 12, 31)
        val weeks = generateSequence(first) { it.plusDays(7) }.takeWhile { it <= last }.toList()
        val high = 72
        val picture = createBitmap(weeks.size * gap, high)
        val c = Canvas(picture)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 11f; strokeCap = Paint.Cap.ROUND }
        weeks.forEachIndexed { i, monday ->
            val ends = (0L..6L).mapNotNull { g.ends[monday.plusDays(it)] }.filter { it != DayEnd.TODAY && it != DayEnd.NOT_SIGNED }
            val now = g.today in monday..monday.plusDays(6)
            val tall = now || ends.isNotEmpty() || monday.plusDays(6).let { it.dayOfMonth <= 7 && it.monthValue in setOf(1, 4, 7, 10) }
            p.color = when {
                now -> g.look.ember.toArgb()
                ends.isEmpty() -> over(g.look)
                DayEnd.LEFT_OPEN in ends -> g.look.ink3.toArgb()
                else -> g.look.lime.toArgb()
            }
            val x = i * gap + gap / 2f
            c.drawLine(x, if (tall) 7f else high * .45f, x, high - 7f, p)
        }
        return picture
    }
}
