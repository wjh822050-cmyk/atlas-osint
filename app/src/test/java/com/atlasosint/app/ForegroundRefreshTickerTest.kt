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
class ForegroundRefreshTickerTest {
    @Test
    fun timerStopsWithActivityAndStartsFreshIntervalAfterForegroundReentry() {
        val intervalMillis = TimeUnit.MINUTES.toMillis(15)
        var ticks = 0
        val ticker = ForegroundRefreshTicker(
            Handler(Looper.getMainLooper()),
            intervalMillis
        ) { ticks++ }
        val mainLooper = shadowOf(Looper.getMainLooper())

        ticker.start()
        mainLooper.idleFor(14, TimeUnit.MINUTES)
        assertEquals(0, ticks)

        ticker.stop()
        mainLooper.idleFor(2, TimeUnit.MINUTES)
        assertEquals(0, ticks)

        ticker.start()
        mainLooper.idleFor(14, TimeUnit.MINUTES)
        assertEquals(0, ticks)
        mainLooper.idleFor(1, TimeUnit.MINUTES)
        assertEquals(1, ticks)

        ticker.stop()
        mainLooper.idleFor(30, TimeUnit.MINUTES)
        assertEquals(1, ticks)
    }

    @Test
    fun startingTwiceDoesNotCreateDuplicateTimers() {
        var ticks = 0
        val ticker = ForegroundRefreshTicker(
            Handler(Looper.getMainLooper()),
            TimeUnit.MINUTES.toMillis(15)
        ) { ticks++ }
        val mainLooper = shadowOf(Looper.getMainLooper())

        ticker.start()
        mainLooper.idleFor(5, TimeUnit.MINUTES)
        ticker.start()
        mainLooper.idleFor(10, TimeUnit.MINUTES)
        assertEquals(0, ticks)
        mainLooper.idleFor(5, TimeUnit.MINUTES)
        assertEquals(1, ticks)

        ticker.stop()
    }

    @Test
    fun callbackFailureDoesNotStopTheNextFixedInterval() {
        var ticks = 0
        var failures = 0
        val ticker = ForegroundRefreshTicker(
            Handler(Looper.getMainLooper()),
            TimeUnit.MINUTES.toMillis(15),
            onTickFailure = { failures++ }
        ) {
            ticks++
            if (ticks == 1) throw IllegalStateException("simulated refresh failure")
        }
        val mainLooper = shadowOf(Looper.getMainLooper())

        ticker.start()
        mainLooper.idleFor(15, TimeUnit.MINUTES)
        assertEquals(1, ticks)
        assertEquals(1, failures)

        mainLooper.idleFor(15, TimeUnit.MINUTES)
        assertEquals(2, ticks)
        assertEquals(1, failures)
        ticker.stop()
    }
}
