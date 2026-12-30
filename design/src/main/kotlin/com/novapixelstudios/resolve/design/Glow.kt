package com.novapixelstudios.resolve.design

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.createBitmap
import kotlin.math.PI

/** Part of a ring of light, for what lies on top of the glass. Sizes are in dp, angles in radians, clockwise from the right. */
fun DrawScope.lightArc(x: Float, y: Float, radius: Float, width: Float, from: Float, sweep: Float, light: Light, alpha: Float = 1f) {
    if (alpha <= .01f) return
    val r = radius * density
    val w = width * density
    val at = Offset(x * density - r, y * density - r)
    val box = Size(2 * r, 2 * r)
    val a = (from * 180 / PI).toFloat()
    val s = (sweep * 180 / PI).toFloat()
    fun line(c: FloatArray, k: Float, strength: Float) = drawArc(Color(c[0], c[1], c[2], (strength * alpha).coerceIn(0f, 1f)), a, s, false, at, box, style = Stroke(w * k, cap = StrokeCap.Round))
    // Many wide, faint lines over each other look like the light it throws.
    for (i in 18 downTo 1) line(light.mid, 1 + i * .16f, .030f * (1 - i / 22f))
    line(light.hot, 1f, 1f)
    line(light.mid, .66f, 1f)
    line(light.soft, .28f, 1f)
}

/** A second ball of glass on a page that has one already. It is the same glass, without the bend. */
fun DrawScope.glassBall(x: Float, y: Float, r: Float, light: Light, arc: Float, glow: Float, alpha: Float, dark: Boolean, aura: Float = .3f, haze: Float = .42f) {
    val lens = Lens()
    lens.x = x
    lens.y = y
    lens.r = r
    lens.light = light
    lens.blend(1f)
    lens[Part.ALPHA] = alpha
    lens[Part.HAZE] = haze
    lens[Part.GLOW] = glow
    lens[Part.AURA] = aura
    lens[Part.ARC] = arc
    lens.bandInside(1.1f)
    if (lens.visible) drawFlatLens(lens, dark, room = Offset(-.62f, -.78f) * (r * density * 6))
}

/** The glass as a picture, for the home screen. [side] is in pixels. */
fun glassPicture(side: Int, light: Light, arc: Float, dark: Boolean): Bitmap {
    val picture = createBitmap(side, side)
    val px = side / 180f
    CanvasDrawScope().draw(Density(px), LayoutDirection.Ltr, Canvas(android.graphics.Canvas(picture)), Size(side.toFloat(), side.toFloat())) {
        // Its own light would end at the edge of the picture, so this one fades out before that.
        val c = Color(light.mid[0], light.mid[1], light.mid[2])
        if (arc > 0) drawCircle(Brush.radialGradient(.55f to c.copy(alpha = if (dark) .30f else .24f), .75f to c.copy(alpha = .09f), 1f to c.copy(alpha = 0f)), side / 2f)
        glassBall(90f, 90f, 60f, light, arc, if (arc > 0) 1f else 0f, 1f, dark, aura = 0f)
    }
    return picture
}
