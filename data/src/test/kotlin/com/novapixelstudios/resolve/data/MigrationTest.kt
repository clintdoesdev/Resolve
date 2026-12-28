package com.novapixelstudios.resolve.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.Stop
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Someone who has the first version of the app keeps everything when the new one is installed over it. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val day = LocalDate.of(2026, 12, 28)

    /** The database as version [n] of the app made it, from the schema that is kept in the repo. */
    private fun old(n: Int, fill: SQLiteDatabase.() -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/com.novapixelstudios.resolve.data.ResolveDatabase/$n.json").readText()).jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath("resolve.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                val table = entity.getValue("tableName").jsonPrimitive.content
                fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table))
                run(entity.getValue("createSql").jsonPrimitive.content)
                entity["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.version = n
            db.fill()
        }
    }

    @Test
    fun `version 1 becomes version 2 and nothing is lost`() = runBlocking {
        val d = day.toEpochDay()
        old(1) {
            execSQL("INSERT INTO goal VALUES (1, 'Half marathon', 'To finish what I start', 2027, 'ACTIVE')")
            execSQL("INSERT INTO target VALUES (4, 1, '36 runs', 36, 'runs', 2027, 1, ${d + 4}, ${d + 93}, 'ACTIVE')")
            execSQL("INSERT INTO step VALUES (7, 4, 'Run 5 km', 40, 42, 390, 1, 'RELENTLESS', 'NUMBER', 'km', 'EACH_TIME', $d, NULL, NULL, 0)")
            execSQL("INSERT INTO day VALUES ($d, 360, 1000, 2000, 0)")
            execSQL("INSERT INTO item VALUES (9, $d, 'Run 5 km', 390, 40, 1, 'RELENTLESS', 'DONE', NULL, 0, 7, NULL, NULL, 0, NULL, 1000, NULL, 0, 0, 2000, 36)")
            execSQL("INSERT INTO item VALUES (10, $d, 'Pay the bill', NULL, 10, 0, 'FIRM', 'MOVED', 'BLOCKED', 0, NULL, NULL, 11, 0, NULL, NULL, NULL, 0, 0, 2000, NULL)")
            execSQL("INSERT INTO item VALUES (11, ${d + 1}, 'Pay the bill', NULL, 10, 0, 'FIRM', 'OPEN', NULL, 1, NULL, 10, NULL, 0, NULL, NULL, NULL, 0, 0, NULL, NULL)")
            execSQL("INSERT INTO gain VALUES (1, 4, 9, 7, $d, 1)")
        }
        val store = Store.open(context, SettingsStore(context), FakeNow(day.plusDays(1).atTime(9, 0)))
        try {
            val items = store.items(day).first()
            assertEquals(listOf(State.DONE, State.MOVED), items.map { it.state })
            assertEquals(36, items[0].tookMinutes)
            assertEquals(Reason.BLOCKED, items[1].reason)
            assertEquals(Stop.SWIPE, items[0].stop)
            assertTrue(items.all { it.parts.isEmpty() && it.bigDay == null })
            val aim = store.aims().first().single()
            assertEquals(1.0, aim.done)
            assertEquals("Run 5 km", aim.steps.single().title)
            assertNull(aim.goal.voice)
            assertEquals(1, store.history(day.plusDays(1)).first().chain.now)
            // And the new things work in it.
            store.add(Item(day = day.plusDays(1), title = "Morning", stop = Stop.STEPS))
            assertEquals(Stop.STEPS, store.items(day.plusDays(1)).first().single { it.title == "Morning" }.stop)
            store.writeLetter(2027, "Hello")
            assertEquals("Hello", store.year(2027).first().letter)
        } finally {
            store.close()
            context.deleteDatabase("resolve.db")
        }
    }
}
