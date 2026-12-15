package com.atlasosint.app

import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.LooperMode
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ForegroundRefreshSessionTest {
    @Test
    fun eachForegroundEntryRefreshesImmediatelyAndRestartsTheFixedTimer() {
        val interval = TimeUnit.MINUTES.toMillis(15)
        var refreshCount = 0
        val ticker = ForegroundRefreshTicker(
            Handler(Looper.getMainLooper()), interval
        ) { refreshCount++ }
        val session = ForegroundRefreshSession(ticker) { refreshCount++ }
        val mainLooper = shadowOf(Looper.getMainLooper())

        session.start()
        assertEquals(1, refreshCount)
        mainLooper.idleFor(14, TimeUnit.MINUTES)
        assertEquals(1, refreshCount)
        mainLooper.idleFor(1, TimeUnit.MINUTES)
        assertEquals(2, refreshCount)

        session.stop()
        mainLooper.idleFor(30, TimeUnit.MINUTES)
        assertEquals(2, refreshCount)

        session.start()
        assertEquals(3, refreshCount)
        mainLooper.idleFor(14, TimeUnit.MINUTES)
        assertEquals(3, refreshCount)
        mainLooper.idleFor(1, TimeUnit.MINUTES)
        assertEquals(4, refreshCount)

        session.stop()
    }

    @Test
    fun repeatedStartReplacesTimerWithoutAddingAnotherImmediateRefresh() {
        val interval = TimeUnit.MINUTES.toMillis(15)
        var refreshCount = 0
        val ticker = ForegroundRefreshTicker(
            Handler(Looper.getMainLooper()), interval
        ) { refreshCount++ }
        val session = ForegroundRefreshSession(ticker) { refreshCount++ }
        val mainLooper = shadowOf(Looper.getMainLooper())

        session.start()
        mainLooper.idleFor(5, TimeUnit.MINUTES)
        session.start()
        assertEquals(2, refreshCount)
        mainLooper.idleFor(10, TimeUnit.MINUTES)
        assertEquals(2, refreshCount)
        mainLooper.idleFor(5, TimeUnit.MINUTES)
        assertEquals(3, refreshCount)

        session.stop()
    }
}
