package dev.ember.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ember.container
import dev.ember.data.AppSettings
import dev.ember.work.RefreshScheduler
import kotlinx.coroutines.launch

/** 서버와 상관없는 앱 설정. 서버별 설정(주소, 토큰, 경고 온도)은 서버 편집 화면에 있다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val c = LocalEmberColors.current
    val store = context.container.serverStore
    val scope = rememberCoroutineScope()
    val settings by remember { store.appSettings }.collectAsState(initial = null)

    EmberScaffold("설정", onBack) { padding ->
        Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("갱신 주기", color = c.text)
            Text("모든 서버를 이 주기로 갱신합니다. 안드로이드 최소값은 15분입니다.", color = c.textDim)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSettings.REFRESH_OPTIONS.forEach { m ->
                    FilterChip(
                        selected = settings?.refreshMinutes == m,
                        enabled = settings != null,
                        onClick = {
                            scope.launch {
                                store.setRefreshMinutes(m)
                                RefreshScheduler.schedulePeriodic(context, m, replace = true)
                            }
                        },
                        label = { Text("${m}분") },
                    )
                }
            }
        }
    }
}
