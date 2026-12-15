package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NewsRefreshSchedulerTest {
    @Test
    fun periodicRefreshUsesFifteenMinuteIntervalAndInitialDelay() {
        assertEquals(15, NewsRefreshScheduler.REFRESH_INTERVAL_MINUTES)
        assertEquals(15, NewsRefreshScheduler.INITIAL_DELAY_MINUTES)
    }
}
