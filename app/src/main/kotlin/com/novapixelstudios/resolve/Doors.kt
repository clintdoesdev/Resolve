package com.novapixelstudios.resolve

import android.content.Context
import android.content.Intent
import com.novapixelstudios.resolve.alarm.Alarms
import com.novapixelstudios.resolve.alarm.Doors
import com.novapixelstudios.resolve.planner.Ring
import java.time.LocalDate
import kotlinx.serialization.json.Json

/** Turns what an alert or a widget wants to open into an intent for the right activity. */
class AppDoors(private val context: Context) : Doors {
    override fun alarm(ring: Ring): Intent =
        Alarms.with(Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), ring)

    override fun answer(itemId: Long): Intent = to(Route.Answer(item = itemId))
    override fun focus(itemId: Long): Intent = to(Route.Focus(itemId))
    override fun closeDay(date: LocalDate): Intent = to(Route.Answer(day = date.route))
    override fun sign(): Intent = to(Route.Sign(LocalDate.now().route))
    override fun today(): Intent = to(Route.Today)

    fun to(route: Route): Intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(EXTRA, Json.encodeToString(Route.serializer(), route))

    companion object {
        private const val EXTRA = "open"

        /** The page an intent asks for: from a notification or widget, the launcher's shortcuts, or words shared from another app. */
        fun routeOf(intent: Intent?): Route? = when {
            intent == null -> null
            intent.action == Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.take(200)?.takeIf { it.isNotEmpty() }?.let { Route.Add(text = it) }
            intent.hasExtra(EXTRA) -> intent.getStringExtra(EXTRA)?.let { runCatching { Json.decodeFromString(Route.serializer(), it) }.getOrNull() }
            else -> when (intent.data?.toString()) {
                "resolve:add" -> Route.Add()
                "resolve:sign" -> Route.Sign(LocalDate.now().route)
                else -> null
            }
        }
    }
}
