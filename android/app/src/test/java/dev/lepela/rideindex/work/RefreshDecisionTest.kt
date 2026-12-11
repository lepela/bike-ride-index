package dev.lepela.rideindex.work

import dev.lepela.rideindex.work.RefreshScheduler.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** agy 2차 재리뷰 S-1·S-2. */
class RefreshDecisionTest {
    /** S-1: 검증(VALIDATED)이 없어도 인터넷이 되고 캡티브 포털이 아니면 온라인으로 본다. */
    @Test
    fun usableInternetIgnoresValidation() {
        assertTrue(RefreshScheduler.usableInternet(hasInternet = true, captivePortal = false))
        assertFalse(RefreshScheduler.usableInternet(hasInternet = true, captivePortal = true))
        assertFalse(RefreshScheduler.usableInternet(hasInternet = false, captivePortal = false))
    }

    /** S-1: 사용자가 누른 갱신은 판정과 상관없이 바로 시도한다. */
    @Test
    fun manualRefreshAlwaysTries() {
        assertEquals(Action.REFRESH, RefreshScheduler.decide(setOf(RefreshScheduler.MANUAL_TAG), online = false))
    }

    /** S-2: 연결 복구 작업이 다시 오프라인을 만나면 자기 재예약 대신 재시도한다. */
    @Test
    fun onlineRetryRunRetriesWhenOffline() {
        assertEquals(Action.RETRY, RefreshScheduler.decide(setOf(RefreshScheduler.ONLINE_TAG), online = false))
    }

    @Test
    fun otherRunsDeferWhenOfflineAndRefreshWhenOnline() {
        assertEquals(Action.DEFER, RefreshScheduler.decide(setOf(RefreshScheduler.FIXED_TAG), online = false))
        assertEquals(Action.DEFER, RefreshScheduler.decide(emptySet(), online = false))
        assertEquals(Action.REFRESH, RefreshScheduler.decide(setOf(RefreshScheduler.ONLINE_TAG), online = true))
        assertEquals(Action.REFRESH, RefreshScheduler.decide(emptySet(), online = true))
    }
}
