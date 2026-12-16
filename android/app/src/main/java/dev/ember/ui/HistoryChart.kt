package dev.ember.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ember.data.HistoryPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 시간에 따른 값 하나를 그리는 선 그래프.
 * - 계열이 하나라 범례 없이 선 하나(2dp, 본문 색). 격자와 축 글자는 흐리게.
 * - [threshold]가 있으면 경고 색 점선과 라벨을 함께 그린다 (색만으로 뜻을 전하지 않게).
 * - 누르거나 끌면 그 시각의 값을 보여 준다.
 * - 1분 기록이 2분 넘게 비면 선을 끊는다 (에이전트 재시작 등).
 */
@Composable
fun HistoryChart(
    points: List<HistoryPoint>,
    yMin: Double,
    yMax: Double,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    threshold: Double? = null,
    thresholdLabel: String? = null,
    stepSec: Long = 60,
) {
    val c = LocalEmberColors.current
    val measurer = rememberTextMeasurer()
    val axisStyle = TextStyle(color = c.textFaint, fontSize = 11.sp)
    val warnStyle = TextStyle(color = c.warn, fontSize = 11.sp)
    var selected by remember(points) { mutableStateOf<Int?>(null) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val tMin = points.firstOrNull()?.epochSec ?: 0L
    val tMax = points.lastOrNull()?.epochSec ?: 1L
    val tSpan = (tMax - tMin).coerceAtLeast(1L).toFloat()
    val ySpan = (yMax - yMin).takeIf { it > 0 } ?: 1.0

    val leftPad = 40.dp
    val bottomPad = 20.dp

    fun nearestIndex(x: Float, plotLeft: Float, plotWidth: Float): Int? {
        if (points.isEmpty()) return null
        val t = tMin + ((x - plotLeft) / plotWidth).coerceIn(0f, 1f) * tSpan
        return points.indices.minByOrNull { abs(points[it].epochSec - t) }
    }

    Column(modifier) {
        // 선택한 점의 값. 고르지 않았으면 마지막 값.
        val shown = selected?.let(points::getOrNull) ?: points.lastOrNull()
        Text(
            shown?.let { "${timeFmt.format(Date(it.epochSec * 1000))}  ${format(it.value)}" } ?: " ",
            color = if (selected != null) c.text else c.textDim,
            fontSize = 13.sp,
            fontFamily = Mono,
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .semantics {
                    contentDescription = if (points.isEmpty()) "기록 없음" else
                        "그래프. 최저 ${format(points.minOf { it.value })}, 최고 ${format(points.maxOf { it.value })}, " +
                            "마지막 ${format(points.last().value)}"
                }
                .pointerInput(points) {
                    val plotLeft = leftPad.toPx()
                    val plotWidth = size.width - plotLeft
                    detectTapGestures { selected = nearestIndex(it.x, plotLeft, plotWidth) }
                }
                .pointerInput(points) {
                    val plotLeft = leftPad.toPx()
                    val plotWidth = size.width - plotLeft
                    detectDragGestures(
                        onDragStart = { selected = nearestIndex(it.x, plotLeft, plotWidth) },
                        onDrag = { change, _ -> selected = nearestIndex(change.position.x, plotLeft, plotWidth) },
                    )
                },
        ) {
            val left = leftPad.toPx()
            val bottom = size.height - bottomPad.toPx()
            val top = 8.dp.toPx()
            val w = size.width - left
            val h = bottom - top
            fun x(t: Long) = left + (t - tMin) / tSpan * w
            fun y(v: Double) = bottom - ((v - yMin) / ySpan).toFloat().coerceIn(0f, 1f) * h

            // 격자 3줄 + 왼쪽 축 글자
            for (i in 0..2) {
                val v = yMin + ySpan * i / 2
                val gy = y(v)
                drawLine(c.divider, Offset(left, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
                val label = measurer.measure(format(v), axisStyle)
                drawText(label, topLeft = Offset(0f, gy - label.size.height / 2f))
            }

            // 아래 시각 (처음, 끝)
            if (points.isNotEmpty()) {
                val start = measurer.measure(timeFmt.format(Date(tMin * 1000)), axisStyle)
                val end = measurer.measure(timeFmt.format(Date(tMax * 1000)), axisStyle)
                drawText(start, topLeft = Offset(left, bottom + 4.dp.toPx()))
                drawText(end, topLeft = Offset(size.width - end.size.width, bottom + 4.dp.toPx()))
            }

            // 경고 기준선
            if (threshold != null && threshold in yMin..yMax) {
                val ty = y(threshold)
                drawLine(
                    c.warn, Offset(left, ty), Offset(size.width, ty),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                )
                thresholdLabel?.let {
                    val l = measurer.measure(it, warnStyle)
                    drawText(l, topLeft = Offset(size.width - l.size.width, ty - l.size.height - 2.dp.toPx()))
                }
            }

            // 값 선
            val path = Path()
            points.forEachIndexed { i, p ->
                val gap = i > 0 && p.epochSec - points[i - 1].epochSec > stepSec * 2
                if (i == 0 || gap) path.moveTo(x(p.epochSec), y(p.value)) else path.lineTo(x(p.epochSec), y(p.value))
            }
            drawPath(path, c.text, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // 선택 표시: 세로선 + 점 (점 둘레에 카드 색 테두리)
            selected?.let(points::getOrNull)?.let { p ->
                val px = x(p.epochSec)
                val py = y(p.value)
                drawLine(c.textFaint, Offset(px, top), Offset(px, bottom), strokeWidth = 1.dp.toPx())
                drawCircle(c.surface, radius = 6.dp.toPx(), center = Offset(px, py))
                drawCircle(c.text, radius = 4.dp.toPx(), center = Offset(px, py))
            }
        }
    }
}

/** 값 범위를 step 단위로 넓혀 축 글자가 깔끔하게 나오게 한다. */
fun niceRange(values: List<Double>, step: Double, include: Double? = null, minSpan: Double = step * 2): Pair<Double, Double> {
    val all = values + listOfNotNull(include)
    if (all.isEmpty()) return 0.0 to step * 2
    val lo = floor(all.min() / step) * step
    var hi = ceil(all.max() / step) * step
    if (hi - lo < minSpan) hi = lo + minSpan
    // 격자가 3줄이라 범위를 짝수 step으로 맞춘다
    if (((hi - lo) / step).toInt() % 2 == 1) hi += step
    if (lo == hi) hi = lo + step
    return lo to hi
}
