package dev.ember.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ember.data.FetchError
import dev.ember.data.ServerState
import dev.ember.data.Service
import dev.ember.data.ServiceLevel
import dev.ember.data.display
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

val Mono = FontFamily.Monospace

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmberScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = LocalEmberColors.current
    Scaffold(
        containerColor = c.page,
        topBar = {
            TopAppBar(
                title = { Text(title, fontFamily = Mono, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = onBack) { Text("뒤로", color = c.textDim) }
                },
                actions = { actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.page),
            )
        },
        content = content,
    )
}

/** 위젯과 같은 모양의 둥근 카드. */
@Composable
fun EmberCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val c = LocalEmberColors.current
    val shape = RoundedCornerShape(24.dp)
    val clickable = if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
    Surface(modifier = modifier.then(clickable), shape = shape, color = c.surface, content = content)
}

/** 위젯 왼쪽 칸과 같은 요약: 이름, 온도, 부하 막대, 갱신 시각. */
@Composable
fun ServerSummary(server: ServerState, modifier: Modifier = Modifier) {
    val c = LocalEmberColors.current
    val status = server.status
    val temp = status?.cpu?.tempC
    val hot = server.isHot
    val usage = status?.cpu?.usage ?: 0.0
    val accent = if (hot) c.warn else c.text

    Column(modifier.padding(20.dp)) {
        Text(
            server.config.name,
            fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = c.textDim,
            maxLines = 1,
        )
        Spacer(Modifier.height(20.dp))
        Text(
            temp?.let { "${it.roundToInt()}°" } ?: "--°",
            fontSize = 56.sp, fontWeight = FontWeight.Bold, color = accent, lineHeight = 56.sp,
        )
        Text(
            when {
                status != null && temp == null -> "온도 센서를 읽지 못했습니다"
                status == null && server.cache.error == FetchError.UNAUTHORIZED -> "토큰이 맞지 않습니다"
                status == null && server.cache.error == FetchError.UNREACHABLE -> "연결 안 됨"
                status == null -> "아직 받은 값이 없습니다"
                hot -> "쓰로틀링 중"
                else -> "CPU 온도"
            },
            fontSize = 15.sp, color = if (hot) c.warn else c.textDim,
        )
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("부하", Modifier.weight(1f), fontSize = 12.sp, color = c.textDim)
            Text("${(usage * 100).roundToInt()}%", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = accent)
        }
        Spacer(Modifier.height(8.dp))
        LoadBar(usage.toFloat(), accent, c.track)
        Spacer(Modifier.height(8.dp))
        Text(updatedText(server), fontSize = 13.sp, color = c.textDim)
    }
}

@Composable
private fun LoadBar(progress: Float, color: Color, track: Color) {
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = color,
        trackColor = track,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

fun updatedText(server: ServerState, now: Long = System.currentTimeMillis()): String {
    val suffix = when (server.cache.error) {
        FetchError.UNREACHABLE -> " · 연결 안 됨"
        FetchError.UNAUTHORIZED -> " · 설정 확인 필요"
        null -> ""
    }
    val at = server.cache.fetchedAt ?: return "갱신 전$suffix"
    val ageMin = TimeUnit.MILLISECONDS.toMinutes(now - at)
    val time = if (ageMin >= 30) "${ageMin}분 전" else "${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))} 갱신"
    return time + suffix
}

@Composable
fun ServiceRow(service: Service, modifier: Modifier = Modifier) {
    val c = LocalEmberColors.current
    val d = service.display()
    Row(modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(service.name, Modifier.weight(1f), fontFamily = Mono, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1)
        Text(d.label, color = d.level.color())
    }
}

@Composable
fun ServiceLevel.color(): Color {
    val c = LocalEmberColors.current
    return when (this) {
        ServiceLevel.OK -> c.good
        ServiceLevel.WARN -> c.warn
        ServiceLevel.STOPPED -> c.bad
    }
}

/** "서비스 5 · ■ 1 멈춤" 같은 한 줄 요약. */
@Composable
fun ServiceCountLine(server: ServerState) {
    val c = LocalEmberColors.current
    val services = server.status?.services
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (services == null) {
            Text("서비스 목록 없음", color = c.textDim, fontSize = 13.sp)
            return@Row
        }
        val stopped = services.count { it.display().level == ServiceLevel.STOPPED }
        val warn = services.count { it.display().level == ServiceLevel.WARN }
        Text("서비스 ${services.size}", color = c.textDim, fontSize = 13.sp)
        if (stopped > 0) Text("· ■ $stopped 멈춤", color = c.bad, fontSize = 13.sp)
        if (warn > 0) Text("· $warn 주의", color = c.warn, fontSize = 13.sp)
        if (stopped == 0 && warn == 0) Text("· 모두 실행 중", color = c.good, fontSize = 13.sp)
    }
}
