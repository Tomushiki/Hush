package com.margycode.hush.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Wire model shared by the phone UI and the out-of-process server.
 *
 * Keep everything here free of Android/Compose dependencies: the server is
 * launched through app_process at boot and must be able to load this file
 * without touching the UI.
 */
object Protocol {
    /**
     * Loopback-only control port. 59526 is Brevent's historical port; Hush
     * uses its own so an old Brevent server cannot collide with it.
     */
    const val PORT = 47653
    const val VERSION = 1
    const val NAME = "hush"

    const val CMD_PING = "ping"
    const val CMD_STATUS = "status"
    const val CMD_SYNC = "sync"
    const val CMD_SET_CONFIG = "set_config"
    const val CMD_SET_LIST = "set_list"
    const val CMD_BREVENT = "brevent"
    const val CMD_RESTORE = "restore"
    const val CMD_FORCE_STOP = "force_stop"
    const val CMD_BREVENT_ALL = "brevent_all"
    const val CMD_RESTORE_ALL = "restore_all"
    const val CMD_APP_OPS = "app_ops"
    const val CMD_GOVERNOR = "governor"
    const val CMD_SHUTDOWN = "shutdown"
    const val CMD_APP_CONFIG = "app_config"

    const val SERVER_CLASS = "com.margycode.hush.server.HushServer"
    const val NICE_NAME = "hush_server"

    /** Server-private state, intentionally outside app-private storage. */
    const val SERVER_DIR = "/data/local/tmp/hush"
    const val SERVER_STATE = "$SERVER_DIR/state.json"
    const val SERVER_LOG = "$SERVER_DIR/server.log"

    const val GOVERNOR_PACKAGE = "com.aistudio.coregovernor.mt6789"
    const val GOVERNOR_CONFIG =
        "/data/data/com.aistudio.coregovernor.mt6789/files/core_governor_config.json"
}

enum class BreventMethod(val wire: String) {
    STANDBY_THEN_STOP("standby_then_stop"),
    STANDBY_ONLY("standby_only"),
    FORCE_STOP_ONLY("force_stop_only");

    companion object {
        fun fromWire(value: String?): BreventMethod =
            entries.firstOrNull { it.wire == value } ?: STANDBY_THEN_STOP
    }
}

data class BreventConfig(
    val method: BreventMethod = BreventMethod.STANDBY_THEN_STOP,
    val backgroundTimeoutSec: Int = 1800,
    val standbyTimeoutSec: Int = 3600,
    val aggressive: Boolean = false,
    val breventOnScreenOff: Boolean = true,
    val protectMedia: Boolean = true,
    val pollIntervalSec: Int = 2,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("method", method.wire)
        .put("backgroundTimeoutSec", backgroundTimeoutSec)
        .put("standbyTimeoutSec", standbyTimeoutSec)
        .put("aggressive", aggressive)
        .put("breventOnScreenOff", breventOnScreenOff)
        .put("protectMedia", protectMedia)
        .put("pollIntervalSec", pollIntervalSec)

    companion object {
        fun fromJson(json: JSONObject?): BreventConfig {
            if (json == null) return BreventConfig()
            return BreventConfig(
                method = BreventMethod.fromWire(json.optString("method")),
                backgroundTimeoutSec = json.optInt("backgroundTimeoutSec", 1800)
                    .coerceIn(60, 24 * 3600),
                standbyTimeoutSec = json.optInt("standbyTimeoutSec", 3600)
                    .coerceIn(300, 7 * 24 * 3600),
                aggressive = json.optBoolean("aggressive", false),
                breventOnScreenOff = json.optBoolean("breventOnScreenOff", true),
                protectMedia = json.optBoolean("protectMedia", true),
                pollIntervalSec = json.optInt("pollIntervalSec", 2).coerceIn(1, 15),
            )
        }
    }
}

