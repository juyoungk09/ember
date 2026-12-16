package dev.ember.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import retrofit2.HttpException
import java.io.IOException

sealed interface RefreshResult {
    data object Success : RefreshResult
    data object NotFound : RefreshResult
    data object Unauthorized : RefreshResult
    data object Unreachable : RefreshResult
}

/** 화면에서 바로 부르는 요청(기록, 서비스 상세, 다시 시작)의 결과. 캐시하지 않는다. */
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val kind: ApiError, val message: String? = null) : ApiResult<Nothing>
}

enum class ApiError { NO_SERVER, UNREACHABLE, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, RATE_LIMITED, SERVER }

/** 서버 하나의 설정과 마지막 응답. */
data class ServerState(val config: ServerConfig, val cache: CacheEntry) {
    val id get() = config.id
    val status get() = cache.status
    val isHot: Boolean
        get() = status?.cpu?.tempC?.let { it >= config.warnTempC } ?: false
}

/** 위젯과 앱 화면이 함께 보는 상태. */
data class EmberState(val servers: List<ServerState>, val settings: AppSettings) {
    fun server(id: String?): ServerState? = servers.firstOrNull { it.id == id }
}

class EmberRepository(
    private val store: ServerStore,
    private val cache: StatusCache,
) {
    val state: Flow<EmberState> = combine(store.servers, cache.entries, store.appSettings) { servers, entries, settings ->
        EmberState(servers.map { ServerState(it, entries[it.id] ?: CacheEntry()) }, settings)
    }

    suspend fun refresh(id: String): RefreshResult {
        val server = store.get(id) ?: return RefreshResult.NotFound
        return try {
            val status = ApiFactory.create(server.url).status("Bearer ${store.token(id)}")
            cache.saveSuccess(id, status)
            RefreshResult.Success
        } catch (e: HttpException) {
            val err = if (e.code() == 401) FetchError.UNAUTHORIZED else FetchError.UNREACHABLE
            cache.saveError(id, err)
            if (err == FetchError.UNAUTHORIZED) RefreshResult.Unauthorized else RefreshResult.Unreachable
        } catch (e: IOException) {
            cache.saveError(id, FetchError.UNREACHABLE)
            RefreshResult.Unreachable
        } catch (e: IllegalArgumentException) { // 잘못된 서버 주소
            cache.saveError(id, FetchError.UNREACHABLE)
            RefreshResult.Unreachable
        }
    }

    /** 등록된 모든 서버를 동시에 갱신한다. */
    suspend fun refreshAll(): List<RefreshResult> = coroutineScope {
        store.list().map { async { refresh(it.id) } }.awaitAll()
    }

    private suspend fun <T> call(id: String, slow: Boolean = false, block: suspend EmberApi.(auth: String) -> T): ApiResult<T> {
        val server = store.get(id) ?: return ApiResult.Err(ApiError.NO_SERVER)
        return try {
            ApiResult.Ok(ApiFactory.create(server.url, slow).block("Bearer ${store.token(id)}"))
        } catch (e: HttpException) {
            val message = e.response()?.errorBody()?.string()
                ?.let { runCatching { EmberJson.decodeFromString(ErrorResponse.serializer(), it).error }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
            val kind = when (e.code()) {
                401 -> ApiError.UNAUTHORIZED
                403 -> ApiError.FORBIDDEN
                404 -> ApiError.NOT_FOUND
                429 -> ApiError.RATE_LIMITED
                else -> ApiError.SERVER
            }
            ApiResult.Err(kind, message)
        } catch (e: IOException) {
            ApiResult.Err(ApiError.UNREACHABLE)
        } catch (e: IllegalArgumentException) {
            ApiResult.Err(ApiError.UNREACHABLE)
        }
    }

    suspend fun history(id: String, metric: Metric, minutes: Int): ApiResult<List<HistoryPoint>> =
        when (val r = call(id) { history(it, metric.apiName, minutes) }) {
            is ApiResult.Ok -> ApiResult.Ok(r.value.toPoints())
            is ApiResult.Err -> r
        }

    suspend fun serviceDetail(id: String, name: String): ApiResult<ServiceDetail> =
        call(id) { service(it, name) }

    /** 다시 시작하고, 성공하면 요약을 바로 갱신해 위젯·목록에 반영한다. */
    suspend fun restart(id: String, name: String): ApiResult<RestartResponse> {
        val r = call(id, slow = true) { restart(it, name) }
        if (r is ApiResult.Ok) refresh(id)
        return r
    }

    suspend fun saveServer(server: ServerConfig, token: String?) = store.upsert(server, token)

    suspend fun deleteServer(id: String) {
        store.delete(id)
        cache.remove(id)
    }
}
