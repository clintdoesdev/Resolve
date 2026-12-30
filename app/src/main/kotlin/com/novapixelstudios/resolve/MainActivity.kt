package com.novapixelstudios.resolve

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.novapixelstudios.resolve.data.Theme
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.ui.Root
import com.novapixelstudios.resolve.ui.isDark

/** The app draws behind the bars of the system, whose icons follow the theme of the app and not the one of the phone. */
internal fun ComponentActivity.bars(dark: Boolean) {
    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    enableEdgeToEdge(style, style)
}

/** The one activity of the app. Every page is a [Route] inside it. The full alarm has its own, [AlarmActivity]. */
class MainActivity : ComponentActivity() {
    private val graph get() = (application as ResolveApp).graph
    private var asked by mutableStateOf<Route?>(null)
    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // The first frame waits for the plan, but never for longer than a second.
        val latest = SystemClock.uptimeMillis() + 1000
        installSplashScreen().setKeepOnScreenCondition { !ready && SystemClock.uptimeMillis() < latest }
        super.onCreate(savedInstanceState)
        bars(dark = true)
        keepDrawing()
        if (savedInstanceState == null) asked = AppDoors.routeOf(intent)
        setContent {
            val settings by graph.settings.flow.collectAsState()
            LaunchedEffect(settings.theme) { startScreen(settings.theme) }
            val nav = rememberNav(if (graph.settings.now.welcomed) Route.Today else Route.Welcome)
            val dark = isDark(graph) || nav.top.night
            LaunchedEffect(dark) { bars(dark) }
            LaunchedEffect(asked) {
                val to = asked ?: return@LaunchedEffect
                asked = null
                if (!graph.settings.now.welcomed) return@LaunchedEffect
                nav.start(Route.Today)
                nav.go(to)
            }
            Root(graph, nav, onReady = { ready = true }, copyMusts = ::copyToClock)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        asked = AppDoors.routeOf(intent)
    }

    /** The next start opens in the theme that is on now. */
    private fun startScreen(theme: Theme) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        splashScreen.setSplashScreenTheme(
            when (theme) {
                Theme.DARK -> R.style.Theme_Resolve_Start
                Theme.LIGHT -> R.style.Theme_Resolve_Start_Light
                Theme.AUTO -> R.style.Theme_Resolve_Start_Auto
            },
        )
    }

    /** A second alarm in the phone's own Clock app. It rings even when the phone has closed this one. */
    private fun copyToClock(musts: List<Item>) {
        if (!graph.settings.now.clockBackup) return
        val now = graph.now.local()
        for (item in musts) {
            val start = item.start ?: continue
            if (item.day.atTime(start) <= now || item.day != now.toLocalDate()) continue
            val alarm = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, start.hour).putExtra(AlarmClock.EXTRA_MINUTES, start.minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, item.title).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            try { startActivity(alarm) } catch (_: ActivityNotFoundException) { return } catch (_: SecurityException) { return }
        }
    }
}