/**
 * Per-app optional overrides of the global hibernation config. Every field is
 * nullable: a null field means "use the global value". Non-null fields win for
 * that app only. Stored per install in Prefs and synced to the daemon.
 */
data class AppConfig(
    val method: BreventMethod? = null,
    val backgroundTimeoutSec: Int? = null,
    val standbyTimeoutSec: Int? = null,
    val aggressive: Boolean? = null,
    val breventOnScreenOff: Boolean? = null,
    val protectMedia: Boolean? = null,
    val enabled: Boolean? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        method?.let { put("method", it.wire) }
        backgroundTimeoutSec?.let { put("backgroundTimeoutSec", it) }
        standbyTimeoutSec?.let { put("standbyTimeoutSec", it) }
        aggressive?.let { put("aggressive", it) }
        breventOnScreenOff?.let { put("breventOnScreenOff", it) }
        protectMedia?.let { put("protectMedia", it) }
        enabled?.let { put("enabled", it) }
    }

    /** Apply this override on top of [base]; null fields leave [base] untouched. */
    fun mergeInto(base: BreventConfig): BreventConfig = base.copy(
        method = method ?: base.method,
        backgroundTimeoutSec = backgroundTimeoutSec ?: base.backgroundTimeoutSec,
        standbyTimeoutSec = standbyTimeoutSec ?: base.standbyTimeoutSec,
        aggressive = aggressive ?: base.aggressive,
        breventOnScreenOff = breventOnScreenOff ?: base.breventOnScreenOff,
        protectMedia = protectMedia ?: base.protectMedia,
    )

    companion object {
        fun fromJson(json: JSONObject?): AppConfig = AppConfig(
            method = json?.optString("method")?.let { BreventMethod.fromWire(it) },
            backgroundTimeoutSec = if (json?.has("backgroundTimeoutSec") == true)
                json.optInt("backgroundTimeoutSec") else null,
            standbyTimeoutSec = if (json?.has("standbyTimeoutSec") == true)
                json.optInt("standbyTimeoutSec") else null,
            aggressive = if (json?.has("aggressive") == true) json.optBoolean("aggressive") else null,
            breventOnScreenOff = if (json?.has("breventOnScreenOff") == true)
                json.optBoolean("breventOnScreenOff") else null,
            protectMedia = if (json?.has("protectMedia") == true) json.optBoolean("protectMedia") else null,
            enabled = if (json?.has("enabled") == true) json.optBoolean("enabled") else null,
        )
    }
}

enum class HibernateMode(val wire: String) {
    STANDBY("standby"),
    FORCE_STOP("force_stop");

    companion object {
        fun fromWire(value: String?): HibernateMode =
            entries.firstOrNull { it.wire == value } ?: STANDBY
    }
}

data class HibernationRecord(
    val mode: HibernateMode,
    val at: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("mode", mode.wire)
        .put("at", at)

    companion object {
        fun fromJson(json: JSONObject): HibernationRecord = HibernationRecord(
            mode = HibernateMode.fromWire(json.optString("mode")),
            at = json.optLong("at", 0L),
        )
    }
}

data class ServerInfo(
    val versionName: String,
    val versionCode: Int,
    val pid: Int,
    val uid: Int,
    val mode: String,
    val startedAt: Long,
    val port: Int,
) {
    val isRoot: Boolean get() = mode == "root"

    fun toJson(): JSONObject = JSONObject()
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("pid", pid)
        .put("uid", uid)
        .put("mode", mode)
        .put("startedAt", startedAt)
        .put("port", port)

    companion object {
        fun fromJson(json: JSONObject?): ServerInfo? {
            if (json == null) return null
            return ServerInfo(
                versionName = json.optString("versionName", "?"),
                versionCode = json.optInt("versionCode", 0),
                pid = json.optInt("pid", 0),
                uid = json.optInt("uid", -1),
                mode = json.optString("mode", "unknown"),
                startedAt = json.optLong("startedAt", 0L),
                port = json.optInt("port", Protocol.PORT),
            )
        }
    }
}

