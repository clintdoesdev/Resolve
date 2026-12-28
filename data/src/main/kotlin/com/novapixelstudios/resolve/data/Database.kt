package com.novapixelstudios.resolve.data

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Update
import androidx.room3.Upsert
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow

/** How far a target has come. */
data class Sum(val targetId: Long, val total: Double)

/** The day an item was moved to. */
data class Copy(val fromId: Long, val day: Long)

@Dao
internal interface Tables {
    // goals
    @Upsert suspend fun put(row: GoalRow): Long
    @Upsert suspend fun put(row: TargetRow): Long
    @Upsert suspend fun put(row: StepRow): Long
    @Query("SELECT * FROM goal ORDER BY id") fun goals(): Flow<List<GoalRow>>
    @Query("SELECT * FROM target ORDER BY year, quarter, id") fun targets(): Flow<List<TargetRow>>
    @Query("SELECT * FROM step ORDER BY id") fun steps(): Flow<List<StepRow>>
    @Query("SELECT * FROM goal ORDER BY id") suspend fun allGoals(): List<GoalRow>
    @Query("SELECT * FROM target ORDER BY id") suspend fun allTargets(): List<TargetRow>
    @Query("SELECT * FROM step ORDER BY id") suspend fun allSteps(): List<StepRow>
    @Query("SELECT * FROM goal WHERE id = :id") suspend fun goal(id: Long): GoalRow?
    @Query("SELECT * FROM target WHERE id = :id") suspend fun target(id: Long): TargetRow?
    @Query("SELECT * FROM step WHERE id = :id") suspend fun step(id: Long): StepRow?
    @Query("DELETE FROM goal WHERE id = :id") suspend fun deleteGoal(id: Long)
    @Query("DELETE FROM target WHERE id = :id") suspend fun deleteTarget(id: Long)
    @Query("DELETE FROM step WHERE id = :id") suspend fun deleteStep(id: Long)

    // progress
    @Insert suspend fun add(row: GainRow): Long
    @Query("SELECT * FROM gain ORDER BY day, id") fun gains(): Flow<List<GainRow>>
    @Query("SELECT * FROM gain ORDER BY id") suspend fun allGains(): List<GainRow>
    @Query("SELECT targetId, SUM(amount) AS total FROM gain GROUP BY targetId") fun sums(): Flow<List<Sum>>
    @Query("SELECT targetId, SUM(amount) AS total FROM gain GROUP BY targetId") suspend fun allSums(): List<Sum>
    @Query("DELETE FROM gain WHERE itemId = :itemId") suspend fun deleteGainsOf(itemId: Long)
    @Query("DELETE FROM gain WHERE stepId = :stepId AND itemId IS NULL") suspend fun deleteFinishOf(stepId: Long)
    @Query("DELETE FROM gain WHERE targetId = :targetId") suspend fun deleteGainsOfTarget(targetId: Long)

    // days
    @Upsert suspend fun put(row: DayRow)
    @Query("SELECT * FROM day WHERE date = :date") fun day(date: Long): Flow<DayRow?>
    @Query("SELECT * FROM day WHERE date = :date") suspend fun oneDay(date: Long): DayRow?
    @Query("SELECT * FROM day WHERE date BETWEEN :from AND :to ORDER BY date") fun days(from: Long, to: Long): Flow<List<DayRow>>
    @Query("SELECT * FROM day ORDER BY date") suspend fun allDays(): List<DayRow>
    @Query("SELECT MIN(date) FROM day WHERE signedAt IS NOT NULL") fun firstSigned(): Flow<Long?>

