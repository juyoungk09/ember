package dev.ember.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private val Context.cacheDataStore by preferencesDataStore("status_cache")

/** 서버별 마지막 응답을 저장한다. 위젯은 이 값만 읽고 네트워크를 쓰지 않는다 (명세서 2장). */
class StatusCache(private val context: Context) {
    private val key = stringPreferencesKey("entries_json")
    private val serializer = MapSerializer(String.serializer(), CacheEntry.serializer())

    private fun decode(json: String?): Map<String, CacheEntry> =
        json?.let { runCatching { EmberJson.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    val entries: Flow<Map<String, CacheEntry>> = context.cacheDataStore.data.map { decode(it[key]) }

    private suspend fun update(block: (MutableMap<String, CacheEntry>) -> Unit) {
        context.cacheDataStore.edit { p ->
            val map = decode(p[key]).toMutableMap()
            block(map)
            p[key] = EmberJson.encodeToString(serializer, map)
        }
    }

    suspend fun saveSuccess(id: String, status: StatusResponse, at: Long = System.currentTimeMillis()) =
        update { it[id] = CacheEntry(status, at, null) }

    suspend fun saveError(id: String, error: FetchError) =
        update { it[id] = (it[id] ?: CacheEntry()).copy(error = error) }

    suspend fun remove(id: String) = update { it.remove(id) }
}
