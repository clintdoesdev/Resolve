package com.novapixelstudios.resolve.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.novapixelstudios.resolve.Graph
import com.novapixelstudios.resolve.Nav
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.asDate
import com.novapixelstudios.resolve.data.Theme
import com.novapixelstudios.resolve.design.Backdrop
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LensBox
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.Lit
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.MarbleLayer
import com.novapixelstudios.resolve.design.Mood
import com.novapixelstudios.resolve.design.NavBar
import com.novapixelstudios.resolve.design.NoticeHost
import com.novapixelstudios.resolve.design.ResolveTheme
import com.novapixelstudios.resolve.design.Tab
import com.novapixelstudios.resolve.guide.PopUps
import com.novapixelstudios.resolve.guide.spot
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Stop
import com.novapixelstudios.resolve.route
import kotlinx.coroutines.delay

private val Focus = CubicBezierEasing(.2f, .8f, .2f, 1f)
private val Tabs = listOf(Tab(Icons.Sun, "Today"), Tab(Icons.Calendar, "Calendar"), Tab(Icons.Target, "Goals"), Tab(Icons.Bars, "Insights"))

@Composable
fun isDark(graph: Graph): Boolean {
    val settings by graph.settings.flow.live(graph.settings.now)
    return when (settings.theme) {
        Theme.DARK -> true
        Theme.LIGHT -> false
        Theme.AUTO -> isSystemInDarkTheme()
    }
}

/** The light of this quarter, or the one that was chosen. */
@Composable
fun lightNow(graph: Graph): Light {
    val settings by graph.settings.flow.live(graph.settings.now)
    return Light.of(settings.lightOn(graph.now.today()))
}

/** The whole app: what it knows, and the theme with the light of the quarter. */
@Composable
fun Root(graph: Graph, nav: Nav, onReady: () -> Unit = {}, copyMusts: (List<Item>) -> Unit = {}) = ResolveTheme(isDark(graph) || nav.top.night) {
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val settings by graph.settings.flow.live(graph.settings.now)
    val glass = remember { LensDriver(calm, onSlow = graph::plainGlass) }
    val shell = remember { Shell(graph, nav, glass, scope) }

    shell.copyMusts = copyMusts
    LaunchedEffect(Unit) { glass.run() }
    LaunchedEffect(Unit) { graph.store.aims().collect { shell.aims = it; onReady() } }
    LaunchedEffect(shell.today) { graph.store.history(shell.today).collect { shell.history = it } }
    Clock(shell)
    FirstOpenOfTheYear(shell)
    FirstOpenOfTheQuarter(shell)

    // A page about another quarter has the light of that one.
    val light = shell.lamps.lastOrNull()?.light ?: Light.of(settings.lightOn(shell.today))
    glass.accent = light
    Lit(light) {
        CompositionLocalProvider(LocalShell provides shell, LocalClock provides graph.now) { Everything(shell, settings.plainGlass == true) }
    }
}

/** The light in the room, the pages, the glass that bends them, and what lies on top of the glass. */
@Composable
private fun Everything(shell: Shell, plain: Boolean) = BoxWithConstraints(Modifier.fillMaxSize().background(LocalLook.current.bg)) {
    val glass = shell.glass
    val page = shell.nav.top
    val bottom = bottomInset()
    glass.resize(maxWidth.value, maxHeight.value, bottom.value)
    Place(shell)
    LensBox(glass.lens, Modifier.fillMaxSize(), plain = plain) {
        Backdrop(moodOf(page))
        // The first light is a page about the sky, and that stays while the sun is pulled up.
        Box(if (page == Route.FirstLight) Modifier.fillMaxSize() else Modifier.fillMaxSize().pullFade(glass)) { Pages(shell) }
        MarbleLayer(glass)
    }
    OnTop(shell)
    for (layer in shell.over) key(layer) { layer.content(this) }
    Bottom(shell, Modifier.align(Alignment.BottomCenter))
    PopUps(shell)
    NoticeHost(shell.notice, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 20.dp, vertical = 12.dp)) { shell.notice = null }
}