    // items
    @Insert suspend fun add(row: ItemRow): Long
    @Update suspend fun update(row: ItemRow)
    @Query("SELECT * FROM item WHERE id = :id") suspend fun item(id: Long): ItemRow?
    @Query("SELECT * FROM item WHERE id = :id") fun watch(id: Long): Flow<ItemRow?>
    @Query("DELETE FROM item WHERE id = :id") suspend fun deleteItem(id: Long)
    @Query("SELECT * FROM item WHERE day = :day ORDER BY start IS NULL, start, id") fun items(day: Long): Flow<List<ItemRow>>
    @Query("SELECT * FROM item WHERE day = :day ORDER BY start IS NULL, start, id") suspend fun itemsOn(day: Long): List<ItemRow>
    @Query("SELECT * FROM item WHERE day BETWEEN :from AND :to ORDER BY day, start IS NULL, start, id") fun itemsBetween(from: Long, to: Long): Flow<List<ItemRow>>
    @Query("SELECT o.id AS fromId, c.day AS day FROM item o JOIN item c ON c.id = o.movedTo WHERE o.day BETWEEN :from AND :to") fun copies(from: Long, to: Long): Flow<List<Copy>>
    @Query("SELECT * FROM item WHERE state = 'RUNNING' ORDER BY startedAt DESC") suspend fun running(): List<ItemRow>
    @Query("SELECT * FROM item WHERE state = 'RUNNING' ORDER BY pausedAt IS NOT NULL, startedAt DESC LIMIT 1") fun watchRunning(): Flow<ItemRow?>
    @Query("SELECT * FROM item WHERE state IN ('OPEN', 'RUNNING') AND day < :before ORDER BY day, start IS NULL, start, id") fun leftOpen(before: Long): Flow<List<ItemRow>>
    @Query("SELECT * FROM item WHERE state IN ('OPEN', 'RUNNING') AND day BETWEEN :from AND :to") suspend fun openBetween(from: Long, to: Long): List<ItemRow>
    @Query("SELECT * FROM item ORDER BY id") suspend fun allItems(): List<ItemRow>
    @Query("SELECT COUNT(*) FROM item WHERE stepId = :stepId") suspend fun countOf(stepId: Long): Int

    // proof
    @Upsert suspend fun put(row: ProofRow)
    @Query("SELECT * FROM proof WHERE itemId = :itemId") fun proof(itemId: Long): Flow<ProofRow?>
    @Query("SELECT * FROM proof") fun proofs(): Flow<List<ProofRow>>
    @Query("SELECT * FROM proof") suspend fun allProofs(): List<ProofRow>
    @Query("DELETE FROM proof WHERE itemId = :itemId") suspend fun deleteProof(itemId: Long)

    // the alarm log
    @Insert suspend fun add(row: RingRow): Long
    @Query("SELECT * FROM ring ORDER BY due DESC, id DESC LIMIT :limit") fun rings(limit: Int): Flow<List<RingRow>>
    @Query("SELECT * FROM ring ORDER BY id") suspend fun allRings(): List<RingRow>
    @Query("SELECT MAX(rang) FROM ring WHERE itemId = :itemId") suspend fun lastRing(itemId: Long): Long?
    @Query("UPDATE ring SET answeredAt = :at, answer = :answer WHERE itemId = :itemId AND answeredAt IS NULL") suspend fun answerRings(itemId: Long, at: Long, answer: String)
    @Query("UPDATE ring SET answeredAt = :at, answer = :answer WHERE id = (SELECT MAX(id) FROM ring WHERE stage = :stage) AND answeredAt IS NULL") suspend fun answerStage(stage: String, at: Long, answer: String)
    @Query("DELETE FROM ring WHERE due < :before") suspend fun forgetRings(before: Long)

    // restoring a backup
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreGoals(rows: List<GoalRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreTargets(rows: List<TargetRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreSteps(rows: List<StepRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreDays(rows: List<DayRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreItems(rows: List<ItemRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreProofs(rows: List<ProofRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreGains(rows: List<GainRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun restoreRings(rows: List<RingRow>)
    @Query("DELETE FROM goal") suspend fun clearGoals()
    @Query("DELETE FROM target") suspend fun clearTargets()
    @Query("DELETE FROM step") suspend fun clearSteps()
    @Query("DELETE FROM day") suspend fun clearDays()
    @Query("DELETE FROM item") suspend fun clearItems()
    @Query("DELETE FROM proof") suspend fun clearProofs()
    @Query("DELETE FROM gain") suspend fun clearGains()
    @Query("DELETE FROM ring") suspend fun clearRings()
}

@Database(
    entities = [GoalRow::class, TargetRow::class, StepRow::class, DayRow::class, ItemRow::class, ProofRow::class, GainRow::class, RingRow::class],
    version = 1,
)
internal abstract class ResolveDatabase : RoomDatabase() {
    internal abstract fun tables(): Tables

    companion object {
        fun open(context: Context): ResolveDatabase =
            Room.databaseBuilder<ResolveDatabase>(context, "resolve.db").start()

        fun inMemory(context: Context): ResolveDatabase =
            Room.inMemoryDatabaseBuilder<ResolveDatabase>(context).start()

        private fun Builder<ResolveDatabase>.start() =
            setDriver(AndroidSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
    }
}
