package com.novapixelstudios.resolve

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.novapixelstudios.resolve.alarm.AlarmHost
import com.novapixelstudios.resolve.alarm.Alarms
import com.novapixelstudios.resolve.alarm.RingerSettings
import com.novapixelstudios.resolve.widgets.Widgets
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

open class ResolveApp : Application(), AlarmHost, RingerSettings {
    /** For work that has to finish even when its screen is gone. If a part of it fails, that is logged, and the alarms go on. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e("RESOLVE", "Work in the background failed", e) })
    open val graph: Graph by lazy { Graph(this) }

    override val alarms: Alarms get() = graph.alarms
    override val plainAlarm: Boolean get() = graph.settings.now.plainAlarm

    override fun onCreate() {
        super.onCreate()
        scope.launch { ready() }
        if (!graph.unlocked) ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    unregisterReceiver(this)
                    scope.launch { ready() }
                }
            },
            IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // An alarm that starts or stops changes what the widgets say.
        scope.launch { alarms.ringing.drop(1).collect { Widgets.refresh(this@ResolveApp) } }
    }

    /**
     * The alarms are set again every time the app starts, in case something cleared them. After a restart that happens once
     * before the phone is unlocked, and once more when it is, to write down what was answered on the lock screen.
     */
    private suspend fun ready() {
        alarms.sync()
        if (!graph.unlocked) return
        shortcuts()
        graph.weekly.ifDue()
    }

    /** A long press on the app's icon: add something, or sign the day. */
    private fun shortcuts() {
        val list = listOf(Triple("add", R.string.new_item, R.drawable.ic_shortcut_add), Triple("sign", R.string.sign_the_day, R.drawable.ic_shortcut_sign))
        for ((id, name, icon) in list) ShortcutManagerCompat.pushDynamicShortcut(
            this,
            ShortcutInfoCompat.Builder(this, id).setShortLabel(getString(name)).setIcon(IconCompat.createWithResource(this, icon))
                .setIntent(Intent(Intent.ACTION_VIEW, Uri.fromParts("resolve", id, null), this, MainActivity::class.java)).build(),
        )
    }
}
