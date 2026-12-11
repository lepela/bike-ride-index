package dev.lepela.rideindex.ui

import dev.lepela.rideindex.model.ModelHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DisplayFormatTest {
    @Test
    fun koreanDateWithWeekday() {
        assertEquals("12월 11일 금요일", koreanDate(LocalDate.of(2026, 12, 11)))
        assertEquals("1월 4일 월요일", koreanDate(LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun clockFromIso() {
        assertEquals("14:08", clockOf("2026-12-11T14:08:57+09:00"))
        assertEquals("07:02", clockOf("2026-12-10T22:02:00Z")) // KST 로 바꾼다
        assertNull(clockOf("x"))
        assertNull(clockOf(null))
    }

    @Test
    fun shortModelNames() {
        assertEquals(
            listOf("ECMWF", "GFS", "ICON", "JMA", "기상청", "other_model"),
            listOf("ecmwf_ifs025", "gfs_seamless", "icon_seamless", "jma_seamless", "kma_vilage", "other_model")
                .map(::shortModelName),
        )
    }

    /** 값이 없는 모델은 시간표에서 뺀다(예: 오후에 발표된 기상청 예보는 그날 아침 시각이 없다). */
    @Test
    fun hidesModelsWithoutHours() {
        val models = mapOf(
            "kma_vilage" to ModelHours(),
            "icon_seamless" to ModelHours(hours = listOf("08:00"), temp = listOf(1.0)),
            "ecmwf_ifs025" to ModelHours(hours = listOf("08:00"), temp = listOf(2.0)),
        )
        assertEquals(listOf("ecmwf_ifs025", "icon_seamless"), visibleModels(models).map { it.first })
    }

    @Test
    fun laneDashesFromScore() {
        assertEquals(0, laneDashes(null))
        assertEquals(0, laneDashes(0))
        assertEquals(6, laneDashes(59))
        assertEquals(10, laneDashes(100))
        assertEquals(1, laneDashes(5))
    }

    @Test
    fun gaugeFractionClamps() {
        assertEquals(0f, gaugeFraction(null))
        assertEquals(0.59f, gaugeFraction(59), 1e-6f)
        assertEquals(1f, gaugeFraction(140))
    }

    /** 지금 시각 기준으로 지난 출퇴근인지. */
    @Test
    fun passedCommute() {
        assertEquals(false, isPassed("commute_in", LocalTime.of(8, 30)))
        assertEquals(true, isPassed("commute_in", LocalTime.of(8, 31)))
        assertEquals(false, isPassed("commute_out", LocalTime.of(14, 0)))
        assertEquals(true, isPassed("commute_out", LocalTime.of(18, 31)))
    }

    /** 위젯 테두리 색을 고를 슬롯: 지나지 않은 출퇴근이 먼저, 둘 다 지났으면 출근. */
    @Test
    fun focusSlotIdByTime() {
        val ids = listOf("commute_in", "commute_out")
        assertEquals("commute_in", focusSlotId(ids, LocalTime.of(7, 0)))
        assertEquals("commute_out", focusSlotId(ids, LocalTime.of(14, 0)))
        assertEquals("commute_in", focusSlotId(ids, LocalTime.of(21, 0)))
        assertNull(focusSlotId(emptyList(), LocalTime.of(7, 0)))
    }
}
