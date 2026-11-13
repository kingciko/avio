package com.azeyn.player.data

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

/** Playlist details typed in on the phone. */
data class PhonePlaylist(
    val type: String,
    val name: String,
    val server: String,
    val username: String,
    val password: String,
    val m3u: String,
    val epg: String
)

/**
 * Tiny web page in the home network so the playlist can be typed on a phone.
 * Runs only while the "Per Handy eingeben" panel is open; the address holds
 * a random code, so only someone who scanned the QR code can send data.
 */
class PhoneSetupServer(private val onReceived: (PhonePlaylist) -> Unit) {
    private var socket: ServerSocket? = null
    val token: String = buildString {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        repeat(8) { append(chars[random.nextInt(chars.length)]) }
    }

    /** Starts listening and returns the address to open on the phone, or null without network. */
    fun start(): String? {
        val ip = localAddress() ?: return null
        val server = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } }
            .getOrElse { ServerSocket(0) }
        socket = server
        thread(name = "azeyn-phone-setup", isDaemon = true) {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { handle(client) }; runCatching { client.close() } }
            }
        }
        return "http://$ip:${server.localPort}/$token"
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun handle(client: Socket) {
        client.soTimeout = 15_000
        val input = BufferedInputStream(client.getInputStream())
        val head = readHead(input) ?: return
        val lines = head.split("\r\n")
        val (method, path) = lines.first().split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        val length = lines.firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        if (path.substringBefore('?') != "/$token") {
            respond(client, "404 Not Found", page("Nicht gefunden", "<p>Bitte den QR-Code am Fernseher neu scannen.</p>"))
            return
        }
        when (method) {
            "GET" -> respond(client, "200 OK", form())
            "POST" -> {
                if (length !in 1..MAX_BODY) {
                    respond(client, "400 Bad Request", page("Fehler", "<p>Ungültige Eingabe.</p>"))
                    return
                }
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = input.read(body, read, length - read)
                    if (n < 0) break
                    read += n
                }
                val fields = String(body, 0, read, Charsets.UTF_8).split('&').mapNotNull { pair ->
                    val k = pair.substringBefore('=', "")
                    if (k.isEmpty()) null
                    else URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                }.toMap()
                onReceived(
                    PhonePlaylist(
                        type = if (fields["type"] == "m3u") "M3U URL" else "Xtream Codes",
                        name = fields["name"].orEmpty().trim(),
                        server = fields["server"].orEmpty().trim(),
                        username = fields["username"].orEmpty().trim(),
                        password = fields["password"].orEmpty(),
                        m3u = fields["m3u"].orEmpty().trim(),
                        epg = fields["epg"].orEmpty().trim()
                    )
                )
                respond(client, "200 OK", page("Gesendet ✓", "<p>Die Daten sind am Fernseher angekommen. Prüfe sie dort und tippe auf <b>Speichern</b>.</p>"))
            }
            else -> respond(client, "405 Method Not Allowed", page("Fehler", ""))
        }
    }

    private fun readHead(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var last4 = 0
        while (out.size() < 16_384) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) return out.toString("ISO-8859-1")
        }
        return null
    }

    private fun respond(client: Socket, status: String, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        client.getOutputStream().apply { write(header.toByteArray(Charsets.ISO_8859_1)); write(bytes); flush() }
    }

    private fun page(title: String, body: String) = """
        <!doctype html><html lang="de"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title>AZEYN Player</title><style>$CSS</style></head>
        <body><main><h1>$title</h1>$body</main></body></html>
    """.trimIndent()

    private fun form() = page(
        "Playlist hinzufügen",
        """
        <p class="sub">AZEYN Player · Eingabe für deinen Fernseher</p>
        <form method="post">
          <div class="seg">
            <label><input type="radio" name="type" value="xtream" checked onchange="sw()"> Xtream Codes</label>
            <label><input type="radio" name="type" value="m3u" onchange="sw()"> M3U-Link</label>
          </div>
          <input name="name" placeholder="Playlist-Name (optional)" autocomplete="off">
          <div id="x">
            <input name="server" placeholder="Server-URL (http://…)" inputmode="url" autocapitalize="off" autocorrect="off">
            <input name="username" placeholder="Benutzername" autocapitalize="off" autocorrect="off">
            <input name="password" type="password" placeholder="Passwort">
          </div>
          <div id="m" hidden>
            <input name="m3u" placeholder="M3U-Link (http://…)" inputmode="url" autocapitalize="off" autocorrect="off">
          </div>
          <input name="epg" placeholder="EPG-Link (optional)" inputmode="url" autocapitalize="off" autocorrect="off">
          <button type="submit">An Fernseher senden</button>
        </form>
        <p class="note">Die Daten gehen nur über dein Heimnetz direkt an den Fernseher.</p>
        <script>function sw(){var m=document.querySelector('input[value=m3u]').checked;
        document.getElementById('x').hidden=m;document.getElementById('m').hidden=!m;}</script>
        """.trimIndent()
    )

    companion object {
        const val PORT = 8765
        private const val MAX_BODY = 16_384
        private const val CSS = "body{margin:0;background:#0b1220;color:#fff;font:16px system-ui,sans-serif}" +
            "main{max-width:460px;margin:0 auto;padding:28px 18px}h1{font-size:24px;margin:0 0 4px}" +
            ".sub{color:#9aa6bb;margin:0 0 18px}.note{color:#9aa6bb;font-size:13px}" +
            "input:not([type=radio]){display:block;width:100%;box-sizing:border-box;margin:0 0 12px;padding:14px;" +
            "border-radius:12px;border:0;background:rgba(255,255,255,.1);color:#fff;font-size:16px}" +
            ".seg{display:flex;gap:10px;margin:0 0 14px}.seg label{flex:1;padding:12px;border-radius:12px;" +
            "background:rgba(255,255,255,.08);text-align:center}" +
            "button{width:100%;padding:15px;border:0;border-radius:12px;background:#3a63b8;color:#fff;" +
            "font-size:17px;font-weight:600}"

        /** IPv4 address of this device in the home network. */
        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .sortedByDescending { it.isSiteLocalAddress }
                .firstOrNull()?.hostAddress
        }.getOrNull()
    }
}
