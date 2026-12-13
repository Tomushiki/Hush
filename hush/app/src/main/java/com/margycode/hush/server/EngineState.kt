package com.margycode.hush.server

import com.margycode.hush.core.AppConfig
import com.margycode.hush.core.BreventConfig
import com.margycode.hush.core.HibernateMode
import com.margycode.hush.core.HibernationRecord
import com.margycode.hush.core.Protocol
import com.margycode.hush.core.ServerEvent
import com.margycode.hush.core.ServerStats
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent daemon state. It lives in /data/local/tmp so the engine keeps
 * working with the same lists after the UI is force-stopped or the device
 * reboots, even before the app is opened.
 */
class EngineState {

    private val lock = Any()
    private val file = File(Protocol.SERVER_STATE)
    private val tmpFile = File(Protocol.SERVER_STATE + ".tmp")

    private var config = BreventConfig()
    private val appConfigs = LinkedHashMap<String, AppConfig>()
    private val brevent = LinkedHashSet<String>()
    private val priority = LinkedHashSet<String>()
    private val hibernated = LinkedHashMap<String, HibernationRecord>()
    private val lastForeground = LinkedHashMap<String, Long>()
    private var stats = ServerStats()
    private val events = ArrayDeque<ServerEvent>()
    private var dirty = false

    fun load() {
        synchronized(lock) {
            if (!file.exists()) {
                ServerLog.i("no previous state at ${file.absolutePath}")
                return
            }
            runCatching {
                val json = JSONObject(file.readText())
                config = BreventConfig.fromJson(json.optJSONObject("config"))
                appConfigs.clear()
                json.optJSONObject("appConfigs")?.let { map ->
                    map.keys().forEach { key ->
                        map.optJSONObject(key)?.let { appConfigs[key] = AppConfig.fromJson(it) }
                    }
                }
                brevent.clear()
                json.optJSONArray("brevent").forEachString { brevent.add(it) }
                priority.clear()
                json.optJSONArray("priority").forEachString { priority.add(it) }
                hibernated.clear()
                json.optJSONObject("hibernated")?.let { records ->
                    records.keys().forEach { key ->
                        records.optJSONObject(key)?.let {
                            hibernated[key] = HibernationRecord.fromJson(it)
                        }
                    }
                }
                lastForeground.clear()
                json.optJSONObject("lastForeground")?.let { records ->
                    records.keys().forEach { key ->
                        lastForeground[key] = records.optLong(key, 0L)
                    }
                }
                stats = ServerStats.fromJson(json.optJSONObject("stats"))
                events.clear()
                json.optJSONArray("events")?.let { array ->
                    for (index in 0 until array.length()) {
                        array.optJSONObject(index)?.let { events.addLast(ServerEvent.fromJson(it)) }
                    }
                }
                ServerLog.i(
                    "state loaded: ${brevent.size} tracked, ${priority.size} protected, " +
                        "${hibernated.size} hibernated",
                )
            }.onFailure { ServerLog.w("cannot load state", it) }
        }
    }

    fun config(): BreventConfig = synchronized(lock) { config }

    fun setConfig(next: BreventConfig) = synchronized(lock) {
        if (config != next) {
            config = next
            dirty = true
        }
    }

    fun appConfigs(): Map<String, AppConfig> = synchronized(lock) { appConfigs.toMap() }

    fun appConfigOverride(packageName: String): AppConfig? = synchronized(lock) { appConfigs[packageName] }

    fun setAppConfigs(next: Map<String, AppConfig>) = synchronized(lock) {
        if (appConfigs.toMap() != next) {
            appConfigs.clear()
            appConfigs.putAll(next)
            dirty = true
        }
    }

    fun setAppConfig(packageName: String, config: AppConfig) = synchronized(lock) {
        if (appConfigs[packageName] != config) {
            appConfigs[packageName] = config
            dirty = true
        }
    }

    /**
     * The config that actually applies to [packageName]: per-app overrides win
     * over the global config wherever they are non-null.
     */
    fun effectiveConfig(packageName: String): BreventConfig = synchronized(lock) {
        val override = appConfigs[packageName]
        if (override == null) config else override.mergeInto(config)
    }

    fun lists(): Pair<Set<String>, Set<String>> = synchronized(lock) {
        brevent.toSet() to priority.toSet()
    }

    fun tracked(): Set<String> = synchronized(lock) { brevent.toSet() }

    fun priority(): Set<String> = synchronized(lock) { priority.toSet() }

