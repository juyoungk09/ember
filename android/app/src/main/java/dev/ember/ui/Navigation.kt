package dev.ember.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import dev.ember.data.Metric

/**
 * 화면과 딥링크 (명세서 3.3, 서버 여러 개 대응).
 *   ember://servers                       서버 목록
 *   ember://servers/new                   서버 추가
 *   ember://server/{id}                   서버 상세
 *   ember://server/{id}/temp | /load      온도 기록, 부하 그래프
 *   ember://server/{id}/service/{name}    서비스 상세
 */
object Routes {
    const val SERVERS = "servers"
    const val SERVER = "server/{id}"
    const val TEMP = "server/{id}/temp"
    const val LOAD = "server/{id}/load"
    const val SERVICE = "server/{id}/service/{name}"
    const val EDIT = "edit?id={id}"
    const val SETTINGS = "settings"

    fun server(id: String) = "server/$id"
    fun temp(id: String) = "server/$id/temp"
    fun load(id: String) = "server/$id/load"
    fun service(id: String, name: String) = "server/$id/service/${Uri.encode(name)}"
    fun edit(id: String? = null) = if (id == null) "edit" else "edit?id=$id"
}

private fun link(path: String) = listOf(navDeepLink { uriPattern = "ember://$path" })
private val idArg = navArgument("id") { type = NavType.StringType }

@Composable
fun EmberNavHost(nav: NavHostController) {
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = Routes.SERVERS) {
        composable(Routes.SERVERS, deepLinks = link("servers")) {
            ServerListScreen(
                onOpen = { nav.navigate(Routes.server(it)) },
                onAdd = { nav.navigate(Routes.edit()) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SERVER, arguments = listOf(idArg), deepLinks = link("server/{id}")) { e ->
            val id = e.arguments?.getString("id").orEmpty()
            ServerDetailScreen(
                serverId = id,
                onTemp = { nav.navigate(Routes.temp(id)) },
                onLoad = { nav.navigate(Routes.load(id)) },
                onService = { nav.navigate(Routes.service(id, it)) },
                onEdit = { nav.navigate(Routes.edit(id)) },
                onBack = back,
            )
        }
        composable(Routes.TEMP, arguments = listOf(idArg), deepLinks = link("server/{id}/temp")) { e ->
            HistoryScreen(e.arguments?.getString("id").orEmpty(), Metric.TEMP, back)
        }
        composable(Routes.LOAD, arguments = listOf(idArg), deepLinks = link("server/{id}/load")) { e ->
            HistoryScreen(e.arguments?.getString("id").orEmpty(), Metric.USAGE, back)
        }
        composable(
            Routes.SERVICE,
            arguments = listOf(idArg, navArgument("name") { type = NavType.StringType }),
            deepLinks = link("server/{id}/service/{name}"),
        ) { e ->
            ServiceScreen(e.arguments?.getString("id").orEmpty(), e.arguments?.getString("name").orEmpty(), back)
        }
        composable(
            Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }),
            deepLinks = link("servers/new"),
        ) { e ->
            ServerEditScreen(
                serverId = e.arguments?.getString("id"),
                onBack = back,
                onDeleted = { nav.popBackStack(Routes.SERVERS, inclusive = false) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(back)
        }
    }
}
