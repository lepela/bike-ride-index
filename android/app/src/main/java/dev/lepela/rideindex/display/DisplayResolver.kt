package dev.lepela.rideindex.display

import dev.lepela.rideindex.model.Published
import dev.lepela.rideindex.model.PublishedSlot
import java.time.LocalDate

enum class Origin(val label: String) { CLAUDE("Claude"), RULE("규칙"), DEVICE("자체 계산"), NONE("데이터 없음") }

data class DisplaySlot(
    val id: String,
    val time: String,
    val score: Int?,
    val grade: String?,
    val summary: String,
    val origin: Origin,
    val stale: Boolean,
    val source: PublishedSlot? = null,
)

data class WidgetDisplay(val slots: List<DisplaySlot>, val updatedAt: String?)

/**
 * 슬롯마다 표시할 값을 고른다(설계 6.2절).
 * 1) 게시값의 오늘 슬롯 → 2) 기기 계산의 오늘 슬롯 → 3) 마지막으로 알던 값(어제 값) → 4) 없음
 */
object DisplayResolver {
    private val SLOTS = listOf("commute_in" to "08:30", "commute_out" to "18:30")

    private fun origin(source: String) = when (source) {
        "claude" -> Origin.CLAUDE
        "rule" -> Origin.RULE
        "device" -> Origin.DEVICE
        else -> Origin.RULE
    }

    private fun Published.slot(id: String) = slots.firstOrNull { it.id == id }

    private fun instant(p: Published) =
        runCatching { java.time.OffsetDateTime.parse(p.generatedAt).toInstant() }.getOrNull()

    /** 두 값 중 generatedAt 이 더 최근인 것. 한쪽만 시각을 읽을 수 있으면 그쪽, 둘 다 못 읽으면 a. */
    fun newest(a: Published?, b: Published?): Published? {
        if (a == null) return b
        if (b == null) return a
        val ia = instant(a)
        val ib = instant(b)
        return when {
            ia == null && ib == null -> a
            ia == null -> b
            ib == null -> a
            ib.isAfter(ia) -> b
            else -> a
        }
    }

    private fun parse(s: String) = runCatching { java.time.OffsetDateTime.parse(s).toInstant() }.getOrNull()

    /** 더 최근 시각 문자열. 한쪽만 읽을 수 있으면 그쪽. */
    private fun later(cur: String?, next: String): String {
        if (cur == null) return next
        val c = parse(cur)
        val n = parse(next)
        return when {
            c == null && n != null -> next
            n == null -> cur
            n.isAfter(c) -> next
            else -> cur
        }
    }

    fun resolve(today: LocalDate, published: Published?, device: Published?, lastKnown: Published?): WidgetDisplay {
        val day = today.toString()
        var updatedAt: String? = null
        val out = SLOTS.map { (id, time) ->
            val fresh = published?.slot(id)?.takeIf { it.date == day }
            val dev = device?.slot(id)?.takeIf { it.date == day }
            val old = lastKnown?.slot(id)
            when {
                fresh != null -> {
                    updatedAt = later(updatedAt, published.generatedAt)
                    DisplaySlot(id, time, fresh.score, fresh.grade, fresh.summary, origin(published.source), false, fresh)
                }
                dev != null -> {
                    updatedAt = later(updatedAt, device.generatedAt)
                    DisplaySlot(id, time, dev.score, dev.grade, dev.summary, Origin.DEVICE, false, dev)
                }
                old != null -> {
                    updatedAt = later(updatedAt, lastKnown.generatedAt)
                    DisplaySlot(id, time, old.score, old.grade, old.summary, origin(lastKnown.source), true, old)
                }
                else -> DisplaySlot(id, time, null, null, "", Origin.NONE, false)
            }
        }
        return WidgetDisplay(out, updatedAt)
    }
}
