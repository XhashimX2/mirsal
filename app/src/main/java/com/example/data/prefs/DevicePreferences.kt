package com.example.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mirsal_prefs")

class DevicePreferences(private val context: Context) {

    private object Keys {
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val SERVER_PORT = intPreferencesKey("server_port")
        val AUTO_START_SERVER = booleanPreferencesKey("auto_start_server")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val deviceName: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEVICE_NAME] ?: defaultDeviceName()
    }

    val serverPort: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.SERVER_PORT] ?: 8080
    }

    val autoStartServer: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_START_SERVER] ?: true
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.THEME_MODE]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.DARK.name -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
    }

    suspend fun setDeviceName(name: String) {
        val clean = name.trim().ifEmpty { defaultDeviceName() }
        context.dataStore.edit { it[Keys.DEVICE_NAME] = clean }
    }

    suspend fun setServerPort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        context.dataStore.edit { it[Keys.SERVER_PORT] = safePort }
    }

    suspend fun setAutoStartServer(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START_SERVER] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    companion object {
        fun defaultDeviceName(): String {
            val model = Build.MODEL?.trim().orEmpty()
            return if (model.isNotEmpty()) model else "هاتف أندرويد"
        }
    }
}
