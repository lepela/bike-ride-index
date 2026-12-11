package dev.lepela.rideindex.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lepela.rideindex.ui.theme.Road
import kotlin.math.cos
import kotlin.math.sin

/** phase(0..1)와 오프셋(도)으로 색상환 각도를 구한다. */
fun rgbHue(phase: Float, offsetDeg: Float): Float = ((phase * 360f + offsetDeg) % 360f + 360f) % 360f

/** 테두리 띠용 색상환. steps 등분하고 처음 색으로 닫는다. */
fun ringHues(phase: Float, steps: Int): List<Float> =
    (0..steps).map { rgbHue(phase, 360f * (it % steps) / steps) }

private fun rgb(hue: Float, alpha: Float = 1f) = Color.hsv(hue, 0.85f, 1f, alpha)

/** 시스템에서 애니메이션을 끈 경우(접근성) true. */
@Composable
private fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** 12초에 한 바퀴 도는 위상. 끄거나 애니메이션이 꺼져 있으면 멈춘 값. */
@Composable
fun rgbPhase(enabled: Boolean, periodMs: Int = 12_000): State<Float> {
    if (!enabled || reducedMotion()) return remember { mutableFloatStateOf(0.08f) }
    val t = rememberInfiniteTransition(label = "rgb")
    return t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
        label = "rgb-phase",
    )
}

/**
 * 언더글로 배경. 아스팔트 위에 RGB 빛 번짐 세 덩어리가 화면 아래쪽을 중심으로 천천히 떠다니며 색이 돈다.
 * enabled 가 false 면 아스팔트 단색.
 */
@Composable
fun UnderglowBackground(enabled: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val phase = rgbPhase(enabled)
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Road.Asphalt)
            if (!enabled) return@Canvas
            val p = phase.value
            val w = size.width
            val h = size.height
            val blobs = listOf(
                Triple(0f, 0.20f, 0.95f),
                Triple(120f, 0.80f, 0.85f),
                Triple(240f, 0.50f, 1.05f),
            )
            blobs.forEachIndexed { i, (off, x, y) ->
                val a = (p * 2 * Math.PI + i * 2.1).toFloat()
                val center = Offset(w * (x + 0.12f * sin(a)), h * (y + 0.05f * cos(a * 1.3f)))
                val radius = w * (0.75f + 0.08f * sin(a * 0.7f))
                drawCircle(
                    Brush.radialGradient(
                        listOf(rgb(rgbHue(p, off), 0.42f), rgb(rgbHue(p, off), 0.10f), Color.Transparent),
                        center = center, radius = radius,
                    ),
                    radius = radius, center = center,
                )
            }
            // 위쪽은 다시 어둡게 눌러 글자 대비를 지킨다
            drawRect(Brush.verticalGradient(0f to Road.Asphalt, 0.45f to Road.Asphalt.copy(alpha = 0.55f), 1f to Color.Transparent))
        }
        content()
    }
}

/** 카드 테두리에 도는 RGB 띠. */
fun Modifier.rgbBorder(phase: State<Float>, enabled: Boolean, width: Dp = 2.dp, radius: Dp = 20.dp): Modifier =
    if (!enabled) this else drawWithContent {
        drawContent()
        val stroke = width.toPx()
        val colors = ringHues(phase.value, 6).map { rgb(it) }
        drawRoundRect(
            brush = Brush.sweepGradient(colors, center = Offset(size.width / 2, size.height / 2)),
            topLeft = Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius.toPx()),
            style = Stroke(stroke),
        )
    }
