package dev.ember.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ember.container
import dev.ember.data.ApiResult
import dev.ember.data.ServiceDetail
import dev.ember.data.ServiceLevel
import dev.ember.data.display
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 서비스 상세 (명세서 4장). 상태, 이미지, 실행 시간, 재시작 횟수.
 * 허용 목록에 있는 서비스는 확인 대화상자를 거쳐 다시 시작할 수 있다.
 */
@Composable
fun ServiceScreen(serverId: String, name: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = LocalEmberColors.current
    val repo = context.container.repository
    val scope = rememberCoroutineScope()
    val state by remember { repo.state }.collectAsState(initial = null)
    val server = state?.server(serverId)
    val cached = server?.status?.services?.firstOrNull { it.name == name }

    var reload by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<ApiResult<ServiceDetail>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var restarting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // (문구, 오류인지)

    LaunchedEffect(serverId, name, reload) {
        detail = repo.serviceDetail(serverId, name)
    }

    val d = (detail as? ApiResult.Ok)?.value
    val service = d?.asService() ?: cached

    EmberScaffold(name, onBack, actions = {
        TextButton(onClick = { reload++ }) { Text("새로고침", color = c.textDim) }
    }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            server?.let { Text(it.config.name, fontFamily = Mono, color = c.textDim) }

            EmberCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    if (service == null) {
                        Text(if (detail == null) "불러오는 중" else "서비스 정보를 찾을 수 없습니다", color = c.textDim)
                    } else {
                        val disp = service.display()
                        Text(disp.label, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = disp.level.color())
                        Text(service.state + (service.health?.let { " · $it" } ?: ""), fontFamily = Mono, color = c.textDim)
                    }
                }
            }

            (detail as? ApiResult.Err)?.let { err ->
                Text(
                    err.describe() + if (cached != null) " (마지막으로 받은 상태를 보여 줍니다)" else "",
                    color = c.warn, fontSize = 13.sp,
                )
            }

            if (d != null) {
                EmberCard(Modifier.fillMaxWidth()) {
                    Column {
                        InfoRow("이미지", d.image.ifBlank { "-" })
                        HorizontalDivider(color = c.divider)
                        if (service?.display()?.level == ServiceLevel.STOPPED) {
                            InfoRow("멈춘 시각", d.finishedAt?.let(::formatTime) ?: "-")
                            d.exitCode?.let {
                                HorizontalDivider(color = c.divider)
                                InfoRow("종료 코드", it.toString())
                            }
                        } else {
                            InfoRow("실행 시간", d.startedAt?.let(::formatUptime) ?: "-")
                        }
                        HorizontalDivider(color = c.divider)
                        InfoRow("재시작 횟수", d.restartCount.toString())
                    }
                }

                if (d.restartable) {
                    val stopped = service?.display()?.level == ServiceLevel.STOPPED
                    val label = if (restarting) "다시 시작하는 중" else "다시 시작"
                    if (stopped) {
                        Button(
                            onClick = { confirm = true },
                            enabled = !restarting,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = c.text, contentColor = c.page),
                        ) { Text(label) }
                    } else {
                        OutlinedButton(onClick = { confirm = true }, enabled = !restarting, modifier = Modifier.fillMaxWidth()) {
                            Text(label, color = c.text)
                        }
                    }
                } else {
                    Text(
                        "이 서비스는 앱에서 다시 시작할 수 없습니다 (서버의 EMBER_RESTARTABLE에 없음).",
                        fontSize = 12.sp, color = c.textFaint,
                    )
                }
            }

            message?.let { (text, isError) -> Text(text, color = if (isError) c.bad else c.good) }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("$name 다시 시작") },
            text = { Text("${server?.config?.name ?: ""}의 $name 컨테이너를 다시 시작합니다. 잠깐 동안 서비스가 멈춥니다.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    restarting = true
                    message = null
                    scope.launch {
                        message = when (val r = repo.restart(serverId, name)) {
                            is ApiResult.Ok -> "다시 시작했습니다" to false
                            is ApiResult.Err -> r.describe() to true
                        }
                        restarting = false
                        reload++
                    }
                }) { Text("다시 시작") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val c = LocalEmberColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(label, Modifier.weight(1f), color = c.textDim)
        Text(value, fontFamily = Mono, color = c.text)
    }
}

private val timeFormatter = DateTimeFormatter.ofPattern("M월 d일 HH:mm")

private fun formatTime(iso: String): String =
    runCatching { timeFormatter.format(Instant.parse(iso).atZone(ZoneId.systemDefault())) }.getOrDefault(iso)

/** "3일 4시간", "2시간 13분", "5분" */
fun formatUptime(iso: String, now: Instant = Instant.now()): String {
    val started = runCatching { Instant.parse(iso) }.getOrNull() ?: return iso
    val d = Duration.between(started, now).coerceAtLeast(Duration.ZERO)
    val days = d.toDays()
    val hours = d.toHours() % 24
    val mins = d.toMinutes() % 60
    return when {
        days > 0 -> "${days}일 ${hours}시간"
        hours > 0 -> "${hours}시간 ${mins}분"
        else -> "${mins}분"
    }
}
