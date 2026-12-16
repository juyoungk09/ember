package dev.ember.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ServiceStatusTest {
    @Test
    fun stoppedFirstThenByName() {
        val sorted = listOf(
            Service("portfolio", "running"),
            Service("bot", "exited", exitCode = 1),
            Service("agent", "running"),
            Service("booking", "running", health = "unhealthy"),
        ).sortedForDisplay().map { it.name }
        assertEquals(listOf("bot", "agent", "booking", "portfolio"), sorted)
    }

    @Test
    fun labels() {
        assertEquals("실행 중", Service("a", "running", "healthy").display().label)
        assertEquals("■ 멈춤", Service("a", "dead").display().label)
        assertEquals("재시작 중", Service("a", "restarting").display().label)
        assertEquals("응답 없음", Service("a", "running", "unhealthy").display().label)
    }

    @Test
    fun parsesSpecExample() {
        val json = """
            {"host":"rock5t","time":"2026-12-16T03:00:00Z",
             "cpu":{"tempC":62.4,"usage":0.34,"load":[0.82,0.71,0.65]},
             "services":[{"name":"portfolio","state":"running","health":"healthy"},
                         {"name":"bot","state":"exited","exitCode":1}]}
        """.trimIndent()
        val s = EmberJson.decodeFromString(StatusResponse.serializer(), json)
        assertEquals(62.4, s.cpu.tempC!!, 0.0)
        assertEquals(1, s.services!![1].exitCode)

        val nulls = EmberJson.decodeFromString(StatusResponse.serializer(), 
            """{"host":"h","time":"t","cpu":{"tempC":null,"usage":0,"load":[0,0,0]},"services":null}"""
        )
        assertEquals(null, nulls.cpu.tempC)
        assertEquals(null, nulls.services)
    }
}