/** Follows the clock to the minute, and catches up when the app comes back. */
@Composable
private fun Clock(shell: Shell) {
    LifecycleResumeEffect(shell) {
        shell.now = shell.graph.now.local()
        onPauseOrDispose { }
    }
    LaunchedEffect(shell) {
        while (true) {
            shell.now = shell.graph.now.local()
            delay(60_000 - shell.graph.now.ms() % 60_000)
        }
    }
}

private fun moodOf(page: Route): Mood = when (page) {
    is Route.Focus -> Mood.FOCUS
    is Route.Resolved, Route.Streak, Route.Spares, is Route.Milestones -> Mood.CALM
    Route.FirstLight -> Mood.BLACK
    else -> if (page.night) Mood.NIGHT else Mood.BASE
}

/**
 * While the glass is pulled up, the page under it steps back a little and shows through it. Once it is let go, it flies over
 * the page, and the page goes out of focus behind it.
 */
fun Modifier.pullFade(glass: LensDriver): Modifier = graphicsLayer {
    val q = (glass.pulled * 1.7f).coerceIn(0f, 1f)
    val gone = glass.gone * glass.gone
    alpha = (1 - .30f * q) * (1 - gone)
    translationY = -10.dp.toPx() * q
    val blur = 10.dp.toPx() * gone * gone
    renderEffect = if (blur > .5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurEffect(blur, blur, TileMode.Decal) else null
}

/** Buttons on the way of the glass make room for it. */
fun Modifier.makeRoom(glass: LensDriver): Modifier = graphicsLayer { alpha = 1 - (glass.pulled * 2.6f).coerceIn(0f, 1f) }

/** The old page loses focus, the new one finds it. A page on its way out no longer takes a touch. */
@Composable
private fun InFocus(page: Route, content: @Composable () -> Unit) {
    val shell = LocalShell.current
    val turn = LocalNavAnimatedContentScope.current.transition
    val calm = LocalCalm.current
    val focus = turn.animateFloat({
        when {
            calm -> tween(1)
            targetState == EnterExitState.Visible -> tween(460, delayMillis = 130, easing = Focus)
            else -> tween(150, easing = EaseIn)
        }
    }, label = "focus") { if (it == EnterExitState.Visible) 1f else 0f }
    val sharp by focus
    val coming = turn.targetState == EnterExitState.Visible
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            // The glass took it away already, so it does not come back to leave.
            alpha = if (!coming && shell.swept == page) 0f else sharp
            val soft = 1 - sharp
            val blur = soft * (if (coming) 12.dp else 9.dp).toPx()
            renderEffect = if (blur > .5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurEffect(blur, blur, TileMode.Decal) else null
            if (coming) translationY = soft * 10.dp.toPx() else { scaleX = 1 - soft * .015f; scaleY = scaleX }
        }.then(if (coming) Modifier else Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } }),
    ) { CompositionLocalProvider(LocalSharp provides focus) { content() } }
}

@Composable
private fun Pages(shell: Shell) {
    val nav = shell.nav
    val still = EnterTransition.None togetherWith ExitTransition.None
    NavDisplay(
        backStack = nav.stack,
        onBack = { nav.back() },
        transitionSpec = { still },
        popTransitionSpec = { still },
        predictivePopTransitionSpec = { still },
        entryProvider = { page -> NavEntry(page) { InFocus(it) { PageOf(it) } } },
    )
    BackHandler(enabled = nav.stack.size == 1 && nav.top != Route.Today && nav.top != Route.Welcome) { nav.back() }
}

