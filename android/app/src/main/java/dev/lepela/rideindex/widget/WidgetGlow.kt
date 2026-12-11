package dev.lepela.rideindex.widget

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import dev.lepela.rideindex.ui.ringHues
import dev.lepela.rideindex.ui.theme.Road
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.toArgb

/** 위젯 글로우 위상(0..1). 1분에 1도씩 돌아 갱신될 때마다 색이 조금씩 바뀐다. */
fun glowPhase(epochMillis: Long): Float = ((epochMillis / 60_000L) % 360L) / 360f

/** 긴 변이 maxPx 를 넘지 않게 줄인 비트맵 크기. RemoteViews 로 보내는 비트맵을 작게 유지한다. */
fun glowBitmapSize(widthPx: Int, heightPx: Int, maxPx: Int): Pair<Int, Int> {
    val longSide = max(widthPx, heightPx)
    if (longSide <= maxPx) return widthPx to heightPx
    val s = maxPx.toFloat() / longSide
    return (widthPx * s).roundToInt().coerceAtLeast(1) to (heightPx * s).roundToInt().coerceAtLeast(1)
}

private fun hsv(h: Float, alpha: Int = 255) = Color.HSVToColor(alpha, floatArrayOf(h, 0.85f, 1f))

/**
 * 위젯 배경 한 장: 아스팔트 둥근 사각형 + 안쪽으로 번지는 RGB 빛 + 가는 RGB 테두리.
 * 위젯 크기(px)를 받아 줄인 크기로 그리고, 위젯에서는 늘려서 깐다(번짐이라 해상도가 낮아도 티가 안 난다).
 */
fun renderGlowBackground(widthPx: Int, heightPx: Int, density: Float, phase: Float, maxPx: Int = 420): Bitmap {
    val (w, h) = glowBitmapSize(widthPx, heightPx, maxPx)
    val s = w.toFloat() / widthPx // 줄인 비율
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val radius = 24f * density * s
    val stroke = 2f * density * s
    val inset = stroke / 2 + 0.5f
    val rect = RectF(inset, inset, w - inset, h - inset)

    // 바탕
    c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Road.Asphalt.toArgb() })

    // 배경 언더글로: 아래쪽에서 은은하게 번지는 빛 세 덩어리(앱 배경과 같은 구성, 글자 대비를 위해 옅게)
    c.save()
    c.clipPath(android.graphics.Path().apply { addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW) })
    listOf(Triple(0f, 0.18f, 1.05f), Triple(120f, 0.82f, 1.0f), Triple(240f, 0.5f, 1.15f)).forEach { (off, fx, fy) ->
        val hue = (phase * 360f + off) % 360f
        val r = w * 0.55f
        val shader = android.graphics.RadialGradient(
            w * fx, h * fy, r,
            intArrayOf(hsv(hue, 70), hsv(hue, 18), Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f),
            android.graphics.Shader.TileMode.CLAMP,
        )
        c.drawCircle(w * fx, h * fy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
    }
    c.restore()

    val colors = ringHues(phase, 6).map { hsv(it) }.toIntArray()
    val sweep = SweepGradient(w / 2f, h / 2f, colors, null).apply {
        // 시작점을 위상만큼 돌려 첫 색이 매번 다른 자리에서 시작하게 한다
        setLocalMatrix(Matrix().apply { setRotate(phase * 360f, w / 2f, h / 2f) })
    }

    // 안쪽 번짐: 굵은 선을 흐리게 그리고 바깥은 잘라 낸다
    c.save()
    c.clipPath(android.graphics.Path().apply { addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW) })
    c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 14f * density * s
        shader = sweep
        alpha = 120
        maskFilter = BlurMaskFilter(10f * density * s, BlurMaskFilter.Blur.NORMAL)
    })
    c.restore()

    // 가는 테두리
    c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        shader = sweep
    })
    return bmp
}
