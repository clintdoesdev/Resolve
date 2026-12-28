package com.novapixelstudios.resolve.alarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** Something on the phone that can stop an alarm. */
enum class Switch { NOTIFICATIONS, EXACT, FULL_SCREEN, BATTERY, VOLUME, DO_NOT_DISTURB, AUTO_START }

data class Check(val switch: Switch, val ok: Boolean)

/** Looks at every setting that can silence an alarm, and knows the page where each one is fixed. */
class Health(private val context: Context) {
    private val notices = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val app = Uri.fromParts("package", context.packageName, null)

    /** Phones that close apps in the background unless they are allowed to start by themselves. Nobody can look this up from inside an app. */
    val needsAutoStart: Boolean = Build.MANUFACTURER.lowercase() in STRICT || Build.BRAND.lowercase() in STRICT

    /** The most important first: without notifications there is nothing to see at all. */
    fun checks(autoStartDone: Boolean): List<Check> = buildList {
        add(Check(Switch.NOTIFICATIONS, notificationsOn()))
        add(Check(Switch.BATTERY, context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)))
        if (needsAutoStart) add(Check(Switch.AUTO_START, autoStartDone))
        add(Check(Switch.EXACT, Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()))
        add(Check(Switch.FULL_SCREEN, Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notices.canUseFullScreenIntent()))
        add(Check(Switch.VOLUME, audio.getStreamVolume(AudioManager.STREAM_ALARM) * 2 >= audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)))
        add(Check(Switch.DO_NOT_DISTURB, notices.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_NONE))
    }

    private fun notificationsOn(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        listOf(Notices.CALLS, Notices.ALARMS).all { notices.getNotificationChannel(it)?.importance != NotificationManager.IMPORTANCE_NONE }

    /** The volume can be fixed right here. */
    fun raiseVolume() = audio.setStreamVolume(AudioManager.STREAM_ALARM, (audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) * .8f).toInt(), AudioManager.FLAG_SHOW_UI)

    /** The pages to try, best one first. Phones differ, and the last one exists everywhere. */
    fun pages(switch: Switch): List<Intent> = buildList {
        when (switch) {
            Switch.NOTIFICATIONS -> add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            Switch.EXACT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app))
            Switch.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) add(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app))
            Switch.BATTERY -> add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            Switch.VOLUME -> add(Intent(Settings.ACTION_SOUND_SETTINGS))
            Switch.DO_NOT_DISTURB -> add(Intent("android.settings.ZEN_MODE_SETTINGS"))
            Switch.AUTO_START -> AUTO_START.forEach { (pkg, name) -> add(Intent().setComponent(ComponentName(pkg, name))) }
        }
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }

    private companion object {
        val STRICT = setOf("infinix", "tecno", "itel", "transsion", "xiaomi", "redmi", "poco", "oppo", "realme", "vivo", "iqoo", "huawei", "honor", "oneplus")

        /** The "auto start" pages of phone makers that hide it. Makers move these, so a page that is gone is skipped. */
        val AUTO_START = listOf(
            "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity",
            "com.transsion.phonemanager" to "com.itel.autobootmanager.activity.AutoBootMgrActivity",
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        )
    }
}
