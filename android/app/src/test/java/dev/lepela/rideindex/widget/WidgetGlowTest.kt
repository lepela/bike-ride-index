package dev.lepela.rideindex.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetGlowTest {
    /** 1분에 1도씩 돈다. 한 시간 갱신이면 60도. */
    @Test
    fun phaseAdvancesOneDegreePerMinute() {
        val t0 = 1_700_000_000_000L - (1_700_000_000_000L % (360L * 60_000L)) // 위상 0 인 시각
        assertEquals(0f, glowPhase(t0), 1e-6f)
        assertEquals(1f / 360f, glowPhase(t0 + 60_000L), 1e-6f)
        assertEquals(60f / 360f, glowPhase(t0 + 3_600_000L), 1e-6f)
        assertEquals(0f, glowPhase(t0 + 360L * 60_000L), 1e-6f)
    }

    /** 긴 변이 maxPx 를 넘지 않게 줄이고 비율은 지킨다(RemoteViews 비트맵 크기 제한). */
    @Test
    fun bitmapSizeKeepsRatio() {
        assertEquals(400 to 218, glowBitmapSize(1127, 614, 400))
        assertEquals(300 to 150, glowBitmapSize(300, 150, 400))
        val (w, h) = glowBitmapSize(2000, 10, 400)
        assertEquals(400, w)
        assertTrue(h >= 1)
    }
}
