package dev.ember.data

/** 서비스 상태를 화면에 보여 줄 단계로 바꾼다 (명세서 3.2). */
enum class ServiceLevel { OK, WARN, STOPPED }

data class ServiceDisplay(val level: ServiceLevel, val label: String)

fun Service.display(): ServiceDisplay = when {
    state == "exited" || state == "dead" -> ServiceDisplay(ServiceLevel.STOPPED, "■ 멈춤")
    state == "restarting" -> ServiceDisplay(ServiceLevel.WARN, "재시작 중")
    health == "unhealthy" -> ServiceDisplay(ServiceLevel.WARN, "응답 없음")
    state == "running" -> ServiceDisplay(ServiceLevel.OK, "실행 중")
    else -> ServiceDisplay(ServiceLevel.WARN, state)
}

/** 멈춘 것 먼저, 그다음 이름순. */
fun List<Service>.sortedForDisplay(): List<Service> =
    sortedWith(compareBy<Service> { it.display().level != ServiceLevel.STOPPED }.thenBy { it.name })
