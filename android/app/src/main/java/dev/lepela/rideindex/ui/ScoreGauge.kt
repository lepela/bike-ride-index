package dev.lepela.rideindex.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lepela.rideindex.ui.theme.Road
import dev.lepela.rideindex.ui.theme.ScoreStyle
import dev.lepela.rideindex.ui.theme.gradeColor
import dev.lepela.rideindex.ui.theme.scoreColor
import kotlin.math.cos
import kotlin.math.sin

private const val START = 150f
private const val SWEEP = 240f

/**
 * 계기판 게이지. 바탕 눈금은 등급 구간(0~39·40~59·60~79·80~100)을 흐리게 칠하고,
 * 점수까지는 등급색으로 채운다. 가운데에 점수와 등급.
 */
@Composable
fun ScoreGauge(score: Int?, grade: String?, size: Dp, modifier: Modifier = Modifier) {
    val color = gradeColor(grade)
    val fraction = gaugeFraction(score)
    Box(
        modifier.size(size).semantics { contentDescription = "점수 ${score ?: "없음"}, ${grade ?: ""}" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.075f
            val inset = stroke / 2 + 2f
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            // 등급 구간 바탕
            listOf(0 to 40, 40 to 60, 60 to 80, 80 to 101).forEach { (a, b) ->
                drawArc(
                    color = scoreColor(a).copy(alpha = 0.22f),
                    startAngle = START + SWEEP * a / 100f + 1.2f,
                    sweepAngle = SWEEP * (minOf(b, 100) - a) / 100f - 2.4f,
                    useCenter = false, topLeft = topLeft, size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Butt),
                )
            }
            // 채움
            if (score != null && fraction > 0f) {
                drawArc(
                    color = color, startAngle = START, sweepAngle = SWEEP * fraction,
                    useCenter = false, topLeft = topLeft, size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            // 10점 눈금
            val r = arcSize.width / 2
            val c = Offset(this.size.width / 2, this.size.height / 2)
            for (i in 0..10) {
                val ang = Math.toRadians((START + SWEEP * i / 10f).toDouble())
                val outer = r - stroke * 0.9f
                val inner = outer - if (i % 5 == 0) stroke * 0.9f else stroke * 0.45f
                drawLine(
                    Road.Muted.copy(alpha = 0.6f),
                    Offset(c.x + inner * cos(ang).toFloat(), c.y + inner * sin(ang).toFloat()),
                    Offset(c.x + outer * cos(ang).toFloat(), c.y + outer * sin(ang).toFloat()),
                    strokeWidth = 2f,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = size * 0.02f)) {
            Text(
                score?.toString() ?: "--",
                style = ScoreStyle,
                fontSize = (size.value * 0.30f).sp,
                color = if (score == null) Road.Muted else Road.Text,
            )
        }
    }
}
