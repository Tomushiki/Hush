package com.margycode.hush.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Phone-side preferences. The server keeps its own copy in [Protocol.SERVER_STATE]
 * so hibernation keeps working while the UI is dead; these are the values the UI
 * pushes on every fresh connection.
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("hush", Context.MODE_PRIVATE)

    var config: BreventConfig
        get() = BreventConfig.fromJson(
            sp.getString(KEY_CONFIG, null)?.let { runCatching { JSONObject(it) }.getOrNull() },
        )
        set(value) = sp.edit().putString(KEY_CONFIG, value.toJson().toString()).apply()

    var brevent: Set<String>
        get() = sp.getString(KEY_BREVENT, null).toStringSet()
        set(value) = sp.edit().putString(KEY_BREVENT, JSONArray(value.toList()).toString()).apply()

    var priority: Set<String>
        get() = sp.getString(KEY_PRIORITY, null).toStringSet()
        set(value) = sp.edit().putString(KEY_PRIORITY, JSONArray(value.toList()).toString()).apply()

    var startOnBoot: Boolean
        get() = sp.getBoolean(KEY_START_ON_BOOT, true)
        set(value) = sp.edit().putBoolean(KEY_START_ON_BOOT, value).apply()

    var keepAlive: Boolean
        get() = sp.getBoolean(KEY_KEEP_ALIVE, true)
        set(value) = sp.edit().putBoolean(KEY_KEEP_ALIVE, value).apply()

    var eventNotifications: Boolean
        get() = sp.getBoolean(KEY_EVENT_NOTIFICATIONS, true)
        set(value) = sp.edit().putBoolean(KEY_EVENT_NOTIFICATIONS, value).apply()

    var rootGranted: Boolean
        get() = sp.getBoolean(KEY_ROOT_GRANTED, false)
        set(value) = sp.edit().putBoolean(KEY_ROOT_GRANTED, value).apply()

    var everSynced: Boolean
        get() = sp.getBoolean(KEY_EVER_SYNCED, false)
        set(value) = sp.edit().putBoolean(KEY_EVER_SYNCED, value).apply()

    var setupDismissed: Boolean
        get() = sp.getBoolean(KEY_SETUP_DISMISSED, false)
        set(value) = sp.edit().putBoolean(KEY_SETUP_DISMISSED, value).apply()

    /** 0 = follow system, 1 = light, 2 = dark. */
    var themeMode: Int
        get() = sp.getInt(KEY_THEME_MODE, 0)
        set(value) = sp.edit().putInt(KEY_THEME_MODE, value.coerceIn(0, 2)).apply()

    var dynamicColor: Boolean
        get() = sp.getBoolean(KEY_DYNAMIC_COLOR, false)
        set(value) = sp.edit().putBoolean(KEY_DYNAMIC_COLOR, value).apply()

    var appConfigs: Map<String, AppConfig>
        get() = runCatching {
            val obj = JSONObject(sp.getString(KEY_APP_CONFIGS, "{}"))
            obj.keys().asSequence().associateWith { key ->
                AppConfig.fromJson(obj.optJSONObject(key))
            }
        }.getOrDefault(emptyMap())
        set(value) {
            val obj = JSONObject()
            value.forEach { (pkg, cfg) -> obj.put(pkg, cfg.toJson()) }
            sp.edit().putString(KEY_APP_CONFIGS, obj.toString()).apply()
        }

    var recentEvents: List<ServerEvent>
        get() = runCatching {
            val array = JSONArray(sp.getString(KEY_EVENTS, "[]"))
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let(ServerEvent::fromJson)
            }
        }.getOrDefault(emptyList())
        set(value) {
            val array = JSONArray()
            value.take(50).forEach { array.put(it.toJson()) }
            sp.edit().putString(KEY_EVENTS, array.toString()).apply()
        }

    val token: String
        get() {
            val existing = sp.getString(KEY_TOKEN, null)
            if (existing != null && existing.length >= 24) return existing
            val bytes = ByteArray(24)
            SecureRandom().nextBytes(bytes)
            val token = bytes.joinToString("") { "%02x".format(it) }
            sp.edit().putString(KEY_TOKEN, token).apply()
            return token
        }

    var lastSyncedServerStartedAt: Long
        get() = sp.getLong(KEY_LAST_SERVER_START, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_SERVER_START, value).apply()

    private fun String?.toStringSet(): Set<String> {
        if (this.isNullOrBlank()) return emptySet()
        return runCatching {
            val array = JSONArray(this)
            (0 until array.length()).map { array.optString(it) }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private companion object {
        const val KEY_CONFIG = "config"
        const val KEY_BREVENT = "brevent_list"
        const val KEY_PRIORITY = "priority_list"
        const val KEY_START_ON_BOOT = "start_on_boot"
        const val KEY_KEEP_ALIVE = "keep_alive"
        const val KEY_EVENT_NOTIFICATIONS = "event_notifications"
        const val KEY_ROOT_GRANTED = "root_granted"
        const val KEY_EVER_SYNCED = "ever_synced"
        const val KEY_SETUP_DISMISSED = "setup_dismissed"
        const val KEY_EVENTS = "recent_events"
        const val KEY_TOKEN = "server_token"
        const val KEY_LAST_SERVER_START = "last_server_start"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_APP_CONFIGS = "app_configs"
    }
}
