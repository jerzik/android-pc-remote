package cz.remotepc.ovladac

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nastaveni")

/** Uložené nastavení aplikace. */
data class Settings(
    val host: String = "",
    val port: Int = DEFAULT_PORT,
    val token: String = "",
    val sensitivity: Float = 1.5f,
    val liveTyping: Boolean = false,
) {
    companion object {
        const val DEFAULT_PORT = 8765
    }
}

/** Čtení a zápis nastavení přes Jetpack DataStore. */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val TOKEN = stringPreferencesKey("token")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val LIVE_TYPING = booleanPreferencesKey("live_typing")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p: Preferences ->
        Settings(
            host = p[Keys.HOST] ?: "",
            port = p[Keys.PORT] ?: Settings.DEFAULT_PORT,
            token = p[Keys.TOKEN] ?: "",
            sensitivity = p[Keys.SENSITIVITY] ?: 1.5f,
            liveTyping = p[Keys.LIVE_TYPING] ?: false,
        )
    }

    suspend fun saveConnection(host: String, port: Int, token: String) {
        context.dataStore.edit {
            it[Keys.HOST] = host
            it[Keys.PORT] = port
            it[Keys.TOKEN] = token
        }
    }

    suspend fun saveSensitivity(value: Float) {
        context.dataStore.edit { it[Keys.SENSITIVITY] = value }
    }

    suspend fun saveLiveTyping(value: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_TYPING] = value }
    }
}
