package dev.ember.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as GlanceColor
import dev.ember.R
import dev.ember.container
import dev.ember.data.FetchError
import dev.ember.data.ServerState
import dev.ember.data.ServiceLevel
import dev.ember.data.display
import dev.ember.data.sortedForDisplay
import dev.ember.ui.DarkEmberColors
import dev.ember.ui.EmberColors
import dev.ember.ui.LightEmberColors
import dev.ember.ui.MainActivity
import dev.ember.work.RefreshScheduler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private val SMALL = DpSize(110.dp, 110.dp)
private val WIDE = DpSize(250.dp, 110.dp)

private const val MAX_SERVICES = 4
private const val STALE_MINUTES = 30L

/** 위젯마다 저장하는 "보여 줄 서버 id". 없거나 지워진 서버면 첫 번째 서버를 보여 준다. */
val WidgetServerIdKey = stringPreferencesKey("server_id")

private val RefreshServerParam = ActionParameters.Key<String>("server_id")

/** 앱과 같은 팔레트를 낮/밤 색으로 묶는다. */
private object WColors {
    private fun dn(pick: (EmberColors) -> Color): GlanceColor =
        ColorProvider(day = pick(LightEmberColors), night = pick(DarkEmberColors))

    val surface = dn { it.surface }
    val track = dn { it.track }
    val divider = dn { it.divider }
    val text = dn { it.text }
    val textDim = dn { it.textDim }
    val textFaint = dn { it.textFaint }
    val good = dn { it.good }
    val warn = dn { it.warn }
    val bad = dn { it.bad }
}

class EmberWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.container.repository
        provideContent {
            val state by repo.state.collectAsState(initial = null)
            val pinnedId = currentState(WidgetServerIdKey)
            val app = state
            val server = app?.let { it.server(pinnedId) ?: it.servers.firstOrNull() }
            val refreshing by remember(server?.id) { RefreshScheduler.refreshingFlow(context, server?.id) }
                .collectAsState(initial = false)

            WidgetContent(loaded = app != null, server = server, refreshing = refreshing)
        }
    }
}

class EmberWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EmberWidget()
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RefreshScheduler.refreshNow(context, parameters[RefreshServerParam])
    }
}

@Composable
private fun open(uri: String): Action {
    val context = LocalContext.current
    return actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri), context, MainActivity::class.java))
}

private fun style(color: GlanceColor, size: TextUnit, weight: FontWeight = FontWeight.Normal, mono: Boolean = false) =
    TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = if (mono) FontFamily.Monospace else null)

