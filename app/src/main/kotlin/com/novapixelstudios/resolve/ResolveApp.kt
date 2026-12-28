package com.novapixelstudios.resolve

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.novapixelstudios.resolve.alarm.AlarmHost
import com.novapixelstudios.resolve.alarm.Alarms
import com.novapixelstudios.resolve.alarm.RingerSettings
import com.novapixelstudios.resolve.widgets.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

open class ResolveApp : Application(), AlarmHost, RingerSettings {
    /** For work that has to finish even when its screen is gone. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    open val graph: Graph by lazy { Graph(this) }

    override val alarms: Alarms get() = graph.alarms
    override val plainAlarm: Boolean get() = graph.settings.now.plainAlarm

    override fun onCreate() {
        super.onCreate()
        // The alarms are set again every time the app starts, in case something cleared them.
        scope.launch {
            alarms.sync()
            if (graph.unlocked) {
                shortcuts()
                graph.weekly.ifDue()
            }
        }
        // An alarm that starts or stops changes what the widgets say.
        scope.launch { alarms.ringing.drop(1).collect { Widgets.refresh(this@ResolveApp) } }
    }

    /** A long press on the app's icon: add something, or sign the day. */
    private fun shortcuts() {
        val list = listOf(Triple("add", R.string.new_item, R.drawable.ic_shortcut_add), Triple("sign", R.string.sign_the_day, R.drawable.ic_shortcut_sign))
        ShortcutManagerCompat.setDynamicShortcuts(
            this,
            list.map { (id, name, icon) ->
                ShortcutInfoCompat.Builder(this, id).setShortLabel(getString(name)).setIcon(IconCompat.createWithResource(this, icon))
                    .setIntent(Intent(Intent.ACTION_VIEW, Uri.fromParts("resolve", id, null), this, MainActivity::class.java)).build()
            },
        )
    }
}
