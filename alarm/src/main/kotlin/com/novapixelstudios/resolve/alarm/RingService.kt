package com.novapixelstudios.resolve.alarm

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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ringer = Ringer(this)
        running = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ring = Alarms.ringOf(intent)
        if (ring == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val alarms = alarms
        val saved = alarms.saved()
        val (tag, id, notice) = alarms.notices.of(ring, saved)
        // A foreground notification has no tag, so the service holds a twin that is swapped for the real one below.
        ServiceCompat.startForeground(
            this, HOLD, notice,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED else 0,
        )
        val busy = current?.stage?.takesOver == true && !ring.stage.takesOver
        if (busy) {
            alarms.notices.show(ring, saved)
            return START_NOT_STICKY
        }
        current?.let { old -> if (old.itemId != ring.itemId) alarms.notices.show(old, saved) }
        current = ring
        held = Held(tag, id, ring)
        lock?.takeIf { it.isHeld }?.release()
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "resolve:ring").apply { acquire(HOLD_MS) }
        alarms.sounds(Ringing(ring))
        if (ring.stage.takesOver) {
            val rings = if (ring.stage == Stage.TEST) 1 else Ladder.RINGS
            ringer.rounds(rings, plain = settingsPlain(), onRing = { alarms.sounds(Ringing(ring, it)) }, onEnd = ::finish)
        } else {
            ringer.call(soundOf(ring.stage), onEnd = ::finish)
        }
        return START_NOT_STICKY
    }

    private fun settingsPlain(): Boolean = (applicationContext as? RingerSettings)?.plainAlarm == true

    /** The sound is over. The notification stays, as a normal one. */
    private fun finish() {
        val ring = current
        val h = held
        ringer.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (ring != null && h != null && !answered && ring.stage != Stage.TEST) alarms.notices.show(ring, alarms.saved())
        alarms.sounds(null)
        current = null
        held = null
        answered = false
        stopSelf()
    }

    override fun onDestroy() {
        ringer.stop()
        alarms.sounds(null)
        lock?.takeIf { it.isHeld }?.release()
        running = null
        super.onDestroy()
    }

    private class Held(val tag: String, val id: Int, val ring: Ring)

    private var held: Held? = null
    private var answered = false

    companion object {
        private const val HOLD = 7
        private const val HOLD_MS = 4 * 60_000L

        @Volatile private var running: RingService? = null

        fun intent(context: Context, ring: Ring): Intent = ring.writeTo(Intent(context, RingService::class.java))

        /** Stops the sound now. Whether the item is answered is for the plan to say. */
        fun stop() {
            val service = running ?: return
            service.mainExecutorCompat { service.finish() }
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