@Composable
private fun WidgetContent(loaded: Boolean, server: ServerState?, refreshing: Boolean) {
    val root = GlanceModifier
        .fillMaxSize()
        .background(WColors.surface)
        .cornerRadius(24.dp)
        .padding(horizontal = 16.dp, vertical = 14.dp)

    when {
        !loaded -> Box(root, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = WColors.textDim) }

        server == null -> Box(root.clickable(open("ember://servers/new")), contentAlignment = Alignment.Center) {
            Text("서버를 추가해 주세요", style = style(WColors.textDim, 13.sp))
        }

        else -> {
            val wide = LocalSize.current.width >= WIDE.width
            val base = "ember://server/${server.id}"
            Row(root.clickable(open(base))) {
                Summary(server, refreshing, base, GlanceModifier.defaultWeight().fillMaxHeight())
                if (wide) {
                    Spacer(GlanceModifier.width(16.dp))
                    Box(GlanceModifier.width(1.dp).fillMaxHeight().background(WColors.divider)) {}
                    Spacer(GlanceModifier.width(16.dp))
                    Services(server, base, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
        }
    }
}

/** 왼쪽 칸: 서버 이름, 새로고침, 온도, 부하, 갱신 시각. 2×2에서는 이것만 보인다. */
@Composable
private fun Summary(server: ServerState, refreshing: Boolean, base: String, modifier: GlanceModifier) {
    val status = server.status
    val temp = status?.cpu?.tempC
    val hot = server.isHot
    val usage = status?.cpu?.usage ?: 0.0

    Column(modifier) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                server.config.name,
                modifier = GlanceModifier.defaultWeight(),
                style = style(WColors.textDim, 13.sp, FontWeight.Medium, mono = true),
                maxLines = 1,
            )
            if (refreshing) {
                CircularProgressIndicator(GlanceModifier.size(18.dp), color = WColors.textDim)
            } else {
                Image(
                    ImageProvider(R.drawable.ic_refresh),
                    contentDescription = "새로고침",
                    colorFilter = ColorFilter.tint(WColors.textDim),
                    modifier = GlanceModifier.size(20.dp).clickable(
                        actionRunCallback<RefreshAction>(actionParametersOf(RefreshServerParam to server.id))
                    ),
                )
            }
        }

        Column(
            GlanceModifier.defaultWeight().fillMaxWidth().clickable(open("$base/temp")),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                temp?.let { "${it.roundToInt()}°" } ?: "--°",
                style = style(if (hot) WColors.warn else WColors.text, 48.sp, FontWeight.Bold),
            )
            Text(
                when {
                    status == null && server.cache.error == FetchError.UNAUTHORIZED -> "설정 확인 필요"
                    status == null && server.cache.error == FetchError.UNREACHABLE -> "연결 안 됨"
                    status == null -> "새로고침을 눌러 주세요"
                    hot -> "쓰로틀링 중"
                    else -> "CPU 온도"
                },
                style = style(if (hot) WColors.warn else WColors.textDim, 14.sp),
            )
        }

        Column(GlanceModifier.fillMaxWidth().clickable(open("$base/load"))) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text("부하", modifier = GlanceModifier.defaultWeight(), style = style(WColors.textDim, 11.sp))
                Text("${(usage * 100).roundToInt()}%", style = style(if (hot) WColors.warn else WColors.text, 15.sp, FontWeight.Medium))
            }
            Spacer(GlanceModifier.height(6.dp))
            LinearProgressIndicator(
                progress = usage.toFloat(),
                modifier = GlanceModifier.fillMaxWidth().height(6.dp).cornerRadius(3.dp),
                color = if (hot) WColors.warn else WColors.text,
                backgroundColor = WColors.track,
            )
            Spacer(GlanceModifier.height(6.dp))
            UpdatedAt(server)
        }
    }
}

@Composable
private fun UpdatedAt(server: ServerState) {
    val fetchedAt = server.cache.fetchedAt
    val suffix = when (server.cache.error) {
        FetchError.UNREACHABLE -> " · 연결 안 됨"
        FetchError.UNAUTHORIZED -> " · 설정 확인 필요"
        null -> ""
    }
    if (fetchedAt == null) {
        Text("갱신 전", style = style(WColors.textFaint, 12.sp), maxLines = 1)
        return
    }
    val ageMin = TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - fetchedAt)
    val stale = ageMin >= STALE_MINUTES
    val time = if (stale) "${ageMin}분 전" else "${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(fetchedAt))} 갱신"
    Text(time + suffix, style = style(if (stale) WColors.textFaint else WColors.textDim, 12.sp), maxLines = 1)
}

/** 오른쪽 칸 (4×2): 서비스 목록. 멈춘 것 먼저, 최대 4개. */
@Composable
private fun Services(server: ServerState, base: String, modifier: GlanceModifier) {
    val services = server.status?.services
    if (services == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("목록 없음", style = style(WColors.textDim, 13.sp))
        }
        return
    }
    val sorted = services.sortedForDisplay()
    val overflow = sorted.size - MAX_SERVICES
    Column(modifier) {
        sorted.take(MAX_SERVICES).forEach { svc ->
            val d = svc.display()
            Row(
                GlanceModifier.defaultWeight().fillMaxWidth()
                    .clickable(open("$base/service/${Uri.encode(svc.name)}")),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    svc.name,
                    modifier = GlanceModifier.defaultWeight(),
                    style = style(WColors.text, 13.sp, FontWeight.Bold, mono = true),
                    maxLines = 1,
                )
                Text(
                    d.label,
                    style = style(
                        when (d.level) {
                            ServiceLevel.OK -> WColors.good
                            ServiceLevel.WARN -> WColors.warn
                            ServiceLevel.STOPPED -> WColors.bad
                        },
                        13.sp,
                    ),
                )
            }
        }
        if (overflow > 0) {
            Text("+$overflow", style = style(WColors.textDim, 12.sp))
        }
    }
}
