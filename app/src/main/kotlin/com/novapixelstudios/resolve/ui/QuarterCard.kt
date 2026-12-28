package com.novapixelstudios.resolve.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** One quarter as a picture: every day as a mark in a ring, and what came of each target. */
object QuarterCard {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val INK = 0xFFF6F4F2.toInt()
    private const val INK2 = 0xFFA9A3AB.toInt()
    private const val INK3 = 0xFF8B8590.toInt()
    private const val EMBER = 0xFFFF6B2C.toInt()
    private const val LIME = 0xFFC9E06B.toInt()
    private const val VIOLET = 0xFFB9A3FF.toInt()
    private const val TRACK = 0x33FFFFFF

    fun draw(context: Context, quarter: Quarter, ends: Map<LocalDate, DayEnd>, aims: List<Aim>): Bitmap {
        val picture = createBitmap(WIDTH, HEIGHT)
        val c = Canvas(picture)
        val font = ResourcesCompat.getFont(context, com.novapixelstudios.resolve.design.R.font.google_sans_flex)
        fun words(size: Float, weight: Int, color: Int = INK, align: Paint.Align = Paint.Align.LEFT, track: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = font
            fontVariationSettings = "'wght' $weight"
            textSize = size
            letterSpacing = track
            this.color = color
            textAlign = align
        }
        c.drawColor(0xFF0B0A0D.toInt())
        glow(c, 540f, 520f, 760f, LIME, 34)
        glow(c, 1090f, 60f, 760f, 0xFF9A5CBE.toInt(), 44)
        glow(c, 200f, 1390f, 780f, 0xFFFF6226.toInt(), 56)

        c.drawText("${quarter.name} ${quarter.year}", 72f, 142f, words(68f, 560, track = -.02f))
        c.drawText("RESOLVE", WIDTH - 72f, 138f, words(32f, 560, INK2, Paint.Align.RIGHT, .08f))

        // The ring: one mark for each day.
        val days = ChronoUnit.DAYS.between(quarter.start, quarter.end).toInt() + 1
        val x = 540f
        val y = 560f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 9f }
        for (i in 0 until days) {
            val end = ends[quarter.start.plusDays(i.toLong())]
            val a = (i.toDouble() / days * 2 * PI - PI / 2).toFloat()
            line.color = when (end) { DayEnd.RESOLVED -> LIME; DayEnd.LEFT_OPEN -> EMBER; DayEnd.REST -> INK3; else -> TRACK }
            val inner = if (end == DayEnd.RESOLVED || end == DayEnd.LEFT_OPEN) 286f else 306f
            c.drawLine(x + inner * cos(a), y + inner * sin(a), x + 336f * cos(a), y + 336f * sin(a), line)
        }
        val inQuarter = ends.filterKeys { it >= quarter.start && it <= quarter.end }.values
        c.drawText("${inQuarter.count { it == DayEnd.RESOLVED }}", x, y + 62f, words(236f, 320, align = Paint.Align.CENTER, track = -.05f))
        c.drawText("days resolved", x, y + 128f, words(38f, 420, INK2, Paint.Align.CENTER))

        val shown = aims.take(3)
        var at = HEIGHT - 82f - (shown.size - 1) * 108f
        for (aim in shown) {
            val (word, color) = when (aim.target.state) {
                TargetState.LANDED -> "Landed" to LIME
                TargetState.ROLLED_OVER -> "Rolled over" to VIOLET
                TargetState.RELEASED -> "Released" to INK2
                TargetState.ACTIVE -> "Open" to INK2
            }
            c.drawText(fit(aim.goal.title, words(44f, 530, track = -.01f), 610f), 72f, at - 14f, words(44f, 530, track = -.01f))
            c.drawText("${Say.number(aim.done)} of ${Say.number(aim.target.amount)} ${aim.target.unit}", 72f, at + 32f, words(32f, 420, INK2))
            c.drawText(word, WIDTH - 72f, at - 2f, words(38f, 560, color, Paint.Align.RIGHT))
            at += 108f
        }
        return picture
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Int) {
        val rgb = color and 0xFFFFFF
        c.drawCircle(x, y, r, Paint().apply { isDither = true; shader = RadialGradient(x, y, r, intArrayOf(rgb or (alpha shl 24), rgb or (alpha / 3 shl 24), rgb), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP) })
    }

    private fun fit(text: String, paint: Paint, width: Float): String {
        if (paint.measureText(text) <= width) return text
        return text.take(paint.breakText(text, true, width - paint.measureText("…"), null)).trimEnd() + "…"
    }

    /** Hands the picture to whatever app the user picks. */
    fun share(context: Context, picture: Bitmap, quarter: Quarter) {
        val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "resolve-${quarter.year}-${quarter.name.lowercase()}.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        send(context, file, "image/png")
    }

    fun send(context: Context, file: File, type: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
