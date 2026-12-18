package com.example.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.components.ChatVisuals
import com.example.ui.components.randomChatVisuals
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mirsal_prefs")

enum class OptionalNavTab(val key: String, val label: String) {
    CALLS("CALLS", "Calls"),
    DEVICES("DEVICES", "Devices"),
    LOCAL("LOCAL", "Local")
}

class DevicePreferences(private val context: Context) {

    private object Keys {
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val DEVICE_UUID = stringPreferencesKey("device_uuid")
        val SERVER_PORT = intPreferencesKey("server_port")
        val AUTO_START_SERVER = booleanPreferencesKey("auto_start_server")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")

        // Messaging & formatting preferences
        val AUTO_SPLIT_LONG_MESSAGES = booleanPreferencesKey("auto_split_long_messages")
        val MARKDOWN_ENABLED = booleanPreferencesKey("markdown_enabled")
        val CHAT_VISUALS_JSON = stringPreferencesKey("chat_visuals_json")

        // Local folder sync mappings JSON
        val SYNC_FOLDERS_JSON = stringPreferencesKey("sync_folders_json")

        // Notification & Ring preferences
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val BACKGROUND_LISTENER_ENABLED = booleanPreferencesKey("background_listener_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val HEADS_UP_ENABLED = booleanPreferencesKey("heads_up_enabled")
        val MESSAGE_SOUND_URI = stringPreferencesKey("message_sound_uri")
        val CALL_RINGTONE_URI = stringPreferencesKey("call_ringtone_uri")

        // Customizable bottom navigation tabs
        val VISIBLE_OPTIONAL_TABS = stringSetPreferencesKey("visible_optional_tabs")
    }

