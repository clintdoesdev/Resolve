package com.novapixelstudios.resolve.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * Keeps the phone awake until [work] is done. Android allows about ten seconds, and this takes a fraction of one. If it
 * fails, that is logged and the app stays up, because an alarm may be ringing in it.
 */
private fun BroadcastReceiver.work(work: suspend () -> Unit) {
    val result = goAsync()
    scope.launch {
        try {
            work()
        } catch (e: Exception) {
            Log.e("RESOLVE", "Work in the background failed", e)
        } finally {
            result.finish()
        }
    }
}

/** Where every alarm arrives. */
class RingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ring = Alarms.ringOf(intent) ?: return
        work { context.alarms.rang(ring) }
    }
}

/** The buttons on a notification. They work on the lock screen, without unlocking. */
class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarms = context.alarms
        if (intent.action == NOT_NOW) return alarms.notices.hideSave()
        val id = intent.getLongExtra("item", -1).takeIf { it >= 0 } ?: return
        work {
            when (intent.action) {
                START -> alarms.start(id)
                LATER -> alarms.later(id)
                DONE -> alarms.done(id)
                MORE -> alarms.more(id)
                NEXT -> alarms.nextPart(id)
                PAUSE -> alarms.pause(id, true)
                GO_ON -> alarms.pause(id, false)
            }
        }
    }

    companion object {
        const val START = "start"
        const val LATER = "later"
        const val DONE = "done"
        const val MORE = "more"
        const val NEXT = "next"
        const val PAUSE = "pause"
        const val GO_ON = "go-on"
        const val NOT_NOW = "not-now"
    }
}

/** Android drops every alarm at shutdown, and the clock can jump. Both are handled the same way: set everything again. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in EXPECTED) work { context.alarms.sync() }
    }

    private companion object {
        val EXPECTED = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
