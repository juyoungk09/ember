package dev.ember.ui

import dev.ember.data.HistoryResponse
import dev.ember.data.toPoints
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class FormatTest {
    @Test
    fun niceRangeIncludesThresholdAndEvenSteps() {
        // 58~66°에 경고 80° → 50~80은 10° 칸이 3개(홀수)라, 격자 3줄에 맞게 50~90으로 넓힌다
        val (lo, hi) = niceRange(listOf(58.0, 66.0), step = 10.0, include = 80.0)
        assertEquals(50.0, lo, 0.0)
        assertEquals(90.0, hi, 0.0)
        assertEquals(0, (((hi - lo) / 10).toInt()) % 2)
    }

    @Test
    fun niceRangeMinimumSpan() {
        val (lo, hi) = niceRange(listOf(61.0, 61.0), step = 10.0)
        assertEquals(60.0, lo, 0.0)
        assertEquals(80.0, hi, 0.0)
    }

    @Test
    fun uptime() {
        val now = Instant.parse("2026-12-16T12:00:00Z")
        assertEquals("5분", formatUptime("2026-12-16T11:55:00Z", now))
        assertEquals("2시간 13분", formatUptime("2026-12-16T09:47:00Z", now))
        assertEquals("3일 4시간", formatUptime("2026-12-13T08:00:00Z", now))
        assertEquals("0분", formatUptime("2026-12-16T12:05:00Z", now)) // 시계가 어긋나도 음수 없음
    }

    @Test
    fun historyPoints() {
        val pts = HistoryResponse("temp", 60, listOf(listOf(1765854000.0, 61.9), listOf(1.0))).toPoints()
        assertEquals(1, pts.size)
        assertEquals(1765854000L, pts[0].epochSec)
    }

    @Test
    fun serverUrlRules() {
        assertEquals(true, isAllowedServerUrl("https://rock5t.tail.ts.net", debug = false))
        assertEquals(false, isAllowedServerUrl("https://", debug = false))
        assertEquals(false, isAllowedServerUrl("http://10.0.2.2:8787", debug = false))
        assertEquals(true, isAllowedServerUrl("http://10.0.2.2:8787", debug = true))
        assertEquals(false, isAllowedServerUrl("http://192.168.0.10:8787", debug = true))
        assertEquals(false, isAllowedServerUrl("http://10.0.2.2.evil.com", debug = true))
    }
}
