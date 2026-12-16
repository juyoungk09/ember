package dev.ember.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.ember.container
import dev.ember.data.ServerConfig
import dev.ember.data.ServerStore
import dev.ember.work.RefreshScheduler
import kotlinx.coroutines.launch

/** 서버 추가(serverId == null) 또는 편집. */
@Composable
fun ServerEditScreen(serverId: String?, onBack: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    val c = LocalEmberColors.current
    val repo = context.container.repository
    val store = context.container.serverStore
    val scope = rememberCoroutineScope()
    val isNew = serverId == null

    var loaded by rememberSaveable { mutableStateOf(isNew) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var warn by rememberSaveable { mutableStateOf(ServerConfig.DEFAULT_WARN_TEMP_C.toString()) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(serverId) {
        if (loaded || serverId == null) return@LaunchedEffect
        store.get(serverId)?.let {
            name = it.name
            url = it.url
            warn = it.warnTempC.toString()
        }
        loaded = true
    }

    val urlValid = isAllowedServerUrl(url)

    EmberScaffold(if (isNew) "서버 추가" else "서버 편집", onBack) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("이름") },
                placeholder = { Text("비우면 주소의 호스트 이름") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("서버 주소") },
                placeholder = { Text("https://rock5t.example.ts.net") },
                singleLine = true,
                isError = url.isNotBlank() && !urlValid,
                supportingText = { if (url.isNotBlank() && !urlValid) Text("https:// 로 시작해야 합니다") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("토큰") },
                placeholder = { if (!isNew) Text("바꾸지 않으려면 비워 두세요") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = warn,
                onValueChange = { warn = it.filter(Char::isDigit).take(3) },
                label = { Text("경고 온도 (°C)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = loaded && urlValid && (!isNew || token.isNotBlank()),
                colors = ButtonDefaults.buttonColors(containerColor = c.text, contentColor = c.page),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        val trimmedUrl = url.trim().trimEnd('/')
                        val server = ServerConfig(
                            id = serverId ?: ServerStore.newId(),
                            name = name.trim().ifBlank { Uri.parse(trimmedUrl).host ?: trimmedUrl },
                            url = trimmedUrl,
                            warnTempC = warn.toIntOrNull() ?: ServerConfig.DEFAULT_WARN_TEMP_C,
                        )
                        repo.saveServer(server, token.takeIf { it.isNotBlank() })
                        RefreshScheduler.refreshNow(context, server.id)
                        onBack()
                    }
                },
            ) { Text("저장") }

            if (!isNew) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("서버 삭제", color = c.bad)
                }
            }
        }
    }

    if (confirmDelete && serverId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("서버 삭제") },
            text = { Text("$name 서버와 저장된 토큰을 지웁니다. 이 서버를 보여 주던 위젯은 첫 번째 서버로 바뀝니다.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        repo.deleteServer(serverId)
                        onDeleted()
                    }
                }) { Text("삭제", color = c.bad) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}

private val LOCAL_HOSTS = setOf("10.0.2.2", "localhost", "127.0.0.1")

/**
 * 앱은 평문 HTTP를 막아 두었으므로 https만 받는다.
 * 디버그 빌드에서만 에뮬레이터/PC 테스트용으로 로컬 주소의 http를 허용한다 (src/debug의 network_security_config와 같은 목록).
 */
fun isAllowedServerUrl(raw: String, debug: Boolean = dev.ember.BuildConfig.DEBUG): Boolean {
    val url = raw.trim()
    if (url.startsWith("https://") && url.length > "https://".length) return true
    if (!debug || !url.startsWith("http://")) return false
    val host = url.removePrefix("http://").substringBefore('/').substringBefore(':')
    return host in LOCAL_HOSTS
}
