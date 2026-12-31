package com.novapixelstudios.resolve.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.novapixelstudios.resolve.planner.Hours
import com.novapixelstudios.resolve.planner.Jar
import com.novapixelstudios.resolve.planner.Quarter
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

enum class Theme { DARK, LIGHT, AUTO }

data class Settings(
    val hours: Hours = Hours(),
    /** Minutes a normal day has room for. */
    val freeMinutes: Int = 360,
    val theme: Theme = Theme.DARK,
    /** Sounds for done, signed and resolved. Alerts always sound, and nothing else ever does. */
    val sound: Boolean = true,
    val vibrate: Boolean = true,
    val name: String = "",
    /** Rings in the morning, three times until someone is up, and opens straight into signing the day. */
    val wakeAlarm: Boolean = false,
    /** The last day whose wake-up alarm was answered. */
    val up: LocalDate? = null,
    /** A plain 520 Hz tone in place of the piano, for heavy sleepers. */
    val plainAlarm: Boolean = false,
    /** Painted glass, for phones that are too slow for the one that bends. Until someone chooses, the app finds out by itself. */
    val plainGlass: Boolean? = null,
    /** The folder for weekly backups, as Android hands it out. */
    val backupFolder: String? = null,
    val lastBackup: Long = 0,
    val welcomed: Boolean = false,
    /** The last week that was reviewed, by its Monday. */
    val reviewed: LocalDate? = null,
    /** Pop-ups that were shown already, by name. */
    val seen: Set<String> = emptySet(),
    /** The user says that "auto start" is on. Android has no way to look it up. */
    val autoStart: Boolean = false,
    /** Half an hour before closing time, once, when a chain of days would end. */
    val eveningSave: Boolean = true,
    /** The quarter whose light the app always has. Without one, the light changes with the quarter. */
    val light: Int? = null,
    val jar: Jar = Jar(),
    /** The code that ends an alarm, for items that ask for it. */
    val stopCode: String? = null,
) {
    /** The quarter whose light the app has on [date], from 1 to 4. */
    fun lightOn(date: LocalDate): Int = light ?: Quarter.of(date).number
}

