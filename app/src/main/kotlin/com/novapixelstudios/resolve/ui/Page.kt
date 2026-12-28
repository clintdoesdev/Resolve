package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.TopBar

/** The bottom of the screen that the system keeps for itself. */
@Composable
fun bottomInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * A page: one column that scrolls, and at most one big button at the bottom that never moves from under the thumb.
 *
 * [tabs] leaves room for the tab bar.
 */
@Composable
fun Page(
    tabs: Boolean = false,
    gap: Dp = 16.dp,
    scroll: ScrollState = rememberScrollState(),
    align: Alignment.Horizontal = Alignment.Start,
    foot: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val look = LocalLook.current
    val density = LocalDensity.current
    var footHeight by remember { mutableStateOf(0.dp) }
    val bottom = bottomInset()
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime), Alignment.TopCenter) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .widthIn(max = 560.dp).fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = if (tabs) 122.dp + bottom else if (foot != null) footHeight + 12.dp else 28.dp + bottom),
            Arrangement.spacedBy(gap), align, content,
        )
        if (foot != null) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, .34f to look.bg.copy(alpha = .86f), 1f to look.bg))
                .onSizeChanged { footHeight = with(density) { it.height.toDp() } }
                .widthIn(max = 560.dp).padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 20.dp + bottom),
            Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally, foot,
        )
    }
}

/** The top of every page that is not a tab: a way back, and the name of the page. */
@Composable
fun BackBar(title: String, sub: String? = null, close: Boolean = false, onBack: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    val shell = LocalShell.current
    TopBar(title, sub = sub, start = {
        RoundButton(if (close) Icons.Close else Icons.ChevronLeft, if (close) "Close" else "Back", iconSize = 22.dp) {
            shell.sound.play(com.novapixelstudios.resolve.design.Sound.TAP)
            if (onBack != null) onBack() else shell.nav.back()
        }
    }, end = end)
}
