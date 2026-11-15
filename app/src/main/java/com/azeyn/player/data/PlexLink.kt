package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Plex linking with a code on plex.tv/link. Runs independently of the screen,
 * so switching to the browser (even on the same phone) does not cancel it; an
 * open code is remembered for 15 minutes and picked up again after a restart.
 */
object PlexLink {
    private const val PREFS = "azeyn_plex_link"
    private const val VALID_MS = 15 * 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Code to enter on plex.tv/link while waiting, else null. */
    var code by mutableStateOf<String?>(null)
        private set
    /** Link for the QR code: opens Plex sign-in with the code already filled in. */
    var qrUrl by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    /** Outcome to show once: success or error text. */
    var message by mutableStateOf<String?>(null)

    fun start(context: Context) {
        if (busy) return
        run(context.applicationContext, null)
    }

    /** Continues waiting for a code that was shown before the app was closed. */
    fun resume(context: Context) {
        if (busy) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = p.getLong("pin_id", 0L)
        val shown = p.getLong("time", 0L)
        val pinCode = p.getString("code", null)
        if (id == 0L || pinCode == null || System.currentTimeMillis() - shown > VALID_MS) return
        run(context.applicationContext, id to pinCode)
    }

    fun cancel(context: Context) {
        job?.cancel()
        clear(context)
        busy = false
        code = null
        qrUrl = null
    }

    private fun clear(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()

    private fun run(context: Context, pending: Pair<Long, String>?) {
        busy = true
        message = null
        job = scope.launch {
            val clientId = MediaServers.plexClientId(context)
            runCatching {
                val (pinId, pinCode) = pending ?: retry { PlexClient.requestPin(clientId) }.also { (id, c) ->
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putLong("pin_id", id).putString("code", c).putLong("time", System.currentTimeMillis()).apply()
                }
                code = pinCode
                // Second, "strong" pin for the QR code: scanning it confirms directly after signing in.
                val qrPin = runCatching { PlexClient.requestPin(clientId, strong = true) }.getOrNull()
                qrUrl = qrPin?.let { PlexClient.authUrl(clientId, it.second) }
                var token: String? = null
                val until = System.currentTimeMillis() + VALID_MS
                while (token == null && System.currentTimeMillis() < until) {
                    delay(3_000)
                    token = PlexClient.pollPin(clientId, pinId)
                        ?: qrPin?.let { PlexClient.pollPin(clientId, it.first) }
                }
                val account = token ?: throw IllegalStateException("Der Code wurde nicht rechtzeitig bestätigt.")
                code = null
                qrUrl = null
                val servers = retry { PlexClient.servers(clientId, account) }
                if (servers.isEmpty()) throw IllegalStateException("In deinem Plex-Konto wurde kein Server gefunden.")
                // First server (own ones first) that answers from this device.
                var chosen: Pair<PlexClient.Server, String>? = null
                for (server in servers) {
                    val url = PlexClient.reachable(clientId, server)
                    if (url != null) { chosen = server to url; break }
                }
                val (server, url) = chosen ?: throw IllegalStateException(
                    "Plex-Server „${servers.first().name}“ gefunden, aber von diesem Gerät aus nicht erreichbar. " +
                        "Ist er eingeschaltet und im gleichen Netz (oder Fernzugriff aktiv)?")
                kotlinx.coroutines.withContext(Dispatchers.Main) { MediaServers.savePlex(context, url, server, account) }
                AppLog.i("Plex", "Verbunden mit ${server.name}")
                "Plex verbunden: ${server.name} – jetzt im Menü."
            }.onSuccess { message = it }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) return@onFailure
                    AppLog.e("Plex", "Verknüpfen fehlgeschlagen", it)
                    message = it.message ?: "Plex-Verbindung fehlgeschlagen."
                }
            clear(context)
            code = null
            qrUrl = null
            busy = false
        }
    }

    /** Up to three tries for plex.tv calls (short network hiccups). */
    private suspend fun <T> retry(block: suspend () -> T): T {
        var last: Throwable? = null
        repeat(3) { attempt ->
            try { return block() } catch (e: java.io.IOException) { last = e; delay(1_500L * (attempt + 1)) }
        }
        throw last ?: IllegalStateException("plex.tv nicht erreichbar.")
    }
}
