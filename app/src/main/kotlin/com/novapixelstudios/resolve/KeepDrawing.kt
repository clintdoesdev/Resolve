package com.novapixelstudios.resolve

import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android 10 waits half a second for room to draw the next picture. When there is none by then, which happens to a slow phone
 * that has just woken up, it gives up on the window for good: the last picture stays, and nothing on it moves any more.
 * Older versions wait for as long as it takes, and newer ones help themselves. The page of an alarm can not have that, so
 * this asks for a picture every now and then. When none is drawn, Android has to hand out a new surface.
 */
internal fun ComponentActivity.keepDrawing() {
    if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q) return
    val page = window.decorView
    var drawn = 0
    page.viewTreeObserver.addOnDrawListener { drawn++ }
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.RESUMED) {
            watch(ask = page::invalidate, drawn = { drawn }) {
                Log.w("RESOLVE", "Android gave up on this window, so it gets a new surface")
                // Nothing in it is new, but setting it makes Android lay the window out again, surface and all.
                window.attributes = window.attributes
            }
        }
    }
}

/** Asks for a picture every two seconds, and calls [renew] when there was none a second later. */
internal suspend fun watch(ask: () -> Unit, drawn: () -> Int, renew: () -> Unit) {
    while (true) {
        delay(1000)
        val before = drawn()
        ask()
        delay(1000)
        if (drawn() == before) renew()
    }
}
