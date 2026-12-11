package dev.lepela.rideindex.ui

import dev.lepela.rideindex.model.ModelHours
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

private val KST: ZoneId = ZoneId.of("Asia/Seoul")
private val WEEKDAYS = listOf("월", "화", "수", "목", "금", "토", "일")

/** "12월 11일 금요일" */
fun koreanDate(d: LocalDate): String = "${d.monthValue}월 ${d.dayOfMonth}일 ${WEEKDAYS[d.dayOfWeek.value - 1]}요일"

/** ISO 시각을 KST "HH:mm" 으로. 읽을 수 없으면 null. */
fun clockOf(iso: String?): String? = iso?.let {
    runCatching {
        val t = OffsetDateTime.parse(it).atZoneSameInstant(KST).toLocalTime()
        "%02d:%02d".format(t.hour, t.minute)
    }.getOrNull()
}

private val MODEL_NAMES = mapOf(
    "ecmwf_ifs025" to "ECMWF",
    "gfs_seamless" to "GFS",
    "icon_seamless" to "ICON",
    "jma_seamless" to "JMA",
    "ukmo_seamless" to "UKMO",
    "kma_vilage" to "기상청",
)

fun shortModelName(id: String): String = MODEL_NAMES[id] ?: id

/** 시간표에 그릴 모델. 값이 없는 모델은 빼고 이름순. */
fun visibleModels(models: Map<String, ModelHours>): List<Pair<String, ModelHours>> =
    models.filter { it.value.hours.isNotEmpty() }.toSortedMap().toList()

/** 위젯 차선 점선 10칸 중 칠할 칸 수(반올림). */
fun laneDashes(score: Int?): Int = ((score ?: 0).coerceIn(0, 100) + 5) / 10

/** 게이지 채움 비율 0..1. */
fun gaugeFraction(score: Int?): Float = (score ?: 0).coerceIn(0, 100) / 100f

/** 출퇴근 시각이 지났는지(지난 슬롯은 흐리게 그린다). */
fun isPassed(slotId: String, now: LocalTime): Boolean =
    now.isAfter(if (slotId == "commute_in") LocalTime.of(8, 30) else LocalTime.of(18, 30))

/** 위젯 테두리 색을 고를 슬롯: 지나지 않은 출퇴근이 먼저, 둘 다 지났으면 첫 슬롯(출근). */
fun focusSlotId(ids: List<String>, now: LocalTime): String? =
    ids.firstOrNull { !isPassed(it, now) } ?: ids.firstOrNull()
