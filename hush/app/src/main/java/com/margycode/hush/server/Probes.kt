package com.margycode.hush.server

import com.margycode.hush.core.GovernorStatus
import com.margycode.hush.core.ProcessInfo
import com.margycode.hush.core.Protocol
import org.json.JSONObject

data class Snapshot(
    val at: Long = 0L,
    val screenOn: Boolean = true,
    val foreground: String? = null,
    val processes: Map<String, ProcessInfo> = emptyMap(),
    val media: Set<String> = emptySet(),
)

/**
 * Everything here is read through shell commands, never hidden APIs. That is
 * what makes the daemon work from both root and a plain ADB shell.
 */
class Probes {

    private val packagePattern = Regex("""^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+$""")
    private val activityRegex = Regex(
        """ActivityRecord\{[^{}]*?\su\d+\s+([A-Za-z0-9_.]+)/""",
    )
    private val focusRegex = Regex(
        """(?:mCurrentFocus|mFocusedApp)=.*?\su\d+\s+([A-Za-z0-9_.]+)/""",
    )
    private val spaceRegex = Regex("\\s+")

    private var cachedScreenOn = true
    private var screenCheckedAt = 0L
    private var cachedMedia: Set<String> = emptySet()
    private var mediaCheckedAt = 0L
    private var cachedForeground: String? = null
    private var foregroundAt = 0L

    private companion object {
        /** Screen state changes slowly; polling it every 5 s is plenty. */
        const val SCREEN_TTL_MS = 5_000L

        /** Media sessions: 5 s while awake, 10 s with the screen off. */
        const val MEDIA_TTL_ON_MS = 5_000L
        const val MEDIA_TTL_OFF_MS = 10_000L

        /** `dumpsys activity` is expensive, so foreground is throttled. */
        const val FOREGROUND_TTL_ON_MS = 2_000L
        const val FOREGROUND_TTL_OFF_MS = 15_000L
    }

    /**
     * Cheap sample for the monitor loop. Pass `withProcesses = false` to skip
     * the `ps` call: hibernation decisions only need foreground, screen and
     * media, and the process table is fetched on demand for status requests.
     */
    fun collect(includeSlow: Boolean, withProcesses: Boolean = true): Snapshot {
        val now = System.currentTimeMillis()
        if (includeSlow || now - screenCheckedAt > SCREEN_TTL_MS) {
            cachedScreenOn = screenOn()
            screenCheckedAt = now
        }
        val foreground = foregroundCached(now, force = includeSlow)
        val mediaTtl = if (cachedScreenOn) MEDIA_TTL_ON_MS else MEDIA_TTL_OFF_MS
        if (includeSlow || now - mediaCheckedAt > mediaTtl) {
            cachedMedia = mediaPackages()
            mediaCheckedAt = now
        }
        return Snapshot(
            at = now,
            screenOn = cachedScreenOn,
            foreground = foreground,
            processes = if (withProcesses) buildProcesses(foreground) else emptyMap(),
            media = cachedMedia,
        )
    }

    /** Fresh process table, used for status reports only. */
    fun processes(foreground: String?): Map<String, ProcessInfo> = buildProcesses(foreground)

    private fun foregroundCached(now: Long, force: Boolean): String? {
        val ttl = if (cachedScreenOn) FOREGROUND_TTL_ON_MS else FOREGROUND_TTL_OFF_MS
        if (!force && now - foregroundAt < ttl) return cachedForeground
        // Keep the last value when a probe fails: assuming an app is still in
        // front is the safe direction (Hush will not touch it this tick).
        cachedForeground = foreground() ?: cachedForeground
        foregroundAt = now
        return cachedForeground
    }


    fun foreground(): String? {
        val activity = Shell.exec(
            "dumpsys activity activities 2>/dev/null | " +
                "grep -E 'topResumedActivity|mResumedActivity' | head -n 4",
            5_000,
        ).output
        activityRegex.find(activity)?.groupValues?.getOrNull(1)?.let { return it }
        val window = Shell.exec(
            "dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -n 4",
            5_000,
        ).output
        return focusRegex.find(window)?.groupValues?.getOrNull(1)
    }

