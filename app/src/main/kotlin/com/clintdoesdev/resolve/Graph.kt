package com.clintdoesdev.resolve

import android.content.Context
import android.os.UserManager
import com.clintdoesdev.resolve.alarm.Alarms
import com.clintdoesdev.resolve.alarm.Health
import com.clintdoesdev.resolve.data.Backups
import com.clintdoesdev.resolve.data.Now
import com.clintdoesdev.resolve.data.PlanFile
import com.clintdoesdev.resolve.data.SettingsStore
import com.clintdoesdev.resolve.data.Store
import com.clintdoesdev.resolve.design.Haptics
import com.clintdoesdev.resolve.design.SoundKit
import com.clintdoesdev.resolve.widgets.Widgets

/**
 * Everything the app is made of, wired by hand. There is no framework here because there is nothing to frame: one store,
 * one set of alarms, one sound kit.
 *
 * The database is opened on first use. After a restart the app can run before the first unlock, and then only the
 * settings and the plan file are readable.
 */
class Graph(
    private val context: Context,
    val now: Now = Now(),
    val settings: SettingsStore = SettingsStore(context),
    private val open: (Context, SettingsStore, Now) -> Store = Store.Companion::open,
) {
    val store: Store by lazy {
        open(context, settings, now).also {
            it.changed = {
                alarms.sync()
                Widgets.refresh(context)
            }
        }
    }
    val alarms: Alarms by lazy { Alarms(context, settings, PlanFile(context, now), now, AppDoors(context)) { store } }
    val backups: Backups by lazy { Backups(context, store) }
    val weekly: Weekly by lazy { Weekly(context, settings, now) { backups } }
    val health: Health by lazy { Health(context) }
    val haptics: Haptics by lazy { Haptics(context) { settings.now.vibrate } }
    val sound: SoundKit by lazy { SoundKit(context, haptics) { settings.now.sound } }

    /** This phone can not keep up with the glass that bends. What someone chose by hand stays. */
    fun plainGlass() { if (settings.now.plainGlass == null) settings.update { it.copy(plainGlass = true) } }

    val unlocked: Boolean get() = context.getSystemService(UserManager::class.java).isUserUnlocked
}
