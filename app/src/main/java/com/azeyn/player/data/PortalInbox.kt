package com.azeyn.player.data

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.azeyn.player.BuildConfig
import com.azeyn.player.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Playlists and media servers sent from the AVIO customer portal.
 *
 * The portal encrypts them in the customer's browser for this device only
 * (ECDH P-256 with the app's public key, HKDF-SHA256, AES-256-GCM). The server
 * just passes the encrypted envelope on; the app fetches it, decrypts it with
 * its private key, saves the playlist / connects the server and confirms, so
 * the server deletes it.
 */
object PortalInbox {
    private const val PREFS = "azeyn_license"
    private const val INFO = "avio-inbox-v1"
    private val json = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val lock = Mutex()

    /** Increases after something was imported, so lists reload. */
    var version by mutableIntStateOf(0)
        private set
    /** Short note for the user ("Playlist „X“ hinzugefügt"), or null. */
    var lastMessage by mutableStateOf<String?>(null)
        private set

    fun clearMessage() { lastMessage = null }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Public key (X.509/SPKI, base64) the portal encrypts for; created once. */
    fun publicKey(context: Context): String {
        prefs(context).getString("enc_public", null)?.let { pub ->
            if (privateKey(context) != null) return pub
        }
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"))
        val pair = generator.generateKeyPair()
        val pub = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val priv = Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP)
        prefs(context).edit()
            .putString("enc_public", pub)
            .putString("enc_private", SecretStore().encrypt(priv))
            .apply()
        return pub
    }

    private fun privateKey(context: Context): PrivateKey? = runCatching {
        val stored = prefs(context).getString("enc_private", null) ?: return null
        val der = Base64.decode(SecretStore().decrypt(stored), Base64.NO_WRAP)
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(der))
    }.getOrNull()

    /** Fetches, imports and confirms waiting items. Returns how many were imported. */
    suspend fun sync(context: Context): Int = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!License.enabled) return@withContext 0
            val app = context.applicationContext
            val auth = JSONObject()
                .put("device_id", License.deviceId(app))
                .put("device_secret", License.deviceSecret(app))
            val items = runCatching {
                post("/api/v1/device/inbox", auth.toString())?.let { JSONArray(it) }
            }.getOrNull() ?: return@withContext 0
            if (items.length() == 0) return@withContext 0
            val done = JSONArray()
            val names = mutableListOf<String>()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                val result = runCatching {
                    val data = JSONObject(decrypt(app, JSONObject(item.getString("blob"))))
                    importItem(app, item.optString("kind"), data)
                }
                result.onSuccess { names += it }
                    .onFailure { AppLog.e("Portal", "Eintrag ${item.optString("label")} nicht übernommen", it) }
                // Done either way: a broken item would otherwise come back forever.
                done.put(id)
            }
            runCatching { post("/api/v1/device/inbox/ack", JSONObject(auth.toString()).put("ids", done).toString()) }
            if (names.isNotEmpty()) {
                version++
                lastMessage = names.joinToString(", ")
                AppLog.i("Portal", "Übernommen: " + names.joinToString(", "))
            }
            names.size
        }
    }

    private fun post(path: String, body: String): String? {
        val request = Request.Builder().url(License.serverUrl + path)
            .header("User-Agent", "AVIO/" + BuildConfig.VERSION_NAME)
            .post(body.toRequestBody(json)).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) { AppLog.w("Portal", "HTTP ${response.code} für $path"); return null }
            return response.body.string()
        }
    }

    /** ECDH(P-256) → HKDF-SHA256 (empty salt, info "avio-inbox-v1") → AES-256-GCM. */
    private fun decrypt(context: Context, envelope: JSONObject): String {
        val own = privateKey(context) ?: error("Kein privater Schlüssel")
        val peer = KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(Base64.decode(envelope.getString("epk"), Base64.DEFAULT))
        )
        val shared = KeyAgreement.getInstance("ECDH").run { init(own); doPhase(peer, true); generateSecret() }
        val key = hkdf(shared, INFO.toByteArray(), 32)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
            GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.DEFAULT)))
        return String(cipher.doFinal(Base64.decode(envelope.getString("ct"), Base64.DEFAULT)), Charsets.UTF_8)
    }

    private fun hkdf(ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val extract = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(ByteArray(32), "HmacSHA256")) }
        val prk = extract.doFinal(ikm)
        val expand = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(prk, "HmacSHA256")) }
        expand.update(info)
        expand.update(1.toByte())
        return expand.doFinal().copyOf(length)
    }

    /** Saves a playlist or connects Jellyfin/Emby; returns a short name for the message. */
    private suspend fun importItem(context: Context, kind: String, data: JSONObject): String {
        fun field(name: String) = data.optString(name).trim()
        fun url(name: String) = field(name).also {
            require(it.startsWith("http://", true) || it.startsWith("https://", true)) { "Ungültige Adresse" }
        }
        return when (kind) {
            "playlist" -> {
                val epg = field("epg").takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                val config = when (field("type")) {
                    "xtream" -> PlaylistConfig(
                        id = "", name = field("name").ifBlank { "Xtream" }.take(60), kind = "XTREAM",
                        endpoint = url("server").trimEnd('/'), username = field("username"),
                        secret = data.optString("password"), epgUrl = epg
                    )
                    "m3u" -> PlaylistConfig(
                        id = "", name = field("name").ifBlank { "M3U" }.take(60), kind = "M3U",
                        endpoint = url("url"), epgUrl = epg
                    )
                    else -> error("Unbekannter Playlist-Typ")
                }
                PlaylistRepository(context).save(config)
                "Playlist „${config.name}“"
            }
            "jellyfin", "emby" -> {
                val type = if (kind == "jellyfin") MediaServerType.JELLYFIN else MediaServerType.EMBY
                MediaServers.connect(context, type, url("server"), field("username"), data.optString("password"))
                type.label
            }
            else -> error("Unbekannter Eintrag $kind")
        }
    }
}
