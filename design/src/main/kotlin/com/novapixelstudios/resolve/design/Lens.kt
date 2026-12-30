package com.novapixelstudios.resolve.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** What can be eased on the lens, one by one. */
enum class Part {
    /** 0 hides the lens. */
    ALPHA,

    /** How milky the body is: 0.2 to read through, 0.5 at rest. */
    HAZE,

    /** How much it bends: 1 is a ball of glass, 0 leaves the words in it easy to read. */
    BEND,

    /** The light inside: where its ring is from the centre of the lens, how big, how wide. */
    LIGHT_X, LIGHT_Y, LIGHT_RADIUS, LIGHT_WIDTH,

    /** Where the ring starts in radians, clockwise from the right, and how much of it is lit. */
    FROM, ARC,

    /** 1 is a crescent, 0 an even band. */
    TAPER,

    /** How bright the light is, and how much of it falls outside the glass. */
    GLOW, AURA,
}

/**
 * The one piece of glass in the app. All sizes are in dp.
 *
 * It is a plain object, not a pile of states: the screen is redrawn when [redraw] is called, without recomposing.
 */
@Stable
class Lens {
    var x = 0f
    var y = 0f
    var r = 0f

    /** Speed in dp a second, which stretches the glass a little. */
    var vx = 0f
    var vy = 0f
    var wobble = 0f
    var time = 0f

    /** The light it has, or is on its way to. */
    var light = Light.EMBER

    /** The three colours as they are right now. */
    val hot = light.hot.copyOf()
    val mid = light.mid.copyOf()
    val soft = light.soft.copyOf()
    private val parts = FloatArray(Part.entries.size).also {
        it[Part.HAZE.ordinal] = .42f
        it[Part.BEND.ordinal] = 1f
        it[Part.FROM.ordinal] = TOP
    }
    private var frame by mutableIntStateOf(0)

    operator fun get(part: Part): Float = parts[part.ordinal]
    operator fun set(part: Part, value: Float) { parts[part.ordinal] = value }

    val visible: Boolean get() = this[Part.ALPHA] > .003f && r >= 1f

    fun redraw() { frame++ }
    fun watch(): Int = frame

    /** Brings the colours closer to [light], or all the way with [by] = 1. True when they are there. */
    internal fun blend(by: Float): Boolean {
        var far = 0f
        for ((now, to) in listOf(hot to light.hot, mid to light.mid, soft to light.soft)) for (i in 0..2) {
            now[i] += (to[i] - now[i]) * by
            far = max(far, abs(to[i] - now[i]))
        }
        if (far > .004f) return false
        for ((now, to) in listOf(hot to light.hot, mid to light.mid, soft to light.soft)) to.copyInto(now)
        return true
    }

    /** The light as an even band just inside the rim, the way a timer needs it. */
    fun bandInside(width: Float = 1f) {
        this[Part.LIGHT_X] = 0f
        this[Part.LIGHT_Y] = 0f
        this[Part.LIGHT_RADIUS] = r * .835f
        this[Part.LIGHT_WIDTH] = r * .078f * width
        this[Part.FROM] = TOP
        this[Part.TAPER] = 0f
    }

    companion object {
        const val TOP = (-PI / 2).toFloat()
    }
}

/** The glass that bends needs a shader over the whole screen, and Android has those since version 13. */
val canBend: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !asOldPhone

/** For pictures of what a phone below Android 13 shows. */
@VisibleForTesting
var asOldPhone = false

/**
 * A screen with the glass over it. It bends whatever [content] draws. Before Android 13, and with [plain], the glass is
 * painted, and the content is drawn once more inside it, larger and turned over at the edge.
 */
@Composable
fun LensBox(lens: Lens, modifier: Modifier = Modifier, plain: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val dark = LocalLook.current.dark
    val glass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canBend && !plain) {
        Modifier.glass(lens, dark)
    } else {
        Modifier.drawWithContent {
            drawContent()
            lens.watch()
            if (!lens.visible) return@drawWithContent
            seeThrough(lens)
            drawFlatLens(lens, dark)
        }
    }
    // With glass over it, the page is kept as a picture. When only the glass moves, nothing on the page is drawn again, and
    // what is seen through the glass comes from the same picture.
    val picture = Modifier.graphicsLayer {
        lens.watch()
        compositingStrategy = if (lens.visible) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    Box(modifier.then(glass).then(picture), content = content)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.glass(lens: Lens, dark: Boolean): Modifier {
    val resources = LocalResources.current
    val shader = remember(resources) {
        RuntimeShader(resources.openRawResource(R.raw.lens).bufferedReader().use { it.readText() })
    }
    return graphicsLayer {
        lens.watch()
        if (!lens.visible) {
            renderEffect = null
            return@graphicsLayer
        }
        val px = density
        val speed = hypot(lens.vx, lens.vy)
        val pull = if (speed > 1f) min(.16f, speed / 9000f) / speed else 0f
        with(shader) {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("dp", px)
            setFloatUniform("center", lens.x * px, lens.y * px)
            setFloatUniform("radius", lens.r * px)
            setFloatUniform("alpha", lens[Part.ALPHA].coerceIn(0f, 1f))
            setFloatUniform("stretch", lens.vx * pull, lens.vy * pull)
            setFloatUniform("time", lens.time)
            setFloatUniform("wobble", lens.wobble)
            setFloatUniform("haze", lens[Part.HAZE])
            setFloatUniform("bend", lens[Part.BEND])
            setFloatUniform("dark", if (dark) 1f else 0f)
            setFloatUniform("lightAt", lens[Part.LIGHT_X] * px, lens[Part.LIGHT_Y] * px)
            setFloatUniform("lightRadius", lens[Part.LIGHT_RADIUS] * px)
            setFloatUniform("lightWidth", lens[Part.LIGHT_WIDTH] * px)
            setFloatUniform("lightFrom", lens[Part.FROM])
            setFloatUniform("lightArc", lens[Part.ARC])
            setFloatUniform("lightTaper", lens[Part.TAPER])
            setFloatUniform("glow", lens[Part.GLOW])
            setFloatUniform("aura", lens[Part.AURA])
            setFloatUniform("hot", lens.hot)
            setFloatUniform("mid", lens.mid)
            setFloatUniform("soft", lens.soft)
        }
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}
