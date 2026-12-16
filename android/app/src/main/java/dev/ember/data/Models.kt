package dev.ember.data

import kotlinx.serialization.Serializable

/** `GET /v1/status` 응답 (명세서 5.2). */
@Serializable
data class StatusResponse(
    val host: String,
    val time: String,
    val cpu: Cpu,
    /** Docker 소켓을 못 읽으면 null. */
    val services: List<Service>? = null,
)

@Serializable
data class Cpu(
    /** 온도 센서를 못 읽으면 null. */
    val tempC: Double? = null,
    /** 0.0 ~ 1.0 */
    val usage: Double = 0.0,
    val load: List<Double> = emptyList(),
)

@Serializable
data class Service(
    val name: String,
    val state: String,
    val health: String? = null,
    val exitCode: Int? = null,
)

/** 앱에 등록한 서버 하나. 토큰은 여기 두지 않고 [ServerStore]가 암호화해 따로 저장한다. */
@Serializable
data class ServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val warnTempC: Int = DEFAULT_WARN_TEMP_C,
) {
    companion object {
        const val DEFAULT_WARN_TEMP_C = 80 // [결정 필요] Rock 5T 쓰로틀링 시작점 확인
    }
}

/** 마지막 갱신 실패 이유. */
@Serializable
enum class FetchError { UNREACHABLE, UNAUTHORIZED }

/** 서버 하나의 마지막 응답. */
@Serializable
data class CacheEntry(
    val status: StatusResponse? = null,
    /** 마지막으로 성공한 시각 (epoch ms). */
    val fetchedAt: Long? = null,
    /** 마지막 시도가 실패했으면 그 이유. 성공하면 null. */
    val error: FetchError? = null,
)

/** `GET /v1/history` 응답. points는 [유닉스 초, 값]. */
@Serializable
data class HistoryResponse(
    val metric: String,
    val step: Int = 60,
    val points: List<List<Double>> = emptyList(),
)

data class HistoryPoint(val epochSec: Long, val value: Double)

fun HistoryResponse.toPoints(): List<HistoryPoint> =
    points.mapNotNull { p -> if (p.size >= 2) HistoryPoint(p[0].toLong(), p[1]) else null }

enum class Metric(val apiName: String) { TEMP("temp"), USAGE("usage") }

/** `GET /v1/services/{name}` 응답. */
@Serializable
data class ServiceDetail(
    val name: String,
    val state: String,
    val health: String? = null,
    val exitCode: Int? = null,
    val image: String = "",
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val restartCount: Int = 0,
    val restartable: Boolean = false,
) {
    fun asService() = Service(name, state, health, exitCode)
}

@Serializable
data class RestartResponse(val name: String, val restarted: Boolean)

@Serializable
data class ErrorResponse(val error: String = "")
