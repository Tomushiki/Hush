package com.margycode.hush.server

import com.margycode.hush.core.Protocol
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Entry point for the out-of-process engine.
 *
 * Launch (root):
 *   CLASSPATH=/data/app/.../base.apk app_process /system/bin \
 *     --nice-name=hush_server \
 *     com.margycode.hush.server.HushServer --token=... --port=47653
 *
 * Launch (ADB): the same line from an `adb shell`, via the script the UI writes.
 *
 * The listener is loopback-only. Every request must carry the random token
 * that the app generated, so a stray local app cannot hibernate your apps.
 */
class HushServer {

    companion object {

        @JvmStatic
        fun main(args: Array<String>) {
            val token = argValue(args, "token")
            if (token.isNullOrBlank() || token.length < 16) {
                ServerLog.e("missing or weak --token; refusing to start")
                System.err.println("Hush: missing --token")
                return
            }
            val port = argValue(args, "port")?.toIntOrNull() ?: Protocol.PORT
            val version = argValue(args, "version") ?: "dev"
            val versionCode = argValue(args, "versionCode")?.toIntOrNull() ?: 0
            val startedAt = System.currentTimeMillis()

            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                ServerLog.e("uncaught in ${thread.name}", error)
            }

            val engine = Engine(port, version, versionCode, startedAt)
            engine.start()

            var serverSocket: ServerSocket? = null
            val shutdown = Thread {
                runCatching { serverSocket?.close() }
                engine.stop()
            }
            runCatching { Runtime.getRuntime().addShutdownHook(shutdown) }

            try {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(
                        InetSocketAddress(InetAddress.getByName("127.0.0.1"), port),
                        16,
                    )
                }
                ServerLog.i("listening on 127.0.0.1:$port")
                while (true) {
                    val socket = try {
                        serverSocket.accept()
                    } catch (closed: Exception) {
                        break
                    }
                    Thread({ serve(socket, token, engine) }, "hush-client").apply {
                        isDaemon = true
                        start()
                    }
                }
            } catch (t: Throwable) {
                ServerLog.e("server loop stopped", t)
            } finally {
                runCatching { serverSocket?.close() }
                engine.stop()
            }
        }

        private fun serve(socket: Socket, token: String, engine: Engine) {
            socket.use { client ->
                try {
                    client.soTimeout = 8_000
                    val reader = BufferedReader(
                        InputStreamReader(client.getInputStream(), Charsets.UTF_8),
                    )
                    val writer = BufferedWriter(
                        OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8),
                    )
                    val line = reader.readLine() ?: return
                    val request = runCatching { JSONObject(line) }.getOrNull()
                    val response = if (request == null) {
                        error("Malformed request")
                    } else if (!constantTimeEquals(token, request.optString("token"))) {
                        ServerLog.w("rejected request with bad token")
                        error("Unauthorized")
                    } else if (request.optInt("v", 0) != Protocol.VERSION) {
                        error("Protocol version mismatch")
                    } else {
                        runCatching {
                            engine.handle(
                                request.optString("cmd"),
                                request.optJSONObject("payload") ?: JSONObject(),
                            )
                        }.getOrElse {
                            ServerLog.e("command failed: ${request.optString("cmd")}", it)
                            error(it.message ?: "Command failed")
                        }
                    }
                    writer.write(response.toString())
                    writer.write("\n")
                    writer.flush()
                } catch (t: Throwable) {
                    ServerLog.w("client failed", t)
                }
            }
        }

        private fun error(message: String): JSONObject =
            JSONObject().put("ok", false).put("error", message)

        private fun argValue(args: Array<String>, name: String): String? {
            val prefix = "--$name="
            return args.firstOrNull { it.startsWith(prefix) }?.substring(prefix.length)
        }

        private fun constantTimeEquals(left: String, right: String): Boolean {
            if (left.length != right.length) return false
            var result = 0
            for (index in left.indices) {
                result = result or (left[index].code xor right[index].code)
            }
            return result == 0
        }
    }
}
