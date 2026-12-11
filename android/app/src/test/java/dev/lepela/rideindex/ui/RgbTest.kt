package dev.lepela.rideindex.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RgbTest {
    @Test
    fun hueWrapsAround() {
        assertEquals(0f, rgbHue(0f, 0f), 1e-4f)
        assertEquals(180f, rgbHue(0.5f, 0f), 1e-4f)
        assertEquals(60f, rgbHue(0.5f, 240f), 1e-4f) // (180 + 240) % 360
        assertEquals(0f, rgbHue(1f, 0f), 1e-4f)
    }

    @Test
    fun ringHuesAreEvenAndClosed() {
        val hues = ringHues(phase = 0f, steps = 6)
        assertEquals(7, hues.size) // 처음 색으로 닫는다
        assertEquals(listOf(0f, 60f, 120f, 180f, 240f, 300f, 0f), hues)
    }

    @Test
    fun ringHuesShiftWithPhase() {
        assertEquals(90f, ringHues(phase = 0.25f, steps = 4).first(), 1e-4f)
    }
}