/**
 * Settings live in storage that opens before the first unlock, because an alarm after a restart has to know the quiet
 * hours. Nothing private is kept here.
 */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.createDeviceProtectedStorageContext().getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val flow: StateFlow<Settings> = state
    val now: Settings get() = state.value

    /** One change at a time: the weekly backup works in the background, and must not undo what someone just switched. */
    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val next = change(state.value)
        write(next)
        state.value = next
    }

    private fun read(): Settings {
        val base = Settings()
        return Settings(
            hours = Hours(
                wake = timeOf(prefs.getInt("wake", base.hours.wake.minuteOfDay)),
                sleep = timeOf(prefs.getInt("sleep", base.hours.sleep.minuteOfDay)),
                close = timeOf(prefs.getInt("close", base.hours.close.minuteOfDay)),
                restDays = daysOf(prefs.getInt("restDays", 0)),
            ),
            freeMinutes = prefs.getInt("freeMinutes", base.freeMinutes),
            theme = named(prefs.getString("theme", null), base.theme),
            sound = prefs.getBoolean("sound", base.sound),
            vibrate = prefs.getBoolean("vibrate", base.vibrate),
            name = prefs.getString("name", null).orEmpty(),
            wakeAlarm = prefs.getBoolean("wakeAlarm", base.wakeAlarm),
            up = prefs.getLong("up", -1).takeIf { it >= 0 }?.let(::dateOf),
            plainAlarm = prefs.getBoolean("plainAlarm", base.plainAlarm),
            // Not "plainGlass": the glass costs less than it did then, so every phone is measured once more.
            plainGlass = if (prefs.contains("simpleGlass")) prefs.getBoolean("simpleGlass", false) else null,
            backupFolder = prefs.getString("backupFolder", null),
            lastBackup = prefs.getLong("lastBackup", 0),
            welcomed = prefs.getBoolean("welcomed", false),
            reviewed = prefs.getLong("reviewed", -1).takeIf { it >= 0 }?.let(::dateOf),
            seen = prefs.getStringSet("seen", emptySet()).orEmpty().toSet(),
            autoStart = prefs.getBoolean("autoStart", false),
            eveningSave = prefs.getBoolean("eveningSave", base.eveningSave),
            light = prefs.getInt("light", 0).takeIf { it in 1..4 },
            jar = Jar(
                on = prefs.getBoolean("jarOn", false), each = prefs.getInt("jarEach", base.jar.each), currency = prefs.getString("jarCurrency", null) ?: base.jar.currency,
                to = prefs.getString("jarTo", null).orEmpty(), since = prefs.getLong("jarSince", -1).takeIf { it >= 0 },
            ),
            stopCode = prefs.getString("stopCode", null),
        )
    }

    private fun write(s: Settings) = prefs.edit {
        putInt("wake", s.hours.wake.minuteOfDay)
        putInt("sleep", s.hours.sleep.minuteOfDay)
        putInt("close", s.hours.close.minuteOfDay)
        putInt("restDays", s.hours.restDays.toBits())
        putInt("freeMinutes", s.freeMinutes)
        putString("theme", s.theme.name)
        putBoolean("sound", s.sound)
        putBoolean("vibrate", s.vibrate)
        putString("name", s.name)
        putBoolean("wakeAlarm", s.wakeAlarm)
        putLong("up", s.up?.toEpochDay() ?: -1)
        putBoolean("plainAlarm", s.plainAlarm)
        s.plainGlass?.let { putBoolean("simpleGlass", it) } ?: remove("simpleGlass")
        putString("backupFolder", s.backupFolder)
        putLong("lastBackup", s.lastBackup)
        putBoolean("welcomed", s.welcomed)
        putLong("reviewed", s.reviewed?.toEpochDay() ?: -1)
        putStringSet("seen", s.seen)
        putBoolean("autoStart", s.autoStart)
        putBoolean("eveningSave", s.eveningSave)
        putInt("light", s.light ?: 0)
        putBoolean("jarOn", s.jar.on)
        putInt("jarEach", s.jar.each)
        putString("jarCurrency", s.jar.currency)
        putString("jarTo", s.jar.to)
        putLong("jarSince", s.jar.since ?: -1)
        putString("stopCode", s.stopCode)
    }
}

/** The part of the settings that travels in a backup. Folders and phone switches stay behind. */
@Serializable
internal data class SettingsRow(
    val wake: Int, val sleep: Int, val close: Int, val restDays: Int, val freeMinutes: Int,
    val theme: String, val sound: Boolean, val vibrate: Boolean, val name: String, val wakeAlarm: Boolean, val plainAlarm: Boolean,
    // Since version 2. Older files do not have them.
    val eveningSave: Boolean = true, val light: Int? = null, val stopCode: String? = null,
    val jarOn: Boolean = false, val jarEach: Int = 1000, val jarCurrency: String = "₦", val jarTo: String = "", val jarSince: Long? = null,
)

internal fun Settings.row() = SettingsRow(
    hours.wake.minuteOfDay, hours.sleep.minuteOfDay, hours.close.minuteOfDay, hours.restDays.toBits(), freeMinutes,
    theme.name, sound, vibrate, name, wakeAlarm, plainAlarm,
    eveningSave, light, stopCode, jar.on, jar.each, jar.currency, jar.to, jar.since,
)

internal fun SettingsRow.over(s: Settings) = s.copy(
    hours = Hours(timeOf(wake), timeOf(sleep), timeOf(close), daysOf(restDays)), freeMinutes = freeMinutes, theme = named(theme, Theme.DARK),
    sound = sound, vibrate = vibrate, name = name, wakeAlarm = wakeAlarm, plainAlarm = plainAlarm, welcomed = true,
    eveningSave = eveningSave, light = light, stopCode = stopCode, jar = Jar(jarOn, jarEach, jarCurrency, jarTo, jarSince),
)