    val deviceName: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEVICE_NAME] ?: defaultDeviceName()
    }

    val serverPort: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.SERVER_PORT] ?: 8080
    }

    // Local servers are OFF by default; primary workflow is Cloud Sync
    val autoStartServer: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_START_SERVER] ?: false
    }

    // Default to Dark Mode
    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.THEME_MODE]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.SYSTEM.name -> ThemeMode.SYSTEM
            else -> ThemeMode.DARK
        }
    }

    // Default to Obsidian Violet palette
    val accentPalette: Flow<AppAccentPalette> = context.dataStore.data.map { prefs ->
        AppAccentPalette.entries.firstOrNull { it.name == prefs[Keys.ACCENT_PALETTE] }
            ?: AppAccentPalette.OBSIDIAN_VIOLET
    }

    val autoSplitLongMessages: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_SPLIT_LONG_MESSAGES] ?: true
    }

    val markdownEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.MARKDOWN_ENABLED] ?: true
    }

    val chatVisualsMap: Flow<Map<String, ChatVisuals>> = context.dataStore.data.map { prefs ->
        parseChatVisualsJson(prefs[Keys.CHAT_VISUALS_JSON])
    }

    val syncFoldersJson: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.SYNC_FOLDERS_JSON] ?: "[]"
    }

    val notificationsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.NOTIFICATIONS_ENABLED] ?: true
    }

    val backgroundListenerEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.BACKGROUND_LISTENER_ENABLED] ?: true
    }

    val vibrationEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.VIBRATION_ENABLED] ?: true
    }

    val headsUpEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.HEADS_UP_ENABLED] ?: true
    }

    val messageSoundUri: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.MESSAGE_SOUND_URI]?.takeIf { it.isNotBlank() }
    }

    val callRingtoneUri: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.CALL_RINGTONE_URI]?.takeIf { it.isNotBlank() }
    }

    val visibleOptionalTabs: Flow<Set<OptionalNavTab>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.VISIBLE_OPTIONAL_TABS]
            ?: setOf(OptionalNavTab.CALLS.key, OptionalNavTab.DEVICES.key)
        raw.mapNotNull { key -> OptionalNavTab.entries.firstOrNull { it.key == key } }.toSet()
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.dataStore.data.first()[Keys.DEVICE_UUID]
        if (!current.isNullOrBlank()) return current
        val modelSlug = (Build.MODEL ?: "android")
            .replace(Regex("[^a-zA-Z0-9]"), "_")
            .take(18)
            .ifBlank { "android" }
        val generated = "dev_${modelSlug}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        context.dataStore.edit { it[Keys.DEVICE_UUID] = generated }
        return generated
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

    suspend fun setAccentPalette(palette: AppAccentPalette) {
        context.dataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setAutoSplitLongMessages(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SPLIT_LONG_MESSAGES] = enabled }
    }

    suspend fun setMarkdownEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MARKDOWN_ENABLED] = enabled }
    }

    suspend fun setChatVisual(chatId: String, visuals: ChatVisuals) {
        context.dataStore.edit { prefs ->
            val current = parseChatVisualsJson(prefs[Keys.CHAT_VISUALS_JSON]).toMutableMap()
            current[chatId] = visuals
            prefs[Keys.CHAT_VISUALS_JSON] = encodeChatVisualsJson(current)
        }
    }

    suspend fun randomizeChatVisual(chatId: String): ChatVisuals {
        var chosen = randomChatVisuals()
        context.dataStore.edit { prefs ->
            val current = parseChatVisualsJson(prefs[Keys.CHAT_VISUALS_JSON]).toMutableMap()
            val prevEmoji = current[chatId]?.emoji
            chosen = randomChatVisuals(prevEmoji)
            current[chatId] = chosen
            prefs[Keys.CHAT_VISUALS_JSON] = encodeChatVisualsJson(current)
        }
        return chosen
    }

    suspend fun setSyncFoldersJson(json: String) {
        context.dataStore.edit { it[Keys.SYNC_FOLDERS_JSON] = json }
    }

    suspend fun getSyncFoldersJsonOnce(): String {
        return context.dataStore.data.first()[Keys.SYNC_FOLDERS_JSON] ?: "[]"
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setBackgroundListenerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_LISTENER_ENABLED] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setHeadsUpEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HEADS_UP_ENABLED] = enabled }
    }

    suspend fun setMessageSoundUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(Keys.MESSAGE_SOUND_URI)
            else prefs[Keys.MESSAGE_SOUND_URI] = uri
        }
    }

    suspend fun setCallRingtoneUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(Keys.CALL_RINGTONE_URI)
            else prefs[Keys.CALL_RINGTONE_URI] = uri
        }
    }

    suspend fun setOptionalTabVisible(tab: OptionalNavTab, visible: Boolean) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.VISIBLE_OPTIONAL_TABS]
                ?: setOf(OptionalNavTab.CALLS.key, OptionalNavTab.DEVICES.key)).toMutableSet()
            if (visible) current.add(tab.key) else current.remove(tab.key)
            prefs[Keys.VISIBLE_OPTIONAL_TABS] = current
        }
    }

    suspend fun exportAllPreferencesJson(): JSONObject {
        val prefs = context.dataStore.data.first()
        return JSONObject().apply {
            put("deviceName", prefs[Keys.DEVICE_NAME] ?: defaultDeviceName())
            put("serverPort", prefs[Keys.SERVER_PORT] ?: 8080)
            put("autoStartServer", prefs[Keys.AUTO_START_SERVER] ?: false)
            put("themeMode", prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            put("accentPalette", prefs[Keys.ACCENT_PALETTE] ?: AppAccentPalette.OBSIDIAN_VIOLET.name)
            put("autoSplitLongMessages", prefs[Keys.AUTO_SPLIT_LONG_MESSAGES] ?: true)
            put("markdownEnabled", prefs[Keys.MARKDOWN_ENABLED] ?: true)
            put("chatVisualsJson", prefs[Keys.CHAT_VISUALS_JSON] ?: "{}")
            put("syncFoldersJson", prefs[Keys.SYNC_FOLDERS_JSON] ?: "[]")
            put("notificationsEnabled", prefs[Keys.NOTIFICATIONS_ENABLED] ?: true)
            put("backgroundListenerEnabled", prefs[Keys.BACKGROUND_LISTENER_ENABLED] ?: true)
            put("vibrationEnabled", prefs[Keys.VIBRATION_ENABLED] ?: true)
            put("headsUpEnabled", prefs[Keys.HEADS_UP_ENABLED] ?: true)
            prefs[Keys.MESSAGE_SOUND_URI]?.let { put("messageSoundUri", it) }
            prefs[Keys.CALL_RINGTONE_URI]?.let { put("callRingtoneUri", it) }
            val tabsArr = JSONArray()
            val tabs = prefs[Keys.VISIBLE_OPTIONAL_TABS]
                ?: setOf(OptionalNavTab.CALLS.key, OptionalNavTab.DEVICES.key)
            tabs.forEach { tabsArr.put(it) }
            put("visibleOptionalTabs", tabsArr)
        }
    }

    suspend fun importAllPreferencesJson(json: JSONObject) {
        context.dataStore.edit { prefs ->
            json.optString("deviceName").takeIf { it.isNotBlank() }?.let { prefs[Keys.DEVICE_NAME] = it }
            if (json.has("serverPort")) prefs[Keys.SERVER_PORT] = json.optInt("serverPort", 8080).coerceIn(1024, 65535)
            if (json.has("autoStartServer")) prefs[Keys.AUTO_START_SERVER] = json.optBoolean("autoStartServer", false)
            json.optString("themeMode").takeIf { it.isNotBlank() }?.let { prefs[Keys.THEME_MODE] = it }
            json.optString("accentPalette").takeIf { it.isNotBlank() }?.let { prefs[Keys.ACCENT_PALETTE] = it }
            if (json.has("autoSplitLongMessages")) prefs[Keys.AUTO_SPLIT_LONG_MESSAGES] = json.optBoolean("autoSplitLongMessages", true)
            if (json.has("markdownEnabled")) prefs[Keys.MARKDOWN_ENABLED] = json.optBoolean("markdownEnabled", true)
            json.optString("chatVisualsJson").takeIf { it.isNotBlank() }?.let { prefs[Keys.CHAT_VISUALS_JSON] = it }
            json.optString("syncFoldersJson").takeIf { it.isNotBlank() }?.let { prefs[Keys.SYNC_FOLDERS_JSON] = it }
            if (json.has("notificationsEnabled")) prefs[Keys.NOTIFICATIONS_ENABLED] = json.optBoolean("notificationsEnabled", true)
            if (json.has("backgroundListenerEnabled")) prefs[Keys.BACKGROUND_LISTENER_ENABLED] = json.optBoolean("backgroundListenerEnabled", true)
            if (json.has("vibrationEnabled")) prefs[Keys.VIBRATION_ENABLED] = json.optBoolean("vibrationEnabled", true)
            if (json.has("headsUpEnabled")) prefs[Keys.HEADS_UP_ENABLED] = json.optBoolean("headsUpEnabled", true)
            if (json.has("messageSoundUri")) {
                val v = json.optString("messageSoundUri")
                if (v.isBlank()) prefs.remove(Keys.MESSAGE_SOUND_URI) else prefs[Keys.MESSAGE_SOUND_URI] = v
            }
            if (json.has("callRingtoneUri")) {
                val v = json.optString("callRingtoneUri")
                if (v.isBlank()) prefs.remove(Keys.CALL_RINGTONE_URI) else prefs[Keys.CALL_RINGTONE_URI] = v
            }
            val tabsArr = json.optJSONArray("visibleOptionalTabs")
            if (tabsArr != null) {
                val set = mutableSetOf<String>()
                for (i in 0 until tabsArr.length()) {
                    tabsArr.optString(i).takeIf { it.isNotBlank() }?.let { set.add(it) }
                }
                prefs[Keys.VISIBLE_OPTIONAL_TABS] = set
            }
        }
    }

    private fun parseChatVisualsJson(raw: String?): Map<String, ChatVisuals> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, ChatVisuals>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = obj.optJSONObject(k) ?: continue
                val colorHex = item.optLong("colorHex", 0xFF6D28D9)
                val emoji = item.optString("emoji", "💬").ifBlank { "💬" }
                result[k] = ChatVisuals(colorHex = colorHex, emoji = emoji)
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeChatVisualsJson(map: Map<String, ChatVisuals>): String {
        val root = JSONObject()
        map.forEach { (k, v) ->
            root.put(k, JSONObject().apply {
                put("colorHex", v.colorHex)
                put("emoji", v.emoji)
            })
        }
        return root.toString()
    }

    companion object {
        fun defaultDeviceName(): String {
            val model = Build.MODEL?.trim().orEmpty()
            return if (model.isNotEmpty()) model else "Android Device"
        }
    }
}
