package dev.lepela.rideindex

import dev.lepela.rideindex.data.DeviceCalculator
import dev.lepela.rideindex.data.OpenMeteo
import dev.lepela.rideindex.display.DisplayResolver
import dev.lepela.rideindex.engine.PointFeatures
import dev.lepela.rideindex.engine.SlotEval
import dev.lepela.rideindex.engine.loadRules
import dev.lepela.rideindex.model.Published
import dev.lepela.rideindex.work.RefreshScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** agy 재리뷰(PR #1 수정분) 지적에 대한 회귀 테스트. */
class RereviewFixesTest {
    private fun text(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val rules by lazy { loadRules(text("rules.json")) }
    private val models = listOf("ecmwf_ifs025", "gfs_seamless", "icon_seamless", "jma_seamless")

    /** N-6: 시각을 읽을 수 없는 쪽보다 읽을 수 있는 쪽을 고른다. */
    @Test
    fun newestPrefersParsableTime() {
        val bad = Published(generatedAt = "x", run = "am", source = "claude")
        val good = Published(generatedAt = "2026-11-24T07:02:00+09:00", run = "device", source = "device")
        assertEquals(good, DisplayResolver.newest(bad, good))
        assertEquals(good, DisplayResolver.newest(good, bad))
    }

    /** N-7: 한 지점이라도 계산에 쓰인 모델은 modelsUsed 에 넣는다(Python 과 같게). */
    @Test
    fun modelsUsedIncludesModelUsedAtOnePoint() {
        val all = OpenMeteo.parse(text("openmeteo_seoul.json"), models)
        val p = DeviceCalculator.compute(LocalDate.of(2026, 11, 24), mapOf("home" to all, "work" to all.take(3)), rules)!!
        assertEquals(models, p.modelsUsed)
    }

    /** N-5: 하한이 규칙 점수를 누르면 floorApplied 를 표시하고 ruleScore 는 하한 적용 기준 점수다. */
    @Test
    fun slotReportsFloorWhenRuleExceedsCap() {
        val f = PointFeatures(4, 1.5, 1.0, 0.5, 3.0, 0.0, 0.0, 0.0, 0, 0, 5.0, 0.0, 0.0)
        val s = DeviceCalculator.slotFrom("commute_in", "2026-11-24", "08:30", SlotEval(f, "낮음", 80, "높음", 59, "ice"), emptyMap(), rules)
        assertEquals(59, s.score)
        assertEquals(59, s.ruleScore)
        assertEquals("ice", s.floorApplied)
        val under = DeviceCalculator.slotFrom("commute_in", "2026-11-24", "08:30", SlotEval(f, "없음", 30, "낮음", 39, "snow"), emptyMap(), rules)
        assertNull(under.floorApplied)
    }

    /** N-2: 고정 시각 작업은 실행 중 자기 예약을 KEEP 으로 덮지 않도록 구분한다. */
    @Test
    fun fixedRunIsTagged() {
        assertTrue(RefreshScheduler.isFixedRun(setOf(RefreshScheduler.FIXED_TAG, "x")))
        assertFalse(RefreshScheduler.isFixedRun(setOf("dev.lepela.rideindex.work.RefreshWorker")))
    }
}