data class ProcessInfo(
    val pid: Int,
    val top: Boolean,
    val processes: Int,
    val services: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("pid", pid)
        .put("top", top)
        .put("processes", processes)
        .put("services", services)

    companion object {
        fun fromJson(json: JSONObject): ProcessInfo = ProcessInfo(
            pid = json.optInt("pid", 0),
            top = json.optBoolean("top", false),
            processes = json.optInt("processes", 1),
            services = json.optInt("services", 0),
        )
    }
}

data class ServerEvent(
    val at: Long,
    val action: String,
    val packageName: String,
    val message: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("at", at)
        .put("action", action)
        .put("packageName", packageName)
        .put("message", message)

    companion object {
        fun fromJson(json: JSONObject): ServerEvent = ServerEvent(
            at = json.optLong("at", 0L),
            action = json.optString("action", "info"),
            packageName = json.optString("packageName", ""),
            message = json.optString("message", ""),
        )
    }
}

data class ServerStats(
    val totalStandby: Int = 0,
    val totalForceStop: Int = 0,
    val totalRestore: Int = 0,
    val lastActionAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("totalStandby", totalStandby)
        .put("totalForceStop", totalForceStop)
        .put("totalRestore", totalRestore)
        .put("lastActionAt", lastActionAt)

    companion object {
        fun fromJson(json: JSONObject?): ServerStats {
            if (json == null) return ServerStats()
            return ServerStats(
                totalStandby = json.optInt("totalStandby", 0),
                totalForceStop = json.optInt("totalForceStop", 0),
                totalRestore = json.optInt("totalRestore", 0),
                lastActionAt = json.optLong("lastActionAt", 0L),
            )
        }
    }
}

data class GovernorStatus(
    val installed: Boolean = false,
    val running: Boolean = false,
    val modeOverride: String = "UNKNOWN",
    val pid: Int = 0,
    val configReadable: Boolean = false,
    val governorActive: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("installed", installed)
        .put("running", running)
        .put("modeOverride", modeOverride)
        .put("pid", pid)
        .put("configReadable", configReadable)
        .put("governorActive", governorActive)

    companion object {
        fun fromJson(json: JSONObject?): GovernorStatus {
            if (json == null) return GovernorStatus()
            return GovernorStatus(
                installed = json.optBoolean("installed", false),
                running = json.optBoolean("running", false),
                modeOverride = json.optString("modeOverride", "UNKNOWN"),
                pid = json.optInt("pid", 0),
                configReadable = json.optBoolean("configReadable", false),
                governorActive = json.optBoolean("governorActive", false),
            )
        }
    }
}

