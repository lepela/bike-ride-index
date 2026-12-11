package dev.lepela.rideindex.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lepela.rideindex.data.SettingsStore
import dev.lepela.rideindex.display.DisplayResolver
import dev.lepela.rideindex.display.DisplaySlot
import dev.lepela.rideindex.display.Origin
import dev.lepela.rideindex.display.WidgetDisplay
import dev.lepela.rideindex.model.ModelHours
import dev.lepela.rideindex.ui.theme.Road
import dev.lepela.rideindex.ui.theme.gradeColor
import dev.lepela.rideindex.work.RefreshScheduler
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val KST = ZoneId.of("Asia/Seoul")
private val POINT_LABEL = mapOf("home" to "집", "work" to "회사")

@Composable
fun MainScreen(store: SettingsStore, modifier: Modifier = Modifier, rgb: Boolean = true) {
    val phase = rgbPhase(rgb)
    val snap by store.snapshots.collectAsState(initial = null)
    val context = LocalContext.current
    val s = snap
    val scroll = rememberScrollState()
    // 저장값을 처음 불러온 순간 맨 위에서 시작한다. 가끔 화면이 중간부터 열리는 현상이 있었고
    // 원인을 하나로 특정하지 못해 첫 로드 때 위치를 명시적으로 맞춘다.
    LaunchedEffect(s != null) { if (s != null) scroll.scrollTo(0) }
    Column(
        modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (s == null) return@Column
        val today = LocalDate.now(KST)
        val d = DisplayResolver.resolve(today, s.lastPublished, s.lastDevice,
            DisplayResolver.newest(s.lastPublished, s.lastDevice))

        Header(today, d) { RefreshScheduler.refreshNow(context) }
        if (d.slots.any { it.stale }) {
            Notice("오늘 게시값을 아직 받지 못해 지난 값을 보여 줍니다. 연결되면 다시 받습니다.", Road.Lane)
        }
        if (s.home == null || s.work == null) {
            Notice("설정에서 집과 회사를 등록하면, 게시값이 없을 때 이 기기에서 직접 계산합니다.", Road.Muted)
        }
        val now = LocalTime.now(KST)
        // 지난 출퇴근은 아래로(시각이 지나면 다가오는 쪽이 먼저 보이게)
        val ordered = d.slots.sortedBy { isPassed(it.id, now) }
        ordered.forEachIndexed { i, slot ->
            val passed = isPassed(slot.id, now)
            // 다가오는 출퇴근 카드에만 RGB 띠를 두른다
            SlotCard(slot, passed = passed, glow = Modifier.rgbBorder(phase, enabled = rgb && i == 0 && !passed))
        }
    }
}

