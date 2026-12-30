package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Haptics
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pull
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.type
import kotlin.math.abs

/**
 * The part of the glass that shows at the bottom of the screen, and the only place it can be pulled from.
 *
 * Pulling it is a promise, so it asks for a little effort. A screen reader or a switch gets a plain button that does the
 * same thing.
 */
@Composable
fun Dome(
    text: String, glass: LensDriver, haptics: Haptics, modifier: Modifier = Modifier, strong: Boolean = false, enabled: Boolean = true,
    onTap: () -> Unit = {}, onLetGo: () -> Unit,
) {
    val look = LocalLook.current
    val letGo by rememberUpdatedState(onLetGo)
    val tap by rememberUpdatedState(onTap)
    val bottom = bottomInset()
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(
            modifier.fillMaxWidth().height(176.dp + bottom)
                .semantics {
                    role = Role.Button
                    contentDescription = text
                    if (enabled) onClick { glass.letGo(); letGo(); true } else disabled()
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    val dp = density
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val speed = VelocityTracker()
                        // The finger is followed on the screen, not in this box, because the box is only the bottom of it.
                        glass.grab(down.position.x / dp, down.position.y / dp)
                        speed.addPosition(down.uptimeMillis, down.position)
                        var passed = false
                        fun follow(change: PointerInputChange) {
                            speed.addPosition(change.uptimeMillis, change.position)
                            val v = speed.calculateVelocity()
                            glass.pullTo(change.position.x / dp, change.position.y / dp, v.x / dp, v.y / dp)
                            val past = glass.pulled > LensDriver.ENOUGH
                            if (past && !passed) haptics.play(Feeling.PASS)
                            passed = past
                            change.consume()
                        }
                        // False when Android took the finger away, for example for the swipe that goes home. That is never an answer.
                        val lifted = drag(down.id, ::follow)
                        // A slow phone can skip straight to where the finger left the glass.
                        if (lifted) currentEvent.changes.firstOrNull { it.id == down.id }?.let(::follow)
                        when (glass.release(speed.calculateVelocity().y / dp, lifted)) {
                            Pull.LET_GO -> { haptics.play(Feeling.LET_GO); letGo() }
                            Pull.FELL_BACK -> Unit
                            Pull.TAPPED -> tap()
                        }
                    }
                },
            if (strong) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            Txt(
                text, if (strong) type(17, 560) else type(15),
                Modifier.padding(top = if (strong) 36.dp else 0.dp, bottom = if (strong) 0.dp else 34.dp + bottom).graphicsLayer {
                    // The words lie in the glass: they move with it, and are gone while it is somewhere else.
                    val off = glass.sunk
                    translationY = off.coerceIn(-60f, 60f) * density
                    alpha = (1 - glass.pulled * 5).coerceIn(0f, 1f) * (1 - (abs(off) - 6) / 40).coerceIn(0f, 1f)
                },
                color = if (strong && enabled) look.ink else look.ink2,
            )
        }
    }
}
