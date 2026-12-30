package com.novapixelstudios.resolve

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.novapixelstudios.resolve.alarm.Alarms
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.ui.AlarmScreen
import com.novapixelstudios.resolve.ui.isDark

/** The full alarm. It lights the screen and shows over the lock screen, and works before the first unlock after a restart. */
class AlarmActivity : ComponentActivity() {
    private val graph get() = (application as ResolveApp).graph
    private var ring by mutableStateOf<Ring?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        bars(dark = true)
        ring = Alarms.ringOf(intent)
        val due = ring ?: return finish()
        if (savedInstanceState == null) graph.alarms.soundHere(due)
        setContent {
            val dark = isDark(graph)
            LaunchedEffect(dark) { bars(dark) }
            // Back does not answer an alarm. It only takes the sound away.
            BackHandler { graph.alarms.silence() }
            ring?.let { AlarmScreen(graph, it, onOpen = ::open, onClose = ::finish) }
        }
    }

    override fun onResume() {
        super.onResume()
        graph.alarms.holdOn()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ring = Alarms.ringOf(intent) ?: ring
    }

    /** The volume keys silence the round, the way they do for a call. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (graph.alarms.ringing.value != null) {
                graph.alarms.silence()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Goes on in the app. That is behind the lock, so the phone asks to be unlocked first. */
    private fun open(route: Route) {
        graph.alarms.silence()
        val go = {
            startActivity(AppDoors(this).to(route))
            finish()
        }
        val guard = getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked) return go()
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = go()
        })
    }
}