@Composable
private fun Header(today: LocalDate, d: WidgetDisplay, onRefresh: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(koreanDate(today), style = MaterialTheme.typography.headlineSmall)
            val time = clockOf(d.updatedAt)
            val origins = d.slots.filter { it.origin != Origin.NONE }.map { it.origin.label }.distinct()
            val line = when {
                time == null -> "아직 받은 값이 없습니다"
                origins.isEmpty() -> "$time 받음"
                else -> "$time 받음, ${origins.joinToString("와 ")} 판단"
            }
            Text(line, color = Road.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = onRefresh) { Text("새로 받기", color = Road.Lane, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Notice(text: String, accent: Color) {
    Row(
        Modifier.fillMaxWidth().border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(14.dp),
    ) {
        Text(text, color = accent, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SlotCard(s: DisplaySlot, passed: Boolean, glow: Modifier = Modifier) {
    val src = s.source
    var showModels by remember { mutableStateOf(false) }
    val name = if (s.id == "commute_in") "출근" else "퇴근"
    Column(
        Modifier.fillMaxWidth().alpha(if (passed) 0.55f else 1f)
            .background(Road.Surface.copy(alpha = 0.86f), RoundedCornerShape(20.dp)).then(glow)
            .padding(20.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreGauge(s.score, s.grade, 132.dp)
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (passed) "$name ${s.time} 지남" else "$name ${s.time}",
                    style = MaterialTheme.typography.titleMedium, color = Road.Muted,
                )
                Text(
                    s.grade ?: "자료 없음", color = gradeColor(s.grade), fontSize = 26.sp, fontWeight = FontWeight.Bold,
                )
                Tags(s)
            }
        }
        if (s.origin == Origin.NONE || src == null) {
            Text("게시값도 기기 계산값도 없습니다. 새로 받기를 누르거나 설정에서 집·회사를 등록합니다.",
                color = Road.Muted, style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Text(src.summary, style = MaterialTheme.typography.bodyLarge)
        Stats(src.weather.tempC, src.weather.apparentC, src.weather.precipMmH.max, src.weather.gustMs)
        if (src.reasons.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                src.reasons.forEach { Text("· $it", color = Road.Muted, style = MaterialTheme.typography.bodyMedium) }
                src.deviationReason?.takeIf { it.isNotBlank() }?.let {
                    Text("· 규칙 점수와 다른 이유: $it", color = Road.Muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text(originText(s), color = Road.Muted, fontSize = 12.sp)
        if (src.weatherByModel.isNotEmpty()) {
            TextButton(onClick = { showModels = !showModels }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text(if (showModels) "모델별 예보 접기" else "모델별 예보 보기", color = Road.Lane)
            }
            if (showModels) {
                src.weatherByModel.forEach { (point, models) -> ModelTable(POINT_LABEL[point] ?: point, models) }
            }
        }
    }
}

private fun originText(s: DisplaySlot): String {
    val src = s.source ?: return ""
    val parts = buildList {
        add(if (s.stale) "지난 값(${s.origin.label})" else s.origin.label + " 판단")
        add("신뢰도 ${src.confidence}")
        add("기준 점수 ${src.ruleScore}")
    }
    return parts.joinToString(", ")
}

@Composable
private fun Tags(s: DisplaySlot) {
    val w = s.source?.weather ?: return
    val tags = buildList {
        if (w.iceRisk != "없음") add("결빙 ${w.iceRisk}" to Road.Ice)
        if (w.snowModels > 0) add("눈 예보 ${w.snowModels}개 모델" to Road.Ice)
        s.source.floorApplied?.let { add("하한 적용" to Road.Stop) }
    }
    if (tags.isEmpty()) return
    // 가로 스크롤을 두지 않는다: 스크롤 영역이 처음 초점을 받아 화면이 그 위치로 내려가는 문제가 있었다
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { (t, c) ->
            Text(
                t, color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun Stats(temp: Double?, apparent: Double?, precip: Double?, gust: Double?) {
    Row(Modifier.fillMaxWidth()) {
        Stat("기온", temp?.let { "%.1f°".format(it) }, Modifier.weight(1f))
        Stat("체감", apparent?.let { "%.1f°".format(it) }, Modifier.weight(1f))
        Stat("강수", precip?.let { "%.1f".format(it) }, Modifier.weight(1f), unit = "mm/h")
        Stat("돌풍", gust?.let { "%.0f".format(it) }, Modifier.weight(1f), unit = "m/s")
    }
}

@Composable
private fun Stat(label: String, value: String?, modifier: Modifier, unit: String = "") {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value ?: "-", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (value != null && unit.isNotEmpty()) {
                Text(" $unit", fontSize = 11.sp, color = Road.Muted, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
        Text(label, fontSize = 12.sp, color = Road.Muted)
    }
}

/** 모델별 시간표. 행은 모델, 열은 시각. 칸마다 강수(mm)와 기온, 눈이 있으면 적설(cm). */
@Composable
private fun ModelTable(point: String, models: Map<String, ModelHours>) {
    val rows = visibleModels(models)
    if (rows.isEmpty()) return
    val hours = rows.flatMap { it.second.hours }.distinct().sorted()
    Column(
        Modifier.fillMaxWidth().background(Road.SurfaceHigh, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(point, fontWeight = FontWeight.SemiBold)
        Row {
            Spacer(Modifier.width(64.dp))
            hours.forEach { Text(it, Modifier.weight(1f), color = Road.Muted, fontSize = 12.sp) }
        }
        rows.forEach { (model, h) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(shortModelName(model), Modifier.width(64.dp), fontSize = 13.sp)
                hours.forEach { hour ->
                    val i = h.hours.indexOf(hour)
                    val cell = if (i < 0) "-" else buildString {
                        val p = h.precip.getOrNull(i)
                        val t = h.temp.getOrNull(i)
                        val sn = h.snowfall.getOrNull(i)
                        append(t?.let { "%.0f°".format(it) } ?: "-")
                        append(" ")
                        append(p?.let { "%.1f".format(it) } ?: "-")
                        if (sn != null && sn > 0) append(" 눈${"%.1f".format(sn)}")
                    }
                    val wet = i >= 0 && (h.precip.getOrNull(i) ?: 0.0) >= 0.1
                    Text(cell, Modifier.weight(1f), fontSize = 12.sp, color = if (wet) Road.Ice else Road.Text)
                }
            }
        }
        Text("칸: 기온과 시간당 강수(mm)", color = Road.Muted, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
    }
}
