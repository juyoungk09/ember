package dev.ember.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ember.container
import dev.ember.data.ApiResult
import dev.ember.data.HistoryPoint
import dev.ember.data.Metric
import kotlin.math.roundToInt

private val RANGES = listOf(60 to "1시간", 360 to "6시간", 1440 to "24시간")

/** 온도 기록(Metric.TEMP) 또는 부하 그래프(Metric.USAGE). 명세서 4장. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(serverId: String, metric: Metric, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = LocalEmberColors.current
    val repo = context.container.repository
    val state by remember { repo.state }.collectAsState(initial = null)
    val server = state?.server(serverId)

    var minutes by rememberSaveable { mutableIntStateOf(60) }
    var reload by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<ApiResult<List<HistoryPoint>>?>(null) }

    LaunchedEffect(serverId, metric, minutes, reload) {
        result = null
        result = repo.history(serverId, metric, minutes)
    }

    val isTemp = metric == Metric.TEMP
    val format: (Double) -> String = if (isTemp) { v -> "${v.roundToInt()}°" } else { v -> "${(v * 100).roundToInt()}%" }

    EmberScaffold(
        title = if (isTemp) "온도 기록" else "부하",
        onBack = onBack,
        actions = { TextButton(onClick = { reload++ }) { Text("새로고침", color = c.textDim) } },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                server?.let { Text(it.config.name, fontFamily = Mono, color = c.textDim) }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RANGES.forEach { (m, label) ->
                        FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text(label) })
                    }
                }
            }
            item {
                EmberCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        when (val r = result) {
                            null -> Text("불러오는 중", color = c.textDim)
                            is ApiResult.Err -> Text(r.describe(), color = c.bad)
                            is ApiResult.Ok -> {
                                val pts = r.value
                                if (pts.isEmpty()) {
                                    Text("아직 기록이 없습니다. 에이전트가 켜진 뒤 1분마다 쌓입니다.", color = c.textDim)
                                } else {
                                    StatRow(pts, format)
                                    val warn = server?.config?.warnTempC?.toDouble()
                                    val (lo, hi) = if (isTemp) {
                                        niceRange(pts.map { it.value }, step = 10.0, include = warn)
                                    } else {
                                        0.0 to 1.0
                                    }
                                    HistoryChart(
                                        points = pts,
                                        yMin = lo,
                                        yMax = hi,
                                        format = format,
                                        threshold = if (isTemp) warn else null,
                                        thresholdLabel = warn?.let { "경고 ${it.roundToInt()}°" },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!isTemp) {
                val s = server
                val status = s?.status
                if (s != null && status != null) {
                    item {
                        EmberCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("load average", fontFamily = Mono, fontSize = 13.sp, color = c.textDim)
                                Text(
                                    status.cpu.load.joinToString("   ") { "%.2f".format(it) },
                                    fontFamily = Mono, fontSize = 18.sp, color = c.text,
                                )
                                Text("1분 · 5분 · 15분 · ${updatedText(s)}", fontSize = 12.sp, color = c.textFaint)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 현재 · 최저 · 최고 · 평균. 숫자는 본문 색, 이름은 흐리게. */
@Composable
private fun StatRow(points: List<HistoryPoint>, format: (Double) -> String) {
    val c = LocalEmberColors.current
    val stats = listOf(
        "현재" to points.last().value,
        "최저" to points.minOf { it.value },
        "최고" to points.maxOf { it.value },
        "평균" to points.sumOf { it.value } / points.size,
    )
    Row(Modifier.fillMaxWidth()) {
        stats.forEach { (label, v) ->
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 12.sp, color = c.textDim)
                Text(format(v), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.text)
            }
        }
    }
}

fun ApiResult.Err.describe(): String = when (kind) {
    dev.ember.data.ApiError.NO_SERVER -> "서버를 찾을 수 없습니다"
    dev.ember.data.ApiError.UNREACHABLE -> "서버에 연결할 수 없습니다"
    dev.ember.data.ApiError.UNAUTHORIZED -> "토큰이 맞지 않습니다. 서버 편집에서 확인해 주세요."
    dev.ember.data.ApiError.FORBIDDEN -> message ?: "허용되지 않은 요청입니다"
    dev.ember.data.ApiError.NOT_FOUND -> message ?: "찾을 수 없습니다"
    dev.ember.data.ApiError.RATE_LIMITED -> message ?: "잠시 뒤에 다시 시도해 주세요"
    dev.ember.data.ApiError.SERVER -> message ?: "서버 오류"
}
