package dev.ember.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ember.container
import dev.ember.data.FetchError
import dev.ember.data.sortedForDisplay
import dev.ember.work.RefreshScheduler

@Composable
fun ServerDetailScreen(
    serverId: String,
    onTemp: () -> Unit,
    onLoad: () -> Unit,
    onService: (String) -> Unit,
    onEdit: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val c = LocalEmberColors.current
    val state by remember { context.container.repository.state }.collectAsState(initial = null)
    val refreshing by remember(serverId) { RefreshScheduler.refreshingFlow(context, serverId) }
        .collectAsState(initial = false)
    val server = state?.server(serverId)

    EmberScaffold(
        title = server?.config?.name ?: "",
        onBack = onBack,
        actions = {
            if (server != null) {
                if (refreshing) {
                    CircularProgressIndicator(Modifier.padding(horizontal = 12.dp).size(18.dp), color = c.textDim, strokeWidth = 2.dp)
                } else {
                    TextButton(onClick = { RefreshScheduler.refreshNow(context, serverId) }) { Text("새로고침", color = c.textDim) }
                }
                TextButton(onClick = onEdit) { Text("편집", color = c.textDim) }
            }
        },
    ) { padding ->
        if (server == null) {
            if (state != null) Text("서버를 찾을 수 없습니다", Modifier.padding(padding).padding(16.dp), color = c.textDim)
            return@EmberScaffold
        }

        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (server.cache.error == FetchError.UNAUTHORIZED) {
                item {
                    Text(
                        "토큰이 맞지 않습니다. 편집에서 토큰을 확인해 주세요.",
                        Modifier.clickable(onClick = onEdit),
                        color = c.bad,
                    )
                }
            }
            item {
                EmberCard(Modifier.fillMaxWidth(), onClick = onTemp) { ServerSummary(server) }
            }
            server.status?.let { status ->
                item {
                    EmberCard(Modifier.fillMaxWidth(), onClick = onLoad) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("load average", fontFamily = Mono, fontSize = 13.sp, color = c.textDim)
                            Text(
                                status.cpu.load.joinToString("   ") { "%.2f".format(it) },
                                fontFamily = Mono, fontSize = 18.sp, color = c.text,
                            )
                            Text("1분 · 5분 · 15분", fontSize = 12.sp, color = c.textFaint)
                        }
                    }
                }
            }
            item {
                EmberCard(Modifier.fillMaxWidth()) {
                    val services = server.status?.services
                    Column {
                        val message = when {
                            server.status == null -> "아직 받은 값이 없습니다"
                            services == null -> "목록 없음"
                            services.isEmpty() -> "ember.show=true 라벨이 붙은 컨테이너가 없습니다"
                            else -> null
                        }
                        if (message != null) {
                            Text(message, Modifier.padding(20.dp), color = c.textDim)
                        } else {
                            services.orEmpty().sortedForDisplay().forEachIndexed { i, svc ->
                                if (i > 0) HorizontalDivider(color = c.divider)
                                ServiceRow(svc, Modifier.fillMaxWidth().clickable { onService(svc.name) })
                            }
                        }
                    }
                }
            }
        }
    }
}
