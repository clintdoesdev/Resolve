package com.novapixelstudios.resolve

import android.database.sqlite.SQLiteFullException
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.planner.RuleBroken
import com.novapixelstudios.resolve.ui.Shell
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShellTest {
    private val shell = Shell(ApplicationProvider.getApplicationContext<TestApp>().graph, Nav(listOf(Route.Today)), LensDriver(calm = true), CoroutineScope(Dispatchers.Unconfined))

    @Test fun `what could not be saved is said, and nothing breaks`() = runBlocking<Unit> {
        assertTrue(shell.did { })
        assertEquals(null, shell.notice)
        assertFalse(shell.did { throw SQLiteFullException() })
        assertEquals("That was not saved. The phone may be full", shell.notice?.text)
        shell.act { throw RuleBroken("That day has three musts already") }.join()
        assertEquals("That day has three musts already", shell.notice?.text)
    }
}