@Composable
private fun PageOf(page: Route) = when (page) {
    Route.Welcome -> WelcomePage()
    Route.SetUp -> SetUpPage()
    Route.Today -> TodayPage()
    Route.Calendar -> CalendarPage()
    Route.Goals -> GoalsPage()
    Route.Insights -> InsightsPage()
    is Route.Sign -> SignPage(page.day.asDate)
    is Route.Pick -> PickPage(page.day.asDate)
    is Route.Focus -> FocusPage(page.item)
    is Route.ProofOf -> ProofPage(page.item)
    is Route.Answer -> AnswerPage(page.item, page.day?.asDate)
    is Route.Resolved -> ResolvedPage(page.day.asDate)
    Route.Rough -> RoughPage()
    is Route.Add -> AddPage(page.item, page.day?.asDate, page.text)
    is Route.GoalPage -> GoalPage(page.target)
    is Route.GoalForm -> GoalFormPage(page.target, page.goal, page.quarter, page.year)
    is Route.StepForm -> StepFormPage(page.target, page.step)
    is Route.Review -> ReviewPage(page.target)
    Route.Week -> WeekPage()
    is Route.Turn -> TurnPage(page.opening)
    is Route.CloseQuarter -> CloseQuarterPage(Quarter(page.year, page.quarter))
    is Route.PlanQuarter -> PlanQuarterPage(Quarter(page.year, page.quarter))
    Route.QuarterLight -> QuarterLightPage()
    Route.BestHours -> BestHoursPage()
    Route.Coins -> JarPage()
    is Route.BigDays -> BigDaysPage(page.first)
    is Route.BigDayForm -> BigDayFormPage(page.id)
    is Route.Two -> TwoPage(page.item)
    is Route.Voice -> VoicePage(page.goal)
    Route.StopCode -> StopCodePage()
    is Route.TryStop -> TryStopPage(Stop.entries.firstOrNull { it.name == page.stop } ?: Stop.SWIPE)
    Route.Record -> RecordPage()
    Route.Streak -> StreakPage()
    Route.Activity -> ActivityPage()
    Route.Spares -> SparesPage()
    is Route.Milestones -> MilestonesPage(page.days)
    Route.Eve -> EvePage()
    Route.FirstLight -> FirstLightPage()
    is Route.YearBook -> YearBookPage(page.year)
    is Route.Letter -> LetterPage(page.year)
    is Route.YearGoals -> YearGoalsPage(page.year)
    is Route.YearSign -> YearSignPage(page.year, page.keep, page.carry, page.leave)
    Route.Settings -> SettingsPage()
    Route.DayShape -> DayShapePage()
    is Route.AlarmCheck -> AlarmCheckPage(page.first)
    Route.AlarmLog -> AlarmLogPage()
    Route.Sounds -> SoundsPage()
    Route.BackupPage -> BackupsPage()
    Route.About -> AboutPage()
}

/** Sends the glass to where the page needs it. Pages that move it themselves are left alone. */
@Composable
private fun Place(shell: Shell) {
    val page = shell.nav.top
    LaunchedEffect(page) {
        when {
            page.placesGlass -> Unit
            page is Route.Sign -> shell.glass.waitBelow()
            else -> shell.glass.hide()
        }
    }
}

/** What has to stay sharp: the label on the dome, and the clock inside the lens. */
@Composable
private fun OnTop(shell: Shell) = when (val page = shell.nav.top) {
    Route.Welcome -> WelcomeOnTop()
    is Route.Sign -> SignOnTop(page.day.asDate)
    is Route.Focus -> FocusOnTop(page.item)
    else -> Unit
}

/** The tab bar, with a soft fade under it so a list never ends in a hard line. */
@Composable
private fun Bottom(shell: Shell, modifier: Modifier) {
    val look = LocalLook.current
    val nav = shell.nav
    val tab = Route.tabs.indexOf(nav.top)
    val shown by animateFloatAsState(if (tab >= 0) 1f else 0f, spring(dampingRatio = .8f, stiffness = 320f), label = "tabs")
    if (shown < .01f && tab < 0) return
    val inset = bottomInset()
    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(130.dp + inset).graphicsLayer { alpha = shown.coerceIn(0f, 1f) }
                .background(Brush.verticalGradient(0f to Color.Transparent, .88f to look.bg.copy(alpha = .92f))),
        )
        NavBar(
            Tabs, tab, "Add something",
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).padding(bottom = 16.dp + inset).graphicsLayer { translationY = (1 - shown) * 140.dp.toPx() },
            tabAt = { Modifier.spot("tab-${Tabs[it].name}") }, addAt = Modifier.spot("add"),
            onTab = {
                if (it != tab) {
                    shell.tick()
                    nav.go(Route.tabs[it])
                }
            },
            onAdd = {
                nav.go(Route.Add(day = shell.today.route))
            },
        )
    }
}
