package com.margycode.hush.server

import android.os.Process
import com.margycode.hush.core.AppConfig
import com.margycode.hush.core.BreventConfig
import com.margycode.hush.core.BreventMethod
import com.margycode.hush.core.HibernateMode
import com.margycode.hush.core.GovernorStatus
import com.margycode.hush.core.ProcessInfo
import com.margycode.hush.core.Protocol
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The actual hibernation controller.
 *
 * A monitor thread samples the foreground app, process table, screen state and
 * media sessions, then applies the user's policy. Explicit commands from the
 * UI reuse the same actions, so a button press and an automatic timeout behave
 * identically.
 */
class Engine(
    private val port: Int,
    private val versionName: String,
    private val versionCode: Int,
    private val startedAt: Long,
) {

    private companion object {
        const val SNAPSHOT_TTL_MS = 3_000L
        const val PROCESS_TTL_MS = 3_000L
        const val GOVERNOR_TTL_MS = 30_000L
        const val IDLE_POLL_MS = 15_000L
        const val SCREEN_OFF_POLL_MS = 10_000L
    }

    val state = EngineState()
    private val probes = Probes()
    private val mode: String = when (val uid = Process.myUid()) {
        0 -> "root"
        2000 -> "adb"
        else -> "uid:$uid"
    }

    private val snapshotLock = Any()
    @Volatile
    private var snapshot = Snapshot()

    @Volatile
    private var governorCache = GovernorStatus()
    @Volatile
    private var governorAt = 0L

    @Volatile
    private var processCache: Map<String, ProcessInfo> = emptyMap()
    @Volatile
    private var processAt = 0L

    private val running = AtomicBoolean(true)
    private val packagePattern = Regex("""^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+$""")

    fun start() {
        ServerLog.i(
            "engine starting: $versionName ($versionCode), uid=${Process.myUid()}, " +
                "mode=$mode, port=$port",
        )
        state.load()
        Thread(::monitorLoop, "hush-monitor").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        state.saveIfDirty(force = true)
        ServerLog.i("engine stopped")
    }

    fun serverJson(): JSONObject = JSONObject()
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("pid", Process.myPid())
        .put("uid", Process.myUid())
        .put("mode", mode)
        .put("startedAt", startedAt)
        .put("port", port)

    fun handle(cmd: String, payload: JSONObject): JSONObject {
        return when (cmd) {
            Protocol.CMD_PING -> JSONObject()
                .put("ok", true)
                .put("server", serverJson())

            Protocol.CMD_STATUS -> statusJson().put("ok", true)

            Protocol.CMD_SYNC -> {
                payload.optJSONObject("config")?.let {
                    state.setConfig(BreventConfig.fromJson(it))
                }
                payload.optJSONObject("appConfigs")?.let { map ->
                    val parsed = LinkedHashMap<String, AppConfig>()
                    map.keys().forEach { key ->
                        map.optJSONObject(key)?.let { parsed[key] = AppConfig.fromJson(it) }
                    }
                    state.setAppConfigs(parsed)
                }
                state.setLists(
                    payload.optJSONArray("brevent").toStringSet(),
                    payload.optJSONArray("priority").toStringSet(),
                )
                state.saveIfDirty(force = true)
                statusJson().put("ok", true)
            }

            Protocol.CMD_SET_CONFIG -> {
                val config = payload.optJSONObject("config")
                    ?: return error("Missing config")
                state.setConfig(BreventConfig.fromJson(config))
                state.saveIfDirty(force = true)
                JSONObject().put("ok", true)
            }

            Protocol.CMD_SET_LIST -> {
                state.setLists(
                    payload.optJSONArray("brevent").toStringSet(),
                    payload.optJSONArray("priority").toStringSet(),
                )
                state.saveIfDirty(force = true)
                JSONObject().put("ok", true)
            }

            Protocol.CMD_BREVENT ->
                action(payload, force = false, respectForeground = true)

            Protocol.CMD_FORCE_STOP ->
                action(payload, force = true, respectForeground = false)

            Protocol.CMD_RESTORE -> restore(payload.optJSONArray("packages").toStringSet())

            Protocol.CMD_BREVENT_ALL -> {
                val (tracked, priority) = state.lists()
                val config = state.config()
                val candidates = tracked.filter { it !in priority }
                hibernatePackages(
                    packages = candidates,
                    force = config.method == BreventMethod.FORCE_STOP_ONLY,
                    respectForeground = true,
                )
            }

            Protocol.CMD_RESTORE_ALL -> restore(state.hibernated().keys)

            Protocol.CMD_APP_OPS -> appOps(payload)

            Protocol.CMD_APP_CONFIG -> {
                val packageName = payload.optString("package")
                if (packageName.isBlank()) return error("Missing package")
                val configJson = payload.optJSONObject("config")
                if (configJson == null) return error("Missing config")
                state.setAppConfig(packageName, AppConfig.fromJson(configJson))
                state.saveIfDirty(force = true)
                JSONObject().put("ok", true).put("package", packageName)
            }

            Protocol.CMD_GOVERNOR -> JSONObject()
                .put("ok", true)
                .put("governor", governor().toJson())

            Protocol.CMD_SHUTDOWN -> {
                ServerLog.i("shutdown requested")
                Thread {
                    Thread.sleep(250)
                    running.set(false)
                    state.saveIfDirty(force = true)
                    System.exit(0)
                }.apply { isDaemon = true }.start()
                JSONObject().put("ok", true)
            }

            else -> error("Unknown command: $cmd")
        }
    }

    fun statusJson(): JSONObject {
        ensureSnapshot()
        val current = snapshot
        val processes = JSONObject()
        ensureProcesses().forEach { (name, info) -> processes.put(name, info.toJson()) }
        val (tracked, priority) = state.lists()
        val hibernated = state.hibernated()
        val hibernateJson = JSONObject()
        hibernated.forEach { (name, record) -> hibernateJson.put(name, record.toJson()) }
        val events = JSONArray()
        state.events().forEach { events.put(it.toJson()) }
        return JSONObject()
            .put("server", serverJson())
            .put("config", state.config().toJson())
            .put("brevent", JSONArray(tracked.toList()))
            .put("priority", JSONArray(priority.toList()))
            .put("foreground", current.foreground ?: JSONObject.NULL)
            .put("screenOn", current.screenOn)
            .put("media", JSONArray(current.media.toList()))
            .put("processes", processes)
            .put("hibernated", hibernateJson)
            .put("governor", governor().toJson())
            .put("events", events)
            .put("stats", state.stats().toJson())
            .put("uptimeSec", (System.currentTimeMillis() - startedAt) / 1000)
    }

    private fun ensureSnapshot() {
        val now = System.currentTimeMillis()
        if (now - snapshot.at < SNAPSHOT_TTL_MS) return
        synchronized(snapshotLock) {
            if (System.currentTimeMillis() - snapshot.at < SNAPSHOT_TTL_MS) return
            // The monitor thread normally keeps this fresh; this is only a
            // fallback for a status request right after start. Screen/media are
            // already cached by Probes, so this stays cheap.
            runCatching { probes.collect(includeSlow = false, withProcesses = false) }
                .onSuccess { snapshot = it }
                .onFailure { ServerLog.w("snapshot failed", it) }
        }
    }

    /**
     * The process table is only needed for status reports, never for hibernation
     * decisions, so the monitor loop skips `ps` and this caches it for the UI.
     */
    private fun ensureProcesses(): Map<String, ProcessInfo> {
        val now = System.currentTimeMillis()
        if (now - processAt < PROCESS_TTL_MS) return processCache
        synchronized(snapshotLock) {
            if (System.currentTimeMillis() - processAt < PROCESS_TTL_MS) return processCache
            val collected = runCatching { probes.processes(snapshot.foreground) }
                .onFailure { ServerLog.w("process probe failed", it) }
                .getOrDefault(emptyMap())
            processCache = collected
            processAt = System.currentTimeMillis()
            return collected
        }
    }

    private fun governor(): GovernorStatus {
        val now = System.currentTimeMillis()
        if (now - governorAt > GOVERNOR_TTL_MS) {
            governorCache = runCatching { probes.governor() }.getOrDefault(GovernorStatus())
            governorAt = now
        }
        return governorCache
    }

    private fun monitorLoop() {
        var tick = 0L
        while (running.get()) {
            val config = state.config()
            var sleepMs = config.pollIntervalSec.coerceIn(1, 60) * 1_000L
            try {
                val fresh = probes.collect(
                    includeSlow = tick % 5 == 0L,
                    withProcesses = false,
                )
                snapshot = fresh
                val now = System.currentTimeMillis()
                val removed = state.noteForeground(fresh.foreground, now)
                if (removed != null && fresh.foreground != null) {
                    state.addEvent("launch", fresh.foreground, "Launched", now)
                }
                evaluate(fresh)
                if (tick % 30 == 0L) {
                    state.prune(now)
                    state.saveIfDirty()
                }
                // Back off when there is nothing to hibernate or the screen is
                // off: this is where most of the idle CPU is saved.
                sleepMs = when {
                    state.tracked().isEmpty() -> maxOf(sleepMs, IDLE_POLL_MS)
                    !fresh.screenOn -> maxOf(sleepMs, SCREEN_OFF_POLL_MS)
                    else -> sleepMs
                }
            } catch (t: Throwable) {
                ServerLog.w("monitor tick failed", t)
            }
            tick++
            try {
                Thread.sleep(sleepMs)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        state.saveIfDirty(force = true)
        ServerLog.i("monitor loop exited")
    }

    private fun evaluate(fresh: Snapshot) {
        val now = fresh.at
        val foreground = fresh.foreground
        val priority = state.priority()
        val tracked = state.tracked()
        if (tracked.isEmpty()) return

        // Read the global config and the overrides once per tick instead of
        // doing two synchronized lookups per tracked app.
        val global = state.config()
        val overrides = state.appConfigs()
        val lastForeground = state.lastForeground()

        for (packageName in tracked) {
            val override = overrides[packageName]

            // Per-app opt-out: never touch this app.
            if (override?.enabled == false) continue

            val cfg = if (override == null) global else override.mergeInto(global)

            if (packageName == foreground) continue
            if (packageName in priority) continue
            if (cfg.protectMedia && packageName in fresh.media) continue

            val record = state.hibernation(packageName)
            if (record?.mode == HibernateMode.FORCE_STOP) continue

            var backgroundTimeout = cfg.backgroundTimeoutSec * 1_000L
            if (!fresh.screenOn && cfg.breventOnScreenOff) {
                backgroundTimeout = minOf(backgroundTimeout, 60_000L)
            }
            if (cfg.aggressive) {
                backgroundTimeout = minOf(backgroundTimeout, 15_000L)
            }
            val standbyTimeout = cfg.standbyTimeoutSec * 1_000L

            val last = lastForeground[packageName]
            if (last == null) {
                if (!cfg.aggressive) continue
                if (now - startedAt < 20_000) continue
            } else if (now - last < backgroundTimeout) {
                continue
            }

            if (record != null) {
                if (cfg.method == BreventMethod.STANDBY_THEN_STOP &&
                    now - record.at >= standbyTimeout
                ) {
                    forceStop(packageName)
                }
                continue
            }

            if (cfg.method == BreventMethod.FORCE_STOP_ONLY) {
                forceStop(packageName)
            } else {
                standby(packageName)
            }
        }
    }

    private fun action(
        payload: JSONObject,
        force: Boolean,
        respectForeground: Boolean,
    ): JSONObject {
        val packages = payload.optJSONArray("packages").toStringSet()
        return hibernatePackages(packages, force, respectForeground)
    }

    private fun hibernatePackages(
        packages: Collection<String>,
        force: Boolean,
        respectForeground: Boolean,
    ): JSONObject {
        ensureSnapshot()
        val current = snapshot
        val priority = state.priority()
        val results = JSONObject()
        var done = 0
        var skipped = 0
        for (packageName in packages) {
            if (!packagePattern.matches(packageName)) {
                results.put(packageName, "invalid")
                skipped++
                continue
            }
            // Per-app opt-out: never hibernate this app.
            if (state.appConfigOverride(packageName)?.enabled == false) {
                results.put(packageName, "disabled")
                skipped++
                continue
            }
            if (respectForeground && packageName == current.foreground) {
                results.put(packageName, "foreground")
                skipped++
                continue
            }
            if (packageName in priority) {
                results.put(packageName, "protected")
                skipped++
                continue
            }
            val cfg = state.effectiveConfig(packageName)
            if (!force && cfg.protectMedia && packageName in current.media) {
                results.put(packageName, "playing")
                skipped++
                continue
            }
            // Per-app method override: FORCE_STOP_ONLY apps always force-stop.
            val doForce = force || cfg.method == BreventMethod.FORCE_STOP_ONLY
            val success = if (doForce) forceStop(packageName) else standby(packageName)
            results.put(
                packageName,
                if (!success) "failed" else if (doForce) "force_stop" else "standby",
            )
            if (success) done++ else skipped++
        }
        state.saveIfDirty()
        return JSONObject()
            .put("ok", true)
            .put("done", done)
            .put("skipped", skipped)
            .put("results", results)
    }

    private fun restore(packages: Collection<String>): JSONObject {
        val results = JSONObject()
        var done = 0
        var skipped = 0
        val now = System.currentTimeMillis()
        for (packageName in packages) {
            if (!packagePattern.matches(packageName)) {
                results.put(packageName, "invalid")
                skipped++
                continue
            }
            val output = Shell.exec(
                "am set-inactive --user 0 ${Shell.quote(packageName)} false",
                8_000,
            )
            if (output.code == 0) {
                state.markRestored(packageName, now)
                results.put(packageName, "restored")
                done++
            } else {
                results.put(packageName, "failed")
                skipped++
                ServerLog.w("restore failed for $packageName: ${output.output}")
            }
        }
        state.saveIfDirty()
        return JSONObject()
            .put("ok", true)
            .put("done", done)
            .put("skipped", skipped)
            .put("results", results)
    }

    private fun standby(packageName: String): Boolean {
        val result = Shell.exec(
            "am set-inactive --user 0 ${Shell.quote(packageName)} true",
            8_000,
        )
        val failed = result.code != 0 ||
            result.output.contains("Error", ignoreCase = true) ||
            result.output.contains("Exception", ignoreCase = true)
        if (failed) {
            ServerLog.w("standby failed for $packageName: ${result.output}")
            return false
        }
        state.markHibernated(packageName, HibernateMode.STANDBY, System.currentTimeMillis())
        ServerLog.i("standby $packageName")
        return true
    }

    private fun forceStop(packageName: String): Boolean {
        val result = Shell.exec(
            "am force-stop --user 0 ${Shell.quote(packageName)}",
            8_000,
        )
        if (result.code != 0) {
            ServerLog.w("force-stop failed for $packageName: ${result.output}")
            return false
        }
        state.markHibernated(packageName, HibernateMode.FORCE_STOP, System.currentTimeMillis())
        ServerLog.i("force-stop $packageName")
        return true
    }

    private fun appOps(payload: JSONObject): JSONObject {
        val packageName = payload.optString("package")
        if (!packagePattern.matches(packageName)) return error("Invalid package")
        val action = payload.optString("action", "get")
        if (action == "set") {
            val op = payload.optString("op")
            val mode = payload.optString("mode")
            if (!Regex("""^[A-Za-z0-9_.]+$""").matches(op)) return error("Invalid op")
            if (mode !in setOf("allow", "ignore", "deny", "default", "foreground", "ask")) {
                return error("Invalid mode")
            }
            val result = Shell.exec(
                "cmd appops set --user 0 ${Shell.quote(packageName)} " +
                    "${Shell.quote(op)} ${Shell.quote(mode)}",
                8_000,
            )
            if (result.code != 0) {
                return error(result.output.ifBlank { "appops failed" })
            }
            return JSONObject().put("ok", true)
        }
        val result = Shell.exec(
            "cmd appops get --user 0 ${Shell.quote(packageName)}",
            8_000,
        )
        if (result.code != 0) {
            return error(result.output.ifBlank { "appops unavailable" })
        }
        val ops = JSONArray()
        val lineRegex = Regex("""^\s+([A-Za-z0-9_.]+):\s+(\S+)""")
        for (line in result.output.lineSequence()) {
            val match = lineRegex.find(line) ?: continue
            val op = match.groupValues[1]
            val mode = match.groupValues[2]
            if (op.equals("Uid", true) || op.equals("Package", true)) continue
            if (mode == "null" || mode.startsWith("time=")) continue
            ops.put(JSONObject().put("op", op).put("mode", mode))
        }
        return JSONObject()
            .put("ok", true)
            .put("package", packageName)
            .put("ops", ops)
    }

    private fun error(message: String): JSONObject =
        JSONObject().put("ok", false).put("error", message)

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        val result = LinkedHashSet<String>(length())
        for (index in 0 until length()) {
            val value = optString(index)
            if (value.isNotEmpty()) result.add(value)
        }
        return result
    }
}
