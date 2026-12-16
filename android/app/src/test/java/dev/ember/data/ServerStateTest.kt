package dev.ember.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerStateTest {
    private fun status(temp: Double?) = StatusResponse("h", "t", Cpu(tempC = temp, usage = 0.3, load = listOf(0.1, 0.2, 0.3)))

    @Test
    fun hotUsesPerServerThreshold() {
        val pi = ServerConfig("a", "pi", "https://pi", warnTempC = 70)
        val rock = ServerConfig("b", "rock5t", "https://rock")
        assertTrue(ServerState(pi, CacheEntry(status(72.0))).isHot)
        assertFalse(ServerState(rock, CacheEntry(status(72.0))).isHot)
        assertFalse(ServerState(rock, CacheEntry(status(null))).isHot)
        assertFalse(ServerState(rock, CacheEntry()).isHot)
    }

    @Test
    fun lookupById() {
        val state = EmberState(
            listOf(ServerState(ServerConfig("a", "pi", "https://pi"), CacheEntry())),
            AppSettings(),
        )
        assertEquals("pi", state.server("a")?.config?.name)
        assertNull(state.server("missing"))
        assertNull(state.server(null))
    }

    @Test
    fun storageRoundTrip() {
        val servers = listOf(ServerConfig("a", "pi", "https://pi", 70), ServerConfig("b", "rock5t", "https://rock"))
        val listSer = ListSerializer(ServerConfig.serializer())
        assertEquals(servers, EmberJson.decodeFromString(listSer, EmberJson.encodeToString(listSer, servers)))

        val cache = mapOf("a" to CacheEntry(status(61.5), 1000L, FetchError.UNREACHABLE))
        val mapSer = MapSerializer(String.serializer(), CacheEntry.serializer())
        assertEquals(cache, EmberJson.decodeFromString(mapSer, EmberJson.encodeToString(mapSer, cache)))
    }
}
