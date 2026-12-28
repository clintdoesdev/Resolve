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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Haptics
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pull
import com.novapixelstudios.resolve.design.SoundKit
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The part of the glass that shows at the bottom of the screen, and the only place it can be pulled from.
 *
 * Pulling it is a promise, so it asks for a little effort. A screen reader or a switch gets a plain button that does the
 * same thing.
 */
@Composable
fun Dome(
    text: String, glass: LensDriver, sound: SoundKit, haptics: Haptics, modifier: Modifier = Modifier, strong: Boolean = false, enabled: Boolean = true,
    onTap: () -> Unit = {}, onLetGo: () -> Unit,
) {
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    val letGo by rememberUpdatedState(onLetGo)
    val tap by rememberUpdatedState(onTap)
    val bottom = bottomInset()

    fun hush(ms: Int) = scope.launch {
        for (i in 9 downTo 0) { sound.fade(i / 10f); delay(ms / 10L) }
    }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(
            modifier.fillMaxWidth().height(176.dp + bottom)
                .semantics {
                    role = Role.Button
                    contentDescription = text
                    onClick { if (enabled) { glass.letGo(); letGo() }; true }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    val dp = density
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val speed = VelocityTracker()
                        // The finger is followed on the screen, not in this box, because the box is only the bottom of it.
                        glass.grab(down.position.x / dp, down.position.y / dp)
                        sound.sing()
                        speed.addPosition(down.uptimeMillis, down.position)
                        var passed = false
                        drag(down.id) { change ->
                            speed.addPosition(change.uptimeMillis, change.position)
                            val v = speed.calculateVelocity()
                            glass.pullTo(change.position.x / dp, change.position.y / dp, v.x / dp, v.y / dp)
                            sound.bend(glass.pulled)
                            val past = glass.pulled > LensDriver.ENOUGH
                            if (past && !passed) haptics.play(Feeling.PASS)
                            passed = past
                            change.consume()
                        }
                        when (glass.release(speed.calculateVelocity().y / dp)) {
                            Pull.LET_GO -> { hush(300); haptics.play(Feeling.LET_GO); letGo() }
                            Pull.FELL_BACK -> hush(700)
                            Pull.TAPPED -> { hush(400); tap() }
                        }
                    }
                },
            if (strong) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            Txt(
                text, if (strong) type(17, 560) else type(15),
                Modifier.padding(top = if (strong) 36.dp else 0.dp, bottom = if (strong) 0.dp else 34.dp + bottom).graphicsLayer { alpha = 1 - (glass.pulled * 5).coerceIn(0f, 1f) },
                color = if (strong) look.ink else look.ink2,
            )
        }
    }
}
