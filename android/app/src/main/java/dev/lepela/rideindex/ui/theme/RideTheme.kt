package dev.lepela.rideindex.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 아스팔트와 차선. 새벽에 봐도 눈부시지 않게 어둡게 두고,
 * 색은 등급(초록·차선 노랑·주황·빨강)과 결빙(얼음색)에만 쓴다.
 */
object Road {
    val Asphalt = Color(0xFF1E2329)
    val Surface = Color(0xFF272D35)
    val SurfaceHigh = Color(0xFF313842)
    val Line = Color(0xFF3C444F)
    val Text = Color(0xFFE8ECF1)
    val Muted = Color(0xFF9AA4B1)
    val Lane = Color(0xFFF2C230)
    val Ice = Color(0xFF8CCBEA)

    val Good = Color(0xFF43B581)
    val Caution = Lane
    val Poor = Color(0xFFF0812B)
    val Stop = Color(0xFFE5534B)
}

/** 등급색(설계 5.4절). */
fun gradeColor(grade: String?): Color = when (grade) {
    "좋음" -> Road.Good
    "주의" -> Road.Caution
    "비추천" -> Road.Poor
    "타지 않음" -> Road.Stop
    else -> Road.Muted
}

/** 점수 구간별 색(게이지 눈금). */
fun scoreColor(score: Int): Color = when {
    score >= 80 -> Road.Good
    score >= 60 -> Road.Caution
    score >= 40 -> Road.Poor
    else -> Road.Stop
}

/** 숫자는 고정폭 숫자(tnum)로 맞춰 점수가 바뀌어도 자리가 흔들리지 않게 한다. */
val ScoreStyle = TextStyle(fontWeight = FontWeight.Black, fontFeatureSettings = "tnum", letterSpacing = (-1).sp)

private val colors = darkColorScheme(
    primary = Road.Lane,
    onPrimary = Road.Asphalt,
    secondary = Road.Ice,
    background = Road.Asphalt,
    onBackground = Road.Text,
    surface = Road.Surface,
    onSurface = Road.Text,
    surfaceVariant = Road.SurfaceHigh,
    onSurfaceVariant = Road.Muted,
    outline = Road.Line,
    error = Road.Stop,
    surfaceContainer = Road.Surface,
)

private val type = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(lineHeight = 24.sp),
    )
}

@Composable
fun RideTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
