package com.avio.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.nio.file.Files
import kotlin.concurrent.thread

class TimeshiftBufferTest {
    /** Endless "stream": byte n is n % 251, so any position can be checked. */
    private fun server(): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    while (input.readLine()?.isNotEmpty() == true) { /* skip request */ }
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nConnection: close\r\n\r\n".toByteArray())
                    var n = 0L
                    val chunk = ByteArray(4096)
                    while (true) {
                        for (i in chunk.indices) chunk[i] = ((n + i) % 251).toByte()
                        out.write(chunk)
                        n += chunk.size
                        Thread.sleep(2)
                    }
                }
            }
        }
        return server
    }

    @Test
    fun ringKeepsNewestDataAndReadsItBack() {
        val server = server()
        val dir = Files.createTempDirectory("ts").toFile()
        val capacity = 188L * 200
        val buffer = TimeshiftBuffer(dir, "http://127.0.0.1:${server.localPort}/live/x.ts", "test", capacity)
        try {
            val deadline = System.currentTimeMillis() + 10_000
            while (buffer.written < capacity * 3 && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertTrue("data arrives", buffer.written >= capacity * 3)
            val start = buffer.earliest + 1000
            val dst = ByteArray(5000)
            var read = 0
            while (read < dst.size) {
                val n = buffer.read(start + read, dst, read, dst.size - read)
                assertTrue(n > 0)
                read += n
            }
            for (i in dst.indices) assertEquals("byte ${start + i}", ((start + i) % 251).toByte(), dst[i])
            // Time ↔ position stay inside the ring and on TS packet boundaries.
            val pos = buffer.positionAt(System.currentTimeMillis() - 100)
            assertTrue(pos >= buffer.earliest - 188 && pos <= buffer.written)
            assertEquals(0L, pos % 188)
        } finally {
            buffer.stop()
            server.close()
        }
        assertTrue("file removed", dir.listFiles().isNullOrEmpty())
    }
}