data class ServerStatus(
    val server: ServerInfo? = null,
    val config: BreventConfig = BreventConfig(),
    val brevent: Set<String> = emptySet(),
    val priority: Set<String> = emptySet(),
    val foreground: String? = null,
    val screenOn: Boolean = true,
    val media: Set<String> = emptySet(),
    val processes: Map<String, ProcessInfo> = emptyMap(),
    val hibernated: Map<String, HibernationRecord> = emptyMap(),
    val governor: GovernorStatus = GovernorStatus(),
    val events: List<ServerEvent> = emptyList(),
    val stats: ServerStats = ServerStats(),
    val uptimeSec: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("server", server?.toJson())
        .put("config", config.toJson())
        .put("brevent", JSONArray(brevent.toList()))
        .put("priority", JSONArray(priority.toList()))
        .put("foreground", foreground ?: JSONObject.NULL)
        .put("screenOn", screenOn)
        .put("media", JSONArray(media.toList()))
        .put(
            "processes",
            JSONObject().apply { processes.forEach { (name, info) -> put(name, info.toJson()) } },
        )
        .put(
            "hibernated",
            JSONObject().apply { hibernated.forEach { (name, record) -> put(name, record.toJson()) } },
        )
        .put("governor", governor.toJson())
        .put("events", JSONArray().apply { events.forEach { put(it.toJson()) } })
        .put("stats", stats.toJson())
        .put("uptimeSec", uptimeSec)

    companion object {
        fun fromJson(json: JSONObject?): ServerStatus {
            if (json == null) return ServerStatus()
            return ServerStatus(
                server = ServerInfo.fromJson(json.optJSONObject("server")),
                config = BreventConfig.fromJson(json.optJSONObject("config")),
                brevent = json.optJSONArray("brevent").toStringSet(),
                priority = json.optJSONArray("priority").toStringSet(),
                foreground = json.optString("foreground").takeIf {
                    it.isNotEmpty() && it != "null"
                },
                screenOn = json.optBoolean("screenOn", true),
                media = json.optJSONArray("media").toStringSet(),
                processes = json.optJSONObject("processes").toProcessMap(),
                hibernated = json.optJSONObject("hibernated").toHibernationMap(),
                governor = GovernorStatus.fromJson(json.optJSONObject("governor")),
                events = json.optJSONArray("events").toEventList(),
                stats = ServerStats.fromJson(json.optJSONObject("stats")),
                uptimeSec = json.optLong("uptimeSec", 0L),
            )
        }
    }
}

data class AppOpsEntry(
    val op: String,
    val mode: String,
) {
    fun toJson(): JSONObject = JSONObject().put("op", op).put("mode", mode)

    companion object {
        fun fromJson(json: JSONObject): AppOpsEntry = AppOpsEntry(
            op = json.optString("op"),
            mode = json.optString("mode"),
        )
    }
}

data class AppEntry(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val installed: Boolean = true,
    val lastUsedAt: Long = 0L,
    val foregroundMs: Long = 0L,
) {
    val initial: String get() = label.take(1).uppercase()
}

enum class AppState {
    RUNNING,
    TOP,
    STANDBY,
    STOPPED,
    IDLE,
}

data class AppView(
    val app: AppEntry,
    val state: AppState,
    val tracked: Boolean,
    val protected: Boolean,
) {
    val running: Boolean get() = state == AppState.RUNNING || state == AppState.TOP
}

enum class AppFilter {
    ALL,
    RUNNING,
    HIBERNATED,
    TRACKED,
    PROTECTED,
}

enum class AppKind {
    USER,
    SYSTEM,
    ALL,
}

enum class AppSort {
    NAME,
    LAST_USED,
    USAGE,
}

internal fun JSONArray?.toStringSet(): Set<String> {
    if (this == null) return emptySet()
    val result = LinkedHashSet<String>(length())
    for (i in 0 until length()) {
        val value = optString(i)
        if (value.isNotEmpty()) result.add(value)
    }
    return result
}

private fun JSONObject?.toProcessMap(): Map<String, ProcessInfo> {
    if (this == null) return emptyMap()
    val result = LinkedHashMap<String, ProcessInfo>(length())
    val keys = keys()
    while (keys.hasNext()) {
        val key = keys.next()
        optJSONObject(key)?.let { result[key] = ProcessInfo.fromJson(it) }
    }
    return result
}

private fun JSONObject?.toHibernationMap(): Map<String, HibernationRecord> {
    if (this == null) return emptyMap()
    val result = LinkedHashMap<String, HibernationRecord>(length())
    val keys = keys()
    while (keys.hasNext()) {
        val key = keys.next()
        optJSONObject(key)?.let { result[key] = HibernationRecord.fromJson(it) }
    }
    return result
}

private fun JSONArray?.toEventList(): List<ServerEvent> {
    if (this == null) return emptyList()
    val result = ArrayList<ServerEvent>(length())
    for (i in 0 until length()) {
        optJSONObject(i)?.let { result.add(ServerEvent.fromJson(it)) }
    }
    return result
}
