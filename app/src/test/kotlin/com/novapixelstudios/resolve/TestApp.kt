package com.novapixelstudios.resolve

import com.novapixelstudios.resolve.data.Now
import com.novapixelstudios.resolve.data.Store
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/** A clock that only moves when a test moves it. */
class FakeNow(@Volatile var time: LocalDateTime) : Now() {
    override fun ms(): Long = time.toInstant(ZoneOffset.UTC).toEpochMilli()
    override fun zone(): ZoneId = ZoneOffset.UTC
}

/** The whole app over a database in memory and a clock that stands still. */
class TestApp : ResolveApp() {
    val now = FakeNow(Seed.today.atTime(16, 22))
    override val graph: Graph by lazy { Graph(this, now, open = { context, settings, clock -> Store.inMemory(context, settings, clock) }) }

    /** The next test gets a new app in the same process, so this one has to be done with its work first. */
    override fun onTerminate() {
        super.onTerminate()
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        graph.store.close()
    }
}
