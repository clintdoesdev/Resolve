package com.novapixelstudios.resolve.design

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The colours of one theme. Three of them mean something, and each means one thing:
 * ember needs you now, lime is done, violet is moved. Nothing else is coloured.
 *
 * Ember has a light of its own in each quarter of the year. [lit] gives the same theme in another one.
 */
@Immutable
data class Look(
    val dark: Boolean,
    val bg: Color, val ink: Color, val ink2: Color, val ink3: Color,
    val card: Color, val card2: Color, val line: Color, val edge: Color, val track: Color,
    val solid: Color, val onSolid: Color,
    val bar: Color, val barEdge: Color, val barInk: Color, val barOn: Color, val onBarOn: Color,
    val slab: Color, val slabInk: Color, val slabInk2: Color, val slabLine: Color, val glass: Color,
    val ember: Color, val emberInk: Color, val emberWash: Color,
    val lime: Color, val limeInk: Color, val limeWash: Color,
    val violet: Color, val violetInk: Color, val violetWash: Color,
    val accent: Accent = Accent.Ember,
) {
    fun lit(light: Light): Look = Accent.of(light).let {
        copy(accent = it, ember = if (dark) it.color else it.lightColor, emberInk = if (dark) it.ink else it.lightInk, emberWash = if (dark) it.wash else it.lightWash)
    }

    companion object {
        private fun white(alpha: Float) = Color.White.copy(alpha = alpha)
        private fun plum(alpha: Float) = Color(0xFF231228).copy(alpha = alpha)

        val Dark = Look(
            dark = true,
            bg = Color(0xFF0B0A0D), ink = Color(0xFFF6F4F2), ink2 = Color(0xFFA9A3AB), ink3 = Color(0xFF8B8590),
            card = white(.058f), card2 = white(.095f), line = white(.085f), edge = white(.07f), track = white(.12f),
            solid = Color(0xFFF6F4F2), onSolid = Color(0xFF141217),
            bar = Color(0xFF1B191E), barEdge = white(.09f), barInk = Color(0xFFAAA4AC), barOn = Color(0xFFF6F4F2), onBarOn = Color(0xFF141217),
            slab = white(.058f), slabInk = Color(0xFFF6F4F2), slabInk2 = Color(0xFFA9A3AB), slabLine = white(.12f), glass = Color(0xE02E2A32),
            ember = Color(0xFFFF6B2C), emberInk = Color(0xFFFF9C6B), emberWash = Color(0x26FF6B2C),
            lime = Color(0xFFC9E06B), limeInk = Color(0xFFD3E886), limeWash = Color(0x21C9E06B),
            violet = Color(0xFFB9A3FF), violetInk = Color(0xFFCBBAFF), violetWash = Color(0x24B9A3FF),
        )
        val Light = Look(
            dark = false,
            bg = Color(0xFFF5F1EF), ink = Color(0xFF151317), ink2 = Color(0xFF66606A), ink3 = Color(0xFF716B75),
            card = Color.White, card2 = Color(0xFFF0EBE9), line = plum(.09f), edge = Color.Transparent, track = plum(.10f),
            solid = Color(0xFF151317), onSolid = Color.White,
            bar = Color(0xFF151317), barEdge = Color.Transparent, barInk = Color(0xFFB9B3BB), barOn = Color.White, onBarOn = Color(0xFF151317),
            slab = Color(0xFF1B191D), slabInk = Color.White, slabInk2 = Color(0xFFB5AFB7), slabLine = white(.16f), glass = white(.90f),
            ember = Color(0xFFF2581A), emberInk = Color(0xFFB03A06), emberWash = Color(0xFFFFE6DA),
            lime = Color(0xFFA8C53A), limeInk = Color(0xFF55700C), limeWash = Color(0xFFEEF5D3),
            violet = Color(0xFF7C5CE0), violetInk = Color(0xFF5B3FC0), violetWash = Color(0xFFECE6FF),
        )
    }
}

val LocalLook = staticCompositionLocalOf { Look.Dark }

/** True when the phone asks for less movement. Everything then changes state at once. */
val LocalCalm = staticCompositionLocalOf { false }

@OptIn(ExperimentalTextApi::class)
val GoogleSansFlex = FontFamily(
    listOf(250, 300, 350, 400, 450, 500, 530, 560, 600).map { w ->
        Font(R.font.google_sans_flex, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/** One way to set type: size, weight, line height and tracking, both relative to the size. */
fun type(size: Int, weight: Int = 400, line: Float = 1.35f, track: Float = 0f, figures: Boolean = false) = TextStyle(
    fontFamily = GoogleSansFlex,
    fontSize = size.sp,
    fontWeight = FontWeight(weight),
    lineHeight = line.em,
    letterSpacing = track.em,
    fontFeatureSettings = if (figures) "tnum" else null,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** The styles that come back on every screen. */
object Type {
    /** Headlines are two lines: a light one, then a heavier one. */
    val headLight = type(36, 350, 1.1f, -.025f)
    val headStrong = type(36, 560, 1.1f, -.025f)
    val section = type(19, 560, 1.2f, -.01f)
    val label = type(15, 530)
    val title = type(17, 530, 1.25f, -.005f)
    val body = type(16)
    val small = type(14)
    val button = type(17, 560, 1.2f)
    val figure = type(15, 500, figures = true)
}

@Composable
fun ResolveTheme(dark: Boolean, light: Light = Light.EMBER, content: @Composable () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val calm = remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val look = remember(dark, light) { (if (dark) Look.Dark else Look.Light).lit(light) }
    CompositionLocalProvider(LocalLook provides look, LocalCalm provides calm, content = content)
}

/** The same theme in the light of another quarter. */
@Composable
fun Lit(light: Light, content: @Composable () -> Unit) {
    val look = LocalLook.current
    CompositionLocalProvider(LocalLook provides remember(look, light) { look.lit(light) }, content = content)
}
