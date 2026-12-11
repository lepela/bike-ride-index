package dev.lepela.rideindex.work

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class RefreshSchedulerTest {
    private fun t(d: Int, h: Int, m: Int) = LocalDateTime.of(2026, 11, d, h, m)

    @Test
    fun nextRun() {
        assertEquals(t(24, 7, 2), RefreshScheduler.nextRun(t(24, 6, 0)))
        assertEquals(t(24, 17, 32), RefreshScheduler.nextRun(t(24, 7, 2)))
        assertEquals(t(25, 7, 2), RefreshScheduler.nextRun(t(24, 17, 32)))
        assertEquals(t(25, 7, 2), RefreshScheduler.nextRun(t(24, 23, 59)))
    }
}
