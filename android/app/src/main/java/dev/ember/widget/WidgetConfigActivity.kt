package dev.ember.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import dev.ember.container
import dev.ember.ui.EmberTheme
import dev.ember.ui.LocalEmberColors
import dev.ember.ui.MainActivity
import kotlinx.coroutines.launch

/** 위젯을 놓을 때(또는 길게 눌러 다시 설정할 때) 보여 줄 서버를 고른다. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_CANCELED, result)

        setContent {
            EmberTheme {
                val colors = LocalEmberColors.current
                val scope = rememberCoroutineScope()
                val state by remember { container.repository.state }.collectAsState(initial = null)
                val servers = state?.servers

                fun pick(serverId: String) = scope.launch {
                    val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
                    updateAppWidgetState(this@WidgetConfigActivity, glanceId) { it[WidgetServerIdKey] = serverId }
                    EmberWidget().update(this@WidgetConfigActivity, glanceId)
                    setResult(RESULT_OK, result)
                    finish()
                }

                Surface(Modifier.fillMaxSize(), color = colors.page) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("위젯에 보여 줄 서버", style = MaterialTheme.typography.titleLarge)
                        when {
                            servers == null -> {}
                            servers.isEmpty() -> {
                                Text("등록된 서버가 없습니다", color = colors.textDim)
                                Button(onClick = {
                                    startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("ember://servers/new"), this@WidgetConfigActivity, MainActivity::class.java)
                                    )
                                    setResult(RESULT_OK, result) // 위젯은 놓고, 서버를 추가하면 자동으로 첫 서버를 보여 준다
                                    finish()
                                }) { Text("앱에서 서버 추가") }
                            }
                            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(servers, key = { it.id }) { s ->
                                    Surface(
                                        color = colors.surface,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth().clickable { pick(s.id) },
                                    ) {
                                        Column(Modifier.padding(16.dp)) {
                                            Text(s.config.name, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = colors.text)
                                            Text(s.config.url, color = colors.textDim, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
