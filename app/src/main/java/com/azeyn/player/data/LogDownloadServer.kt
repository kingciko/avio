package com.azeyn.player.data

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Offers the log as a download in the home network while the download panel
 * is open (address with a random code, shown as QR code).
 */
class LogDownloadServer(private val content: () -> String) {
    private var socket: ServerSocket? = null
    private val token = buildString {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        repeat(8) { append(chars[random.nextInt(chars.length)]) }
    }

    fun start(): String? {
        val ip = PhoneSetupServer.localAddress() ?: return null
        val server = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } }
            .getOrElse { ServerSocket(0) }
        socket = server
        thread(name = "azeyn-log-download", isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        client.soTimeout = 10_000
                        val request = client.getInputStream().bufferedReader().readLine().orEmpty()
                        val path = request.split(" ").getOrNull(1).orEmpty().substringBefore('?')
                        val out = client.getOutputStream()
                        if (path == "/$token") {
                            val bytes = content().toByteArray(Charsets.UTF_8)
                            out.write(
                                ("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\n" +
                                    "Content-Disposition: attachment; filename=\"azeyn-protokoll.txt\"\r\n" +
                                    "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray()
                            )
                            out.write(bytes)
                        } else {
                            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        }
                        out.flush()
                    }
                    runCatching { client.close() }
                }
            }
        }
        return "http://$ip:${server.localPort}/$token"
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        const val PORT = 8766
    }
}
