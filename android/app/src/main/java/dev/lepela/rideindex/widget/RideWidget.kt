package dev.lepela.rideindex.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.layout.ContentScale
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.lepela.rideindex.R
import dev.lepela.rideindex.data.SettingsStore
import dev.lepela.rideindex.display.DisplayResolver
import dev.lepela.rideindex.display.DisplaySlot
import dev.lepela.rideindex.display.Origin
import dev.lepela.rideindex.display.WidgetDisplay
import dev.lepela.rideindex.ui.clockOf
import dev.lepela.rideindex.ui.focusSlotId
import dev.lepela.rideindex.ui.isPassed
import dev.lepela.rideindex.ui.laneDashes
import dev.lepela.rideindex.ui.theme.Road
import dev.lepela.rideindex.ui.theme.gradeColor
import dev.lepela.rideindex.work.RefreshScheduler
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val KST = ZoneId.of("Asia/Seoul")

private fun c(color: Color) = ColorProvider(color)

/**
 * 홈 위젯. 출근과 퇴근을 나란히 두고, 점수는 숫자와 차선 점선 10칸으로 보여 준다.
 * 지난 출퇴근은 흐리게, 지난 값(어제 값)은 아래 줄에 적는다. 탭하면 새로 받는다.
 */
class RideWidget : GlanceAppWidget() {
    // 글로우 배경을 위젯 실제 크기에 맞춰 그리려면 정확한 크기가 필요하다
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = SettingsStore(context)
        val initial = store.snapshot()
        // 세션이 살아 있으면 update() 때 provideGlance 를 다시 부르지 않는다.
        // 저장값을 구성 안에서 구독해야 갱신 작업이 쓴 새 값이 바로 그려진다.
        provideContent {
            val snap by store.snapshots.collectAsState(initial = initial)
            val display = DisplayResolver.resolve(LocalDate.now(KST), snap.lastPublished, snap.lastDevice,
                DisplayResolver.newest(snap.lastPublished, snap.lastDevice))
            val glow = if (snap.rgbEnabled) glowPhase(snap.refreshedAt ?: System.currentTimeMillis()) else null
            Content(display, LocalTime.now(KST), glow)
        }
    }

    @Composable
    private fun Content(d: WidgetDisplay, now: LocalTime, glowPhase: Float?) {
        val size = LocalSize.current
        val density = LocalContext.current.resources.displayMetrics.density
        // RGB 테두리 글로우 배경. 위젯은 계속 움직일 수 없으므로 갱신될 때마다 색상환이 조금씩 돈다.
        // 테두리: 다가오는 출퇴근의 등급색(자료가 없으면 회색)
        val focus = focusSlotId(d.slots.map { it.id }, now)?.let { id -> d.slots.firstOrNull { it.id == id } }
        val border = if (focus?.score == null) Road.Muted else gradeColor(focus.grade)
        val bg = glowPhase?.let { p ->
            remember(size, p, border) {
                renderGlowBackground((size.width.value * density).toInt().coerceAtLeast(1),
                    (size.height.value * density).toInt().coerceAtLeast(1), density, p, border.toArgb())
            }
        }
        Box(modifier = GlanceModifier.fillMaxSize().cornerRadius(24.dp)) {
            if (bg != null) {
                Image(ImageProvider(bg), contentDescription = null, modifier = GlanceModifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds)
            }
            Body(d, now, if (bg == null) GlanceModifier.background(Road.Asphalt) else GlanceModifier)
            // 라이더 캐릭터: 비어 있던 오른쪽 아래 자리에 둔다(탭은 위젯 전체 갱신과 같다)
            Box(modifier = GlanceModifier.fillMaxSize().padding(end = 10.dp, bottom = 6.dp), contentAlignment = Alignment.BottomEnd) {
                Image(
                    ImageProvider(R.drawable.widget_rider), contentDescription = "바이크 타는 캐릭터",
                    modifier = GlanceModifier.height(74.dp).width(97.dp).clickable(actionRunCallback<RefreshAction>()),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }

    @Composable
    private fun Body(d: WidgetDisplay, now: LocalTime, bgModifier: GlanceModifier) {
        Column(
            modifier = GlanceModifier.fillMaxSize().then(bgModifier).cornerRadius(24.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp).clickable(actionRunCallback<RefreshAction>()),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                d.slots.forEachIndexed { i, s ->
                    if (i > 0) Spacer(GlanceModifier.width(14.dp))
                    Slot(s, dim = isPassed(s.id, now), modifier = GlanceModifier.defaultWeight())
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            Text(footer(d), maxLines = 1, style = TextStyle(fontSize = 11.sp, color = c(Road.Muted)))
        }
    }

    @Composable
    private fun Slot(s: DisplaySlot, dim: Boolean, modifier: GlanceModifier) {
        val gc = if (dim) Road.Line else gradeColor(s.grade)
        val text = if (dim) Road.Muted else Road.Text
        val name = if (s.id == "commute_in") "출근" else "퇴근"
        Column(modifier = modifier) {
            Text(
                if (dim) "$name ${s.time} 지남" else "$name ${s.time}",
                style = TextStyle(fontSize = 13.sp, color = c(Road.Muted)),
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    s.score?.toString() ?: "--",
                    style = TextStyle(fontSize = 46.sp, fontWeight = FontWeight.Bold, color = c(if (dim) Road.Muted else text)),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    s.grade ?: "",
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c(gc)),
                    modifier = GlanceModifier.padding(bottom = 9.dp),
                )
            }
            Spacer(GlanceModifier.height(2.dp))
            LaneDashes(s.score, gc)
            Spacer(GlanceModifier.height(10.dp))
            if (s.summary.isNotBlank()) {
                Text(s.summary, maxLines = 3, style = TextStyle(fontSize = 12.sp, color = c(text)))
            }
        }
    }

    /** 차선 점선 10칸. 점수 10점마다 한 칸을 등급색으로 칠한다. */
    @Composable
    private fun LaneDashes(score: Int?, color: Color) {
        val filled = laneDashes(score)
        // Glance Row 는 자식을 10개까지만 둘 수 있다. 칸 사이 간격은 Spacer 대신 바깥 Box 의 여백으로 준다.
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            for (i in 0 until 10) {
                Box(modifier = GlanceModifier.defaultWeight().padding(end = if (i < 9) 3.dp else 0.dp)) {
                    Box(
                        modifier = GlanceModifier.fillMaxWidth().height(6.dp).cornerRadius(3.dp)
                            .background(if (i < filled) color else Road.SurfaceHigh),
                    ) {}
                }
            }
        }
    }

    private fun footer(d: WidgetDisplay): String {
        val time = clockOf(d.updatedAt)
        val origins = d.slots.filter { it.origin != Origin.NONE }.map { it.origin.label }.distinct()
        return when {
            time == null -> "받은 값 없음, 탭하면 새로 받습니다"
            d.slots.any { it.stale } -> "지난 값($time), 탭하면 새로 받습니다"
            else -> "$time ${origins.joinToString("와 ")} 판단, 탭하면 새로 받습니다"
        }
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RefreshScheduler.refreshNow(context)
    }
}

class RideWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RideWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshScheduler.scheduleAll(context)
        RefreshScheduler.refreshNow(context)
    }
}
