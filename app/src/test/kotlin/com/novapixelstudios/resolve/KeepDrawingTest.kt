package com.novapixelstudios.resolve

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class KeepDrawingTest {
    @Test fun `a window that is drawn is left alone, and one that is not gets a new surface`() = runTest {
        var drawn = 0
        var frozen = false
        var renewed = 0
        val watch = launch {
            watch(ask = { if (!frozen) drawn++ }, drawn = { drawn }) {
                renewed++
                frozen = false
            }
        }
        advanceTimeBy(20_500)
        assertEquals(0, renewed)
        frozen = true
        advanceTimeBy(4_000)
        assertEquals(1, renewed)
        advanceTimeBy(20_000)
        assertEquals(1, renewed)
        watch.cancel()
    }
}
