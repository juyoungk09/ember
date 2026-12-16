package dev.ember.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.util.UUID

/** 서버와 상관없는 앱 설정. */
data class AppSettings(val refreshMinutes: Int = 15) {
    companion object {
        val REFRESH_OPTIONS = listOf(15, 30, 60)
    }
}

private val Context.serverDataStore by preferencesDataStore("servers")

/** 서버 목록과 앱 설정은 DataStore에, 서버별 토큰은 암호화된 SharedPreferences에 둔다. */
class ServerStore(private val context: Context) {
    private object Keys {
        val servers = stringPreferencesKey("servers_json")
        val refreshMinutes = intPreferencesKey("refresh_minutes")
    }

    private val listSerializer = ListSerializer(ServerConfig.serializer())

    private fun decode(json: String?): List<ServerConfig> =
        json?.let { runCatching { EmberJson.decodeFromString(listSerializer, it) }.getOrNull() }.orEmpty()

    val servers: Flow<List<ServerConfig>> = context.serverDataStore.data.map { decode(it[Keys.servers]) }

    val appSettings: Flow<AppSettings> = context.serverDataStore.data.map {
        AppSettings(refreshMinutes = it[Keys.refreshMinutes] ?: 15)
    }

    suspend fun list(): List<ServerConfig> = servers.first()

    suspend fun get(id: String): ServerConfig? = list().firstOrNull { it.id == id }

    /** 서버를 추가하거나 고친다. [token]이 null이면 기존 토큰을 그대로 둔다. */
    suspend fun upsert(server: ServerConfig, token: String?) {
        if (token != null) {
            withContext(Dispatchers.IO) { secure.edit().putString(tokenKey(server.id), token.trim()).apply() }
        }
        context.serverDataStore.edit { p ->
            val list = decode(p[Keys.servers]).toMutableList()
            val i = list.indexOfFirst { it.id == server.id }
            if (i >= 0) list[i] = server else list += server
            p[Keys.servers] = EmberJson.encodeToString(listSerializer, list)
        }
    }

    suspend fun delete(id: String) {
        context.serverDataStore.edit { p ->
            p[Keys.servers] = EmberJson.encodeToString(listSerializer, decode(p[Keys.servers]).filterNot { it.id == id })
        }
        withContext(Dispatchers.IO) { secure.edit().remove(tokenKey(id)).apply() }
    }

    suspend fun setRefreshMinutes(minutes: Int) {
        context.serverDataStore.edit { it[Keys.refreshMinutes] = minutes }
    }

    suspend fun token(id: String): String = withContext(Dispatchers.IO) {
        secure.getString(tokenKey(id), "") ?: ""
    }

    private fun tokenKey(id: String) = "token_$id"

    private val secure by lazy {
        EncryptedSharedPreferences.create(
            context,
            "ember_secure",
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString().substring(0, 8)
    }
}