    fun processNames(): List<String> = processRows().map { it.second }

    private fun processRows(): List<Pair<Int, String>> {
        var result = Shell.exec("ps -A -o PID,NAME", 5_000)
        if (result.code != 0 || result.output.isBlank()) {
            result = Shell.exec("ps -A", 5_000)
        }
        val rows = ArrayList<Pair<Int, String>>()
        for (line in result.output.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("PID")) continue
            val split = trimmed.split(spaceRegex, limit = 2)
            if (split.size < 2) continue
            val pid = split[0].toIntOrNull() ?: continue
            rows.add(pid to split[1])
        }
        return rows
    }

    private fun buildProcesses(foreground: String?): Map<String, ProcessInfo> {
        val rows = processRows()
        val counts = LinkedHashMap<String, MutableList<Pair<Int, String>>>()
        for ((pid, name) in rows) {
            val candidate = name.substringBefore(':')
            if (!packagePattern.matches(candidate)) continue
            counts.getOrPut(candidate) { ArrayList() }.add(pid to name)
        }
        val result = LinkedHashMap<String, ProcessInfo>(counts.size)
        for ((packageName, entries) in counts) {
            val services = entries.count { it.second.contains(':') }
            result[packageName] = ProcessInfo(
                pid = entries.first().first,
                top = packageName == foreground,
                processes = entries.size,
                services = services,
            )
        }
        return result
    }

    fun screenOn(): Boolean {
        val output = Shell.exec(
            "dumpsys power 2>/dev/null | grep -E 'mWakefulness=|Display Power' | head -n 4",
            4_000,
        ).output
        return when {
            output.contains("mWakefulness=Awake") -> true
            output.contains("mWakefulness=Asleep") -> false
            output.contains("mWakefulness=Dozing") -> false
            output.contains("state=ON") -> true
            output.contains("state=OFF") -> false
            else -> cachedScreenOn
        }
    }

    fun mediaPackages(): Set<String> {
        val output = Shell.exec("dumpsys media_session 2>/dev/null", 6_000).output
        if (output.isBlank()) return emptySet()
        val playingMarkers = listOf(
            "state=3(",
            "state=PLAYING",
            "state=PlaybackState {state=3",
            "state=playing",
        )
        val packageRegex = Regex("""package=([A-Za-z0-9_.]+)""")
        val result = LinkedHashSet<String>()
        for (record in output.split("MediaSessionRecord{").drop(1)) {
            val packageName = packageRegex.find(record)?.groupValues?.getOrNull(1) ?: continue
            if (playingMarkers.any { record.contains(it) }) {
                result.add(packageName)
            }
        }
        return result
    }

    fun governor(): GovernorStatus {
        val path = Shell.exec("pm path ${Protocol.GOVERNOR_PACKAGE}", 4_000).output
        val installed = path.contains("package:")
        val rows = processRows()
        val process = rows.firstOrNull {
            it.second == Protocol.GOVERNOR_PACKAGE ||
                it.second.startsWith(Protocol.GOVERNOR_PACKAGE + ":")
        }
        val configText = Shell.readFile(Protocol.GOVERNOR_CONFIG)
        val mode = configText?.let {
            runCatching { JSONObject(it).optString("modeOverride", "UNKNOWN") }
                .getOrDefault("UNKNOWN")
        } ?: "UNKNOWN"
        val governor = Shell.exec(
            "cat /sys/devices/system/cpu/cpufreq/policy0/scaling_governor 2>/dev/null",
            2_000,
        ).output.trim()
        return GovernorStatus(
            installed = installed,
            running = process != null,
            modeOverride = mode,
            pid = process?.first ?: 0,
            configReadable = configText != null,
            governorActive = governor == "powersave",
        )
    }
}
