package com.margycode.hush.server

import com.margycode.hush.core.Protocol
import java.io.File

/**
 * Tiny shell bridge for the daemon. The daemon is started as root (or as the
 * ADB shell user), so `am`, `cmd` and `dumpsys` are available without a Context.
 */
object Shell {

    data class Result(val code: Int, val output: String)

    fun exec(command: String, timeoutMs: Long = 8_000): Result {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val done = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!done) {
                process.destroyForcibly()
                return Result(-1, "timeout: $command")
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            Result(process.exitValue(), output)
        } catch (t: Throwable) {
            ServerLog.w("shell failed: $command", t)
            Result(-1, t.message ?: "failed")
        }
    }

    fun success(command: String, timeoutMs: Long = 8_000): Boolean =
        exec(command, timeoutMs).code == 0

    fun readFile(path: String): String? {
        val result = exec("cat ${quote(path)}", 3_000)
        return if (result.code == 0) result.output else null
    }

    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}

object ServerLog {

    private const val MAX_BYTES = 512 * 1024L
    private val file = File(Protocol.SERVER_LOG)
    private val lock = Any()

    fun i(message: String) = write("I", message, null)

    fun w(message: String, throwable: Throwable? = null) = write("W", message, throwable)

    fun e(message: String, throwable: Throwable? = null) = write("E", message, throwable)

    private fun write(level: String, message: String, throwable: Throwable?) {
        val line = buildString {
            append(System.currentTimeMillis())
            append(' ')
            append(level)
            append(' ')
            append(message)
            if (throwable != null) {
                append(" :: ")
                append(throwable.javaClass.simpleName)
                append(": ")
                append(throwable.message)
            }
            append('\n')
        }
        synchronized(lock) {
            runCatching {
                file.parentFile?.mkdirs()
                if (file.length() > MAX_BYTES) {
                    val old = File(file.parentFile, "server.log.old")
                    runCatching { old.delete() }
                    file.renameTo(old)
                }
                file.appendText(line)
            }
        }
    }
}
