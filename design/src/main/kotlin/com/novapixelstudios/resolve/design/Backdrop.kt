package com.novapixelstudios.resolve.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.pow
import kotlin.random.Random

/** The light in the room. */
enum class Mood { BASE, FOCUS, ALARM, CALM, NIGHT, BLACK }

/** One soft patch of light: where it is and how big, in parts of the screen. */
private class Wash(val x: Float, val y: Float, val rx: Float, val ry: Float, color: Long, private val alpha: Float) {
    private val color = Color(color)

    /** Only the warm colours belong to the light of the quarter. The violet in the corner stays what it is. */
    private val warm = this.color.red > this.color.blue

    fun brush(strength: Float, turn: Float): Brush {
        val color = if (warm && turn != 0f) color.turned(turn) else color
        return Brush.radialGradient(
            colorStops = Array(9) { i -> (i / 8f) to color.copy(alpha = alpha * strength * (1 - i / 8f).pow(1.7f)) },
            center = Offset.Zero, radius = 1f,
        )
    }
}

/** The same colour with its hue moved by [degrees]. */
internal fun Color.turned(degrees: Float): Color {
    val top = maxOf(red, green, blue)
    val low = minOf(red, green, blue)
    val wide = top - low
    if (wide < .001f) return this
    val hue = 60 * when (top) {
        red -> ((green - blue) / wide + 6) % 6
        green -> (blue - red) / wide + 2
        else -> (red - green) / wide + 4
    }
    val light = (top + low) / 2
    return Color.hsl((hue + degrees + 360) % 360, wide / (1 - kotlin.math.abs(2 * light - 1)).coerceAtLeast(.001f).coerceAtLeast(wide), light, alpha)
}

private class Room(ground: Long, vararg val washes: Wash) {
    val ground = Color(ground)
}

/** The last night of a year is dark in both themes. */
private val Night = Room(0xFF08070B, Wash(.5f, 1.08f, 1.2f, .5f, 0xFFFF6226, .16f), Wash(-.05f, 0f, 1f, .5f, 0xFF6048BE, .20f), Wash(1.05f, .1f, .8f, .4f, 0xFF7C3CAA, .12f))
private val Black = Room(0xFF070609)

private val DarkRooms = mapOf(
    Mood.BASE to Room(0xFF0B0A0D, Wash(1.02f, -.02f, 1f, .5f, 0xFFFF6226, .25f), Wash(-.05f, .02f, .9f, .46f, 0xFF965CBE, .15f), Wash(.5f, 1.1f, 1f, .4f, 0xFFFF6226, .11f)),
    Mood.ALARM to Room(0xFF0D0908, Wash(.5f, 1.06f, 1.25f, .62f, 0xFFFF5616, .50f), Wash(1.05f, 0f, 1f, .5f, 0xFFFF6E32, .20f), Wash(-.05f, .05f, .8f, .4f, 0xFFBE3C3C, .14f)),
    Mood.FOCUS to Room(0xFF0A090C, Wash(.5f, .46f, 1.1f, .46f, 0xFFFF5C1E, .13f), Wash(1.02f, -.05f, .9f, .4f, 0xFF965CBE, .12f), Wash(.5f, 1.1f, 1f, .36f, 0xFFFF6226, .08f)),
    Mood.CALM to Room(0xFF0A0B0C, Wash(.5f, .3f, 1.15f, .5f, 0xFFBED660, .13f), Wash(-.05f, 0f, .9f, .45f, 0xFF786EC8, .15f), Wash(.5f, 1.1f, 1f, .36f, 0xFFFF6226, .07f)),
    Mood.NIGHT to Night, Mood.BLACK to Black,
)
private val LightRooms = mapOf(
    Mood.BASE to Room(0xFFF5F1EF, Wash(1.02f, -.02f, 1f, .52f, 0xFFFFC2A0, .85f), Wash(-.05f, .02f, .9f, .48f, 0xFFDECCFF, .8f), Wash(.5f, 1.1f, 1f, .42f, 0xFFFFD6BE, .7f)),
    Mood.ALARM to Room(0xFFFBEEE7, Wash(.5f, 1.06f, 1.25f, .66f, 0xFFFF7A3A, .85f), Wash(1.05f, 0f, 1f, .5f, 0xFFFFBE96, .8f), Wash(-.05f, .05f, .8f, .4f, 0xFFFFCDCD, .7f)),
    Mood.FOCUS to Room(0xFFF6F2F0, Wash(.5f, .46f, 1.1f, .48f, 0xFFFFCDB0, .8f), Wash(1.02f, -.05f, .9f, .4f, 0xFFDECCFF, .7f), Wash(.5f, 1.1f, 1f, .36f, 0xFFFFD6BE, .5f)),
    Mood.CALM to Room(0xFFF3F3EE, Wash(.5f, .3f, 1.15f, .5f, 0xFFDEECA4, .8f), Wash(-.05f, 0f, .9f, .45f, 0xFFD6D0FA, .7f), Wash(.5f, 1.1f, 1f, .36f, 0xFFFFDCC8, .5f)),
    Mood.NIGHT to Night, Mood.BLACK to Black,
)

private fun DrawScope.draw(room: Room, strength: Float, turn: Float) {
    drawRect(room.ground, alpha = strength)
    for (wash in room.washes) withTransform({
        translate(wash.x * size.width, wash.y * size.height)
        scale(wash.rx * size.width, wash.ry * size.height, Offset.Zero)
    }) { drawRect(wash.brush(strength, turn), topLeft = Offset(-1f, -1f), size = Size(2f, 2f)) }
}

/** A little noise, so soft light never shows as bands. */
private val grain: ShaderBrush by lazy {
    val side = 160
    val random = Random(7)
    val dots = IntArray(side * side) { val v = random.nextInt(256); (7 shl 24) or (v shl 16) or (v shl 8) or v }
    val tile: ImageBitmap = android.graphics.Bitmap.createBitmap(dots, side, side, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

/** The page behind everything. It changes light with the mood of the screen, and with the quarter. */
@Composable
fun Backdrop(mood: Mood, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val rooms = if (look.dark) DarkRooms else LightRooms
    val now = mood to look.accent.turn
    val calm = LocalCalm.current
    var from by remember { mutableStateOf(now) }
    var to by remember { mutableStateOf(now) }
    val change = remember { Animatable(1f) }
    LaunchedEffect(now) {
        if (now == to) return@LaunchedEffect
        from = to
        to = now
        change.snapTo(if (calm) 1f else 0f)
        change.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }
    Spacer(
        modifier.fillMaxSize().graphicsLayer().drawBehind {
            val t = change.value
            if (t < 1f) draw(rooms.getValue(from.first), 1f, from.second)
            draw(rooms.getValue(to.first), t, to.second)
            drawRect(grain)
        },
    )
}
