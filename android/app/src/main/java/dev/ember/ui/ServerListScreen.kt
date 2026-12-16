package dev.ember.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ember.container
import dev.ember.work.RefreshScheduler

@Composable
fun ServerListScreen(onOpen: (String) -> Unit, onAdd: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val c = LocalEmberColors.current
    val state by remember { context.container.repository.state }.collectAsState(initial = null)
    val refreshing by remember { RefreshScheduler.refreshingFlow(context, null) }.collectAsState(initial = false)
    val servers = state?.servers

    EmberScaffold(
        title = "ember",
        onBack = null,
        actions = {
            if (!servers.isNullOrEmpty()) {
                TextButton(onClick = { RefreshScheduler.refreshNow(context) }, enabled = !refreshing) {
                    Text(if (refreshing) "갱신 중" else "모두 새로고침", color = c.textDim)
                }
            }
            TextButton(onClick = onSettings) { Text("설정", color = c.textDim) }
        },
    ) { padding ->
        when {
            servers == null -> {}

            servers.isEmpty() -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("등록된 서버가 없습니다", color = c.textDim)
                    Button(
                        onClick = onAdd,
                        colors = ButtonDefaults.buttonColors(containerColor = c.text, contentColor = c.page),
                    ) { Text("서버 추가") }
                }
            }

            else -> LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(servers, key = { it.id }) { server ->
                    EmberCard(Modifier.fillMaxWidth(), onClick = { onOpen(server.id) }) {
                        Column {
                            ServerSummary(server)
                            Box(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                                ServiceCountLine(server)
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                        Text("서버 추가", color = c.text)
                    }
                }
            }
        }
    }
}
