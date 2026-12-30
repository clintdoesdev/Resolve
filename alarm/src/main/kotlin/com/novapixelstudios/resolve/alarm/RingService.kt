package com.novapixelstudios.resolve.alarm

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.novapixelstudios.resolve.alarm.Alarms.Companion.writeTo
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.planner.Ladder
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Stage

/**
 * Makes the sound. It is a foreground service because Android 17 mutes background sound without one, and it lives only
 * as long as the ringing does. The notification it leaves behind stays until there is an answer.
 */
class RingService : Service() {
    private lateinit var ringer: Ringer
    private var lock: PowerManager.WakeLock? = null
    private var current: Ring? = null

    /** With battery use set to Restricted, Android lets the service start, but may not let it hold on. Its page then tries again. */
    private var refused = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ringer = Ringer(this)
        running = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ring = Alarms.ringOf(intent)
        val alarms = alarms
        val saved = alarms.saved()
        // While a full alarm rings, anything smaller is only shown, and the alarm keeps its place.
        val alarm = current?.takeIf { it.stage.takesOver && ring?.stage?.takesOver != true }
        // The page of an alarm that has asked for the sound itself is open already, and must not be opened by its notification.
        val shown = (alarm ?: ring)?.let { alarms.notices.of(it, saved, over = alarm == null && intent?.getBooleanExtra(SEEN, false) == true) }
        hold(shown?.third ?: alarms.notices.nothing())
        if (alarm != null && ring != null && shown != null) {
            alarms.notices.show(ring, saved)
            return START_NOT_STICKY
        }
        if (ring == null || shown == null) {
            // It was answered in the moment between the alarm and this.
            finish()
            return START_NOT_STICKY
        }
        // The last call of the same item goes when the next one rings.
        alarms.notices.hide(shown.first, shown.second)
        current?.let { old -> if (old.itemId != ring.itemId) alarms.notices.show(old, saved, over = true) }
        current = ring
        lock?.takeIf { it.isHeld }?.release()
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "resolve:ring").apply { acquire(HOLD_MS) }
        alarms.sounds(Ringing(ring))
        if (ring.stage.takesOver) {
            val rings = if (ring.stage == Stage.TEST) 1 else Ladder.RINGS
            ringer.rounds(
                rings, plain = settingsPlain(), voice = alarms.voiceFor(ring, saved),
                onRing = { alarms.sounds(Ringing(ring, it)) }, onVoice = { alarms.sounds(Ringing(ring, it, speaks = true)) }, onEnd = ::finish,
            )
        } else {
            // The next part of a routine is only a hint, so it is a soft one.
            ringer.call(soundOf(ring.stage), gain = if (ring.stage == Stage.NEXT_PART) .5f else 1f, onEnd = ::finish)
        }
        return START_NOT_STICKY
    }

    /**
     * A foreground notification has no tag, so the service holds a twin while it rings. The real one is back when it is over.
     *
     * With battery use set to Restricted, Android 9 to 13 ignore the foreground without a word. The sound plays, but nothing
     * is shown, and it is the notification that opens the alarm's page. So then it is posted by hand.
     */
    private fun hold(notice: Notification) {
        raise(notice)
        if (refused) getSystemService(NotificationManager::class.java).notify(HOLD, notice)
    }

    private fun raise(notice: Notification) {
        ServiceCompat.startForeground(
            this, HOLD, notice,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED else 0,
        )
        // Nothing tells whether Android listened, so it is looked up. An app may still ask this about its own services.
        @Suppress("DEPRECATION")
        refused = getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE).none { it.foreground && it.service.className == RingService::class.java.name }
    }

    private fun settingsPlain(): Boolean = (applicationContext as? RingerSettings)?.plainAlarm == true

    /** The sound is over. The notification stays, as a normal one. */
    private fun finish() {
        val ring = current
        ringer.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(HOLD)
        if (ring != null && ring.stage != Stage.TEST) {
            val saved = alarms.saved()
            if (ring.stage != Stage.NEXT_PART && !alarms.isSettled(ring, saved)) alarms.notices.show(ring, saved, over = true)
        }
        alarms.sounds(null)
        current = null
        stopSelf()
    }

    override fun onDestroy() {
        // Android may end it before the ringing is over. What it was about stays in the list.
        if (current != null) finish()
        ringer.stop()
        alarms.sounds(null)
        lock?.takeIf { it.isHeld }?.release()
        running = null
        super.onDestroy()
    }

    companion object {
        internal const val HOLD = 7
        private const val HOLD_MS = 4 * 60_000L
        private const val SEEN = "seen"

        @Volatile private var running: RingService? = null

        /** [seen] is for when the page of the alarm is on the screen already. */
        fun intent(context: Context, ring: Ring, seen: Boolean = false): Intent = ring.writeTo(Intent(context, RingService::class.java)).putExtra(SEEN, seen)

        /** Stops the sound now. Whether the item is answered is for the plan to say. */
        fun stop() {
            val service = running ?: return
            service.mainExecutorCompat { service.finish() }
        }

        /**
         * Tries again now that the page of the alarm is on the screen. True when Android lets the service hold on, so the sound
         * goes on when the page is left. The notification for it is a quiet one: one that opens the page would open it again,
         * right after it was closed.
         */
        fun holdOn(): Boolean {
            val service = running?.takeIf { it.refused } ?: return true
            val ring = service.current ?: return true
            service.alarms.run { notices.of(ring, saved(), over = true) }?.let { service.raise(it.third) }
            return !service.refused
        }

        private fun Context.mainExecutorCompat(block: () -> Unit) = android.os.Handler(mainLooper).post(block)

        internal fun soundOf(stage: Stage): Sound = when (stage) {
            Stage.CALL -> Sound.CALL
            Stage.CALL_AGAIN, Stage.THIRD_CALL -> Sound.CALL_AGAIN
            Stage.TIME_UP -> Sound.TIME_UP
            else -> Sound.HEADS_UP
        }
    }
}

/** The one alarm setting the service needs, readable before the first unlock. */
interface RingerSettings {
    val plainAlarm: Boolean
}
