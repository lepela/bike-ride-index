package dev.lepela.rideindex.data

import dev.lepela.rideindex.engine.LatLon
import dev.lepela.rideindex.engine.ModelWindow
import dev.lepela.rideindex.engine.RuleEngine
import dev.lepela.rideindex.engine.Rules
import dev.lepela.rideindex.engine.SlotEval
import dev.lepela.rideindex.engine.ModelSeries
import dev.lepela.rideindex.engine.buildModelWindows
import dev.lepela.rideindex.engine.windowBounds
import dev.lepela.rideindex.engine.windowHours
import dev.lepela.rideindex.model.ModelHours
import dev.lepela.rideindex.model.PrecipRange
import dev.lepela.rideindex.model.Published
import dev.lepela.rideindex.model.PublishedSlot
import dev.lepela.rideindex.model.SlotWeather
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * 게시값이 없을 때 기기 안에서 규칙 점수를 계산한다. Claude 는 거치지 않는다.
 * 창·결빙·하한 계산은 pipeline/bri/__main__.py prepare + publish.final_slot 과 같다.
 */
object DeviceCalculator {
    private val KST = ZoneId.of("Asia/Seoul")

    /** 두 지점의 Open-Meteo 를 받아 계산한다. 실패하면 null. */
    suspend fun fetchAndCompute(today: LocalDate, home: LatLon, work: LatLon, rules: Rules): Published? {
        val h = OpenMeteo.fetch(home.lat, home.lon, rules.openmeteoModels) ?: return null
        val w = OpenMeteo.fetch(work.lat, work.lon, rules.openmeteoModels) ?: return null
        return compute(today, mapOf("home" to h, "work" to w), rules)
    }

    /** 쓸 수 있는 모델이 rules.minModels 미만인 슬롯이 있으면 null(100점을 만들지 않는다). */
    fun compute(today: LocalDate, series: Map<String, List<ModelSeries>>, rules: Rules): Published? {
        val slots = listOf("commute_in", "commute_out").map { id ->
            val conf = rules.slots.getValue(id)
            val points = mutableMapOf<String, Map<String, ModelWindow>>()
            val hourly = mutableMapOf<String, Map<String, ModelHours>>()
            for ((point, range) in conf.points) {
                val (start, end) = windowBounds(today, range.first, range.second)
                val windows = buildModelWindows(series[point].orEmpty(), start, end)
                points[point] = windows
                // 라벨은 창 안의 실제 시각에서 만든다(발표 시각에 따라 시작이 늦은 출처가 있다).
                val hoursByModel = series[point].orEmpty().associate { it.model to windowHours(it, start, end) }
                hourly[point] = windows.mapValues { (model, w) ->
                    ModelHours(hoursByModel[model].orEmpty(), w.temp, w.precip, w.snowfall, w.pty)
                }
            }
            val ev = RuleEngine.evaluateSlot(points, rules)
            if (ev.features.nModels < rules.minModels) return null
            slotFrom(id, today.toString(), conf.time, ev, hourly, rules)
        }
        // 한 지점이라도 계산에 쓰인 모델(pipeline/bri/__main__.py 와 같다)
        val used = rules.openmeteoModels.filter { m -> series.values.any { list -> list.any { it.model == m } } }
        return Published(
            generatedAt = ZonedDateTime.now(KST).withNano(0).toOffsetDateTime().toString(),
            run = "device",
            source = "device",
            modelsUsed = used,
            slots = slots,
        )
    }

    private fun Double?.r1(): Double? = this?.let { (it * 10).roundToInt() / 10.0 }

    /** 평가 결과를 게시 슬롯 형식으로. pipeline/bri/publish.py final_slot(Claude 없음)과 같다. */
    fun slotFrom(
        id: String, date: String, time: String, ev: SlotEval,
        hourly: Map<String, Map<String, ModelHours>>, rules: Rules,
    ): PublishedSlot {
        val (score, lowered) = RuleEngine.applyFloor(ev.ruleScore, ev.floorCap, ev.floorLabel)
        val cap = ev.floorCap
        val floorApplied = if (cap != null && (lowered != null || ev.ruleScore > cap)) ev.floorLabel else null
        val f = ev.features
        return PublishedSlot(
            id = id, date = date, time = time, score = score,
            grade = RuleEngine.grade(score, rules),
            confidence = ev.confidence,
            summary = summary(ev),
            reasons = listOf("기기에서 규칙으로 계산", "결빙 위험 ${ev.iceRisk}"),
            ruleScore = score, // 하한을 적용한 기준 점수(Claude 없음이라 최종 점수와 같다)
            floorApplied = floorApplied,
            weather = SlotWeather(
                tempC = f.tempC.r1(), apparentC = f.apparentC.r1(),
                precipMmH = PrecipRange(f.precipMin.r1(), f.precipMax.r1()),
                snowModels = f.snowModels, iceRisk = ev.iceRisk, gustMs = f.gustMs.r1(),
            ),
            weatherByModel = hourly,
        )
    }

    /** pipeline/bri/publish.py rule_summary 와 같은 형식. */
    fun summary(ev: SlotEval): String {
        val f = ev.features
        val parts = mutableListOf<String>()
        val pm = f.precipMedian
        parts += if (pm == null || pm < 0.05) "강수 없음" else String.format(java.util.Locale.US, "강수 %.1fmm/h", pm)
        if (f.snowModels > 0) parts += "적설 예보 모델 ${f.snowModels}개"
        parts += "결빙 ${ev.iceRisk}"
        (f.apparentC ?: f.tempC)?.let { parts += String.format(java.util.Locale.US, "체감 %.0f°C", it) }
        return parts.joinToString(" · ").take(60)
    }
}
