package dev.lepela.rideindex

import dev.lepela.rideindex.data.DeviceCalculator
import dev.lepela.rideindex.display.DisplayResolver
import dev.lepela.rideindex.display.Origin
import dev.lepela.rideindex.engine.ModelSeries
import dev.lepela.rideindex.engine.PointFeatures
import dev.lepela.rideindex.engine.SlotEval
import dev.lepela.rideindex.engine.windowHours
import dev.lepela.rideindex.model.Published
import dev.lepela.rideindex.model.PublishedSlot
import dev.lepela.rideindex.model.SlotWeather
import dev.lepela.rideindex.ui.copiedMessage
import dev.lepela.rideindex.work.RefreshScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** agy 리뷰(PR #1) 지적에 대한 회귀 테스트. */
class ReviewFixesTest {
    private fun at(h: Int) = LocalDateTime.of(2026, 11, 24, h, 0)

    /** I-3: 시간표 라벨은 창 안의 실제 시각에서 만든다. */
    @Test
    fun windowHoursUsesActualTimes() {
        val s = ModelSeries("kma_vilage", listOf(at(9), at(10)), mapOf("temp" to listOf(1.0, 2.0)))
        assertEquals(listOf("09:00", "10:00"), windowHours(s, at(8), at(10)))
    }

    /** M-3: 0.05mm/h 미만은 「강수 없음」. */
    @Test
    fun tinyPrecipIsNone() {
        val f = PointFeatures(5, 3.0, 3.0, 4.0, 6.0, 0.02, 0.0, 0.05, 0, 0, 5.0, 0.0, 0.0)
        val ev = SlotEval(f, "없음", 100, "높음", null, null)
        assertTrue(DeviceCalculator.summary(ev).startsWith("강수 없음"))
    }

    private fun slot(id: String, date: String, score: Int) = PublishedSlot(
        id = id, date = date, time = if (id == "commute_in") "08:30" else "18:30", score = score, grade = "주의",
        confidence = "보통", summary = "s", ruleScore = score, weather = SlotWeather(iceRisk = "없음"),
    )

    private fun pub(source: String, at: String, date: String) = Published(
        generatedAt = at, run = "am", source = source,
        slots = listOf(slot("commute_in", date, 70), slot("commute_out", date, 71)),
    )

    /** I-7: 「어제 값」은 게시값과 기기 계산 중 더 최근 것에서 고른다. */
    @Test
    fun newestPicksLatestGeneratedAt() {
        val oldPub = pub("claude", "2026-11-19T06:34:00+09:00", "2026-11-19")
        val device = pub("device", "2026-11-24T07:02:00+09:00", "2026-11-24")
        assertEquals(device, DisplayResolver.newest(oldPub, device))
        assertEquals(device, DisplayResolver.newest(null, device))
        assertEquals(oldPub, DisplayResolver.newest(oldPub, null))
    }

    /** I-7: 갱신 시각은 쓰인 출처 중 가장 최근 시각이다. */
    @Test
    fun updatedAtIsLatestOfUsedSources() {
        val today = LocalDate.of(2026, 11, 24)
        val device = Published("2026-11-24T07:02:00+09:00", "device", "device", slots = listOf(slot("commute_in", "2026-11-24", 80)))
        val pm = Published("2026-11-24T17:03:00+09:00", "pm", "claude", slots = listOf(slot("commute_out", "2026-11-24", 66)))
        val d = DisplayResolver.resolve(today, pm, device, null)
        assertEquals(Origin.DEVICE, d.slots[0].origin)
        assertEquals(Origin.CLAUDE, d.slots[1].origin)
        assertEquals("2026-11-24T17:03:00+09:00", d.updatedAt)
    }

    /** I-5: 고정 시각마다 따로 계산한다(07:02 작업이 17:32 작업을 대신하지 않음). */
    @Test
    fun nextRunAtPerFixedTime() {
        val t0702 = LocalTime.of(7, 2)
        val t1732 = LocalTime.of(17, 32)
        assertEquals(LocalDateTime.of(2026, 11, 24, 7, 2), RefreshScheduler.nextRunAt(LocalDateTime.of(2026, 11, 24, 6, 0), t0702))
        assertEquals(LocalDateTime.of(2026, 11, 25, 7, 2), RefreshScheduler.nextRunAt(LocalDateTime.of(2026, 11, 24, 7, 2), t0702))
        assertEquals(LocalDateTime.of(2026, 11, 24, 17, 32), RefreshScheduler.nextRunAt(LocalDateTime.of(2026, 11, 24, 7, 2), t1732))
    }

    /** M-7: 복사 문구는 실제 줄 수를 말한다. */
    @Test
    fun copiedMessageCountsLines() {
        assertEquals("좌표 2줄을 복사했습니다.", copiedMessage("HOME_LAT=1\nHOME_LON=2"))
        assertEquals("좌표 4줄을 복사했습니다.", copiedMessage("a=1\nb=2\nc=3\nd=4"))
    }
}