    fun setLists(tracked: Collection<String>, protected: Collection<String>) = synchronized(lock) {
        val trackSet = LinkedHashSet(tracked)
        val prioritySet = LinkedHashSet(protected)
        if (brevent != trackSet || priority != prioritySet) {
            brevent.clear()
            brevent.addAll(trackSet)
            priority.clear()
            priority.addAll(prioritySet)
            dirty = true
        }
    }

    fun hibernated(): Map<String, HibernationRecord> = synchronized(lock) { hibernated.toMap() }

    fun lastForeground(): Map<String, Long> = synchronized(lock) { lastForeground.toMap() }

    fun stats(): ServerStats = synchronized(lock) { stats }

    fun events(): List<ServerEvent> = synchronized(lock) { events.toList() }

    fun noteForeground(packageName: String?, now: Long): HibernationRecord? =
        synchronized(lock) {
            if (packageName.isNullOrEmpty()) return@synchronized null
            val previous = lastForeground[packageName]
            lastForeground[packageName] = now
            if (previous == null || now - previous > 60_000) dirty = true
            hibernated.remove(packageName)
        }

    fun hibernation(packageName: String): HibernationRecord? =
        synchronized(lock) { hibernated[packageName] }

    fun markHibernated(
        packageName: String,
        mode: HibernateMode,
        at: Long,
    ) = synchronized(lock) {
        hibernated[packageName] = HibernationRecord(mode, at)
        stats = if (mode == HibernateMode.STANDBY) {
            stats.copy(
                totalStandby = stats.totalStandby + 1,
                lastActionAt = at,
            )
        } else {
            stats.copy(
                totalForceStop = stats.totalForceStop + 1,
                lastActionAt = at,
            )
        }
        addEventLocked(
            if (mode == HibernateMode.STANDBY) "standby" else "force_stop",
            packageName,
            if (mode == HibernateMode.STANDBY) "Standby" else "Force-stopped",
            at,
        )
        dirty = true
    }

    fun markRestored(packageName: String, at: Long) = synchronized(lock) {
        if (hibernated.remove(packageName) != null) {
            stats = stats.copy(
                totalRestore = stats.totalRestore + 1,
                lastActionAt = at,
            )
            addEventLocked("restore", packageName, "Restored", at)
            dirty = true
        }
    }

    fun addEvent(action: String, packageName: String, message: String, at: Long = System.currentTimeMillis()) =
        synchronized(lock) {
            addEventLocked(action, packageName, message, at)
            dirty = true
        }

    private fun addEventLocked(action: String, packageName: String, message: String, at: Long) {
        events.addFirst(ServerEvent(at, action, packageName, message))
        while (events.size > 100) events.removeLast()
    }

    fun prune(now: Long) = synchronized(lock) {
        val threshold = now - 7L * 24 * 60 * 60 * 1000
        hibernated.entries.removeAll { it.value.at < threshold }
        lastForeground.entries.removeAll { it.value < threshold }
        while (events.size > 100) events.removeLast()
    }

    fun saveIfDirty(force: Boolean = false) {
        synchronized(lock) {
            if (!dirty && !force) return
            val json = JSONObject()
                .put("config", config.toJson())
                .put(
                    "appConfigs",
                    JSONObject().apply {
                        appConfigs.forEach { (pkg, cfg) -> put(pkg, cfg.toJson()) }
                    },
                )
                .put("brevent", JSONArray(brevent.toList()))
                .put("priority", JSONArray(priority.toList()))
                .put(
                    "hibernated",
                    JSONObject().apply {
                        hibernated.forEach { (name, record) -> put(name, record.toJson()) }
                    },
                )
                .put(
                    "lastForeground",
                    JSONObject().apply {
                        lastForeground.forEach { (name, at) -> put(name, at) }
                    },
                )
                .put("stats", stats.toJson())
                .put("events", JSONArray().apply { events.forEach { put(it.toJson()) } })
            runCatching {
                file.parentFile?.mkdirs()
                tmpFile.writeText(json.toString())
                if (file.exists()) file.delete()
                if (!tmpFile.renameTo(file)) {
                    file.writeText(json.toString())
                    tmpFile.delete()
                }
                dirty = false
            }.onFailure { ServerLog.w("cannot save state", it) }
        }
    }

    private inline fun JSONArray?.forEachString(block: (String) -> Unit) {
        if (this == null) return
        for (index in 0 until length()) {
            val value = optString(index)
            if (value.isNotEmpty()) block(value)
        }
    }
}
