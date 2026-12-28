package com.novapixelstudios.resolve.design

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp

/**
 * The lights the glass can hold.
 *
 * The first four take turns, one for each quarter of a year. Whichever is on means the same thing: this needs you now.
 * Lime is done, and pearl is for a day of rest.
 */
enum class Light(val hot: FloatArray, val mid: FloatArray, val soft: FloatArray, val title: String = "") {
    EMBER(floatArrayOf(1f, .20f, .02f), floatArrayOf(1f, .50f, .20f), floatArrayOf(1f, .86f, .70f), "Ember"),
    ROSE(floatArrayOf(1f, .05f, .27f), floatArrayOf(1f, .40f, .58f), floatArrayOf(1f, .86f, .90f), "Rose"),
    SUN(floatArrayOf(1f, .47f, 0f), floatArrayOf(1f, .76f, .20f), floatArrayOf(1f, .95f, .76f), "Sun"),
    ICE(floatArrayOf(.05f, .33f, 1f), floatArrayOf(.34f, .67f, 1f), floatArrayOf(.85f, .95f, 1f), "Ice"),
    LIME(floatArrayOf(.55f, .66f, .22f), floatArrayOf(.84f, .91f, .60f), floatArrayOf(.98f, 1f, .93f)),
    PEARL(floatArrayOf(1f, .74f, .52f), floatArrayOf(1f, .93f, .86f), floatArrayOf(1f, 1f, 1f)),
    VIOLET(floatArrayOf(.42f, .28f, 1f), floatArrayOf(.70f, .60f, 1f), floatArrayOf(.93f, .90f, 1f)),

    /** The first sun of a year. */
    DAWN(floatArrayOf(1f, .55f, .22f), floatArrayOf(1f, .84f, .58f), floatArrayOf(1f, .97f, .90f));

    val color: Color get() = Color(mid[0], mid[1], mid[2])

    companion object {
        /** The light of a quarter, from 1 to 4. */
        fun of(quarter: Int): Light = entries[(quarter - 1).coerceIn(0, 3)]
    }
}

/** Everything on a page that is not glass but follows the light of the quarter. */
class Accent internal constructor(
    val light: Light,
    val color: Color, val ink: Color, val wash: Color,
    internal val lightColor: Color, internal val lightInk: Color, internal val lightWash: Color,
    /** The solid card and the round button, from dark to bright. */
    val card: List<Pair<Float, Color>>, val button: List<Pair<Float, Color>>,
    /** How far the light in the room is turned, in degrees. */
    internal val turn: Float,
) {
    val cardBrush: Brush = Slant(72f, card.toTypedArray())
    val buttonBrush: Brush = Slant(145f, button.toTypedArray())
    val deep: Color get() = card.first().second
    val glow: Color get() = button[1].second.copy(alpha = .38f)

    /** Gives the picture of the glass on the ember card the colours of this light. Its shadow stays black. */
    internal val onGlass: ColorFilter? = if (light == Light.EMBER) null else {
        val dark = lerp(card[1].second, card[2].second, .6f)
        val high = lerp(card[3].second, Color.White, .62f)
        // Every colour in the picture lies between these two, so what red and green become settles all of them.
        fun row(d: Float, h: Float) = floatArrayOf((d * .80f - h * .38f) / .348f, (.91f * h - d) / .348f, 0f, 0f, 0f)
        ColorFilter.colorMatrix(ColorMatrix(row(dark.red, high.red) + row(dark.green, high.green) + row(dark.blue, high.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }

    companion object {
        private fun stops(a: Long, b: Long, c: Long, d: Long) = listOf(0f to Color(a), .42f to Color(b), .74f to Color(c), 1f to Color(d))
        private fun three(a: Long, b: Long, c: Long) = listOf(0f to Color(a), .55f to Color(b), 1f to Color(c))

        private val all = listOf(
            Accent(
                Light.EMBER, Color(0xFFFF6B2C), Color(0xFFFF9C6B), Color(0x26FF6B2C), Color(0xFFF2581A), Color(0xFFB03A06), Color(0xFFFFE6DA),
                stops(0xFFC23C05, 0xFFD94C0E, 0xFFF4702A, 0xFFFF9A5C), three(0xFFFF9355, 0xFFF2581A, 0xFFCF420A), 0f,
            ),
            Accent(
                Light.ROSE, Color(0xFFFF4D7D), Color(0xFFFF95B0), Color(0x29FF4D7D), Color(0xFFE0325F), Color(0xFFAD1741), Color(0xFFFFE1EA),
                stops(0xFFA80F3C, 0xFFC91F50, 0xFFEE4B78, 0xFFFF8FAC), three(0xFFFF8AA8, 0xFFEE3F6F, 0xFFC21A4B), -34f,
            ),
            Accent(
                Light.SUN, Color(0xFFFFB02E), Color(0xFFFFCA75), Color(0x26FFB02E), Color(0xFFE69500), Color(0xFF855200), Color(0xFFFFF0CF),
                stops(0xFF8F5200, 0xFFB26700, 0xFFE0900A, 0xFFFFC658), three(0xFFFFD071, 0xFFF0A012, 0xFFC77A00), 25f,
            ),
            Accent(
                Light.ICE, Color(0xFF4DA3FF), Color(0xFF92C6FF), Color(0x294DA3FF), Color(0xFF1F7AE0), Color(0xFF0B55A8), Color(0xFFDCECFF),
                stops(0xFF0A3F95, 0xFF1257BB, 0xFF3283EC, 0xFF84BCFF), three(0xFF82BBFF, 0xFF2F82EE, 0xFF0F5CC4), 194f,
            ),
        )

        val Ember: Accent = all[0]
        fun of(light: Light): Accent = all.firstOrNull { it.light == light } ?: Ember
    }
}
