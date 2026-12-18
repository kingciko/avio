package com.avio.player.data

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.avio.player.BuildConfig
import com.avio.player.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit

/**
 * Licence of this device, checked with the AVIO server (server/ in the repo).
 *
 * The app creates a device id (shown to the user, e.g. K7Q2-9XFA-3MDP) and a
 * secret once. On start and twice a day it reports to the server, which
 * answers with a status signed by its ECDSA key; the app only trusts answers
 * that carry a valid signature for the key built in at compile time
 * (CI secret LICENSE_PUBLIC_KEY). The last good answer is kept, so the app
 * also works offline for a while.
 *
 * Without a built-in key licensing is switched off (test builds) and the app
 * is fully usable.
 */
object License {
    enum class State { UNKNOWN, ACTIVE, TRIAL, EXPIRED, BLOCKED }

    /** Offline: a verified status is trusted this long after the last contact. */
    private const val OFFLINE_GRACE_MS = 30L * 24 * 3600_000
    /** How often the app asks the server while it is running. */
    const val CHECK_INTERVAL_MS = 12L * 3600_000

    private const val PREFS = "azeyn_license"
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val json = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    val enabled: Boolean get() = BuildConfig.LICENSE_PUBLIC_KEY.isNotBlank()
    val serverUrl: String get() = BuildConfig.LICENSE_URL.trimEnd('/')

    var state by mutableStateOf(State.UNKNOWN)
        private set
    /** End of licence or trial (ms), null = unlimited. */
    var until by mutableStateOf<Long?>(null)
        private set
    var plan by mutableStateOf<String?>(null)
        private set
    /** Message from the admin panel for all apps, or null. */
    var message by mutableStateOf<String?>(null)
        private set
    /** Last time the server answered (ms), 0 = never. */
    var lastContact by mutableStateOf(0L)
        private set
    var checking by mutableStateOf(false)
        private set
    /** True after the first server check of this app start (successful or not). */
    var checkedOnce by mutableStateOf(false)
        private set
    /** Items waiting in the customer portal (from the last server answer). */
    var inbox by mutableStateOf(0)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Device id, created on first use. */
    fun deviceId(context: Context): String {
        val p = prefs(context)
        p.getString("device_id", null)?.let { return it }
        val random = SecureRandom()
        val raw = (1..12).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
        val id = raw.chunked(4).joinToString("-")
        p.edit().putString("device_id", id).apply()
        return id
    }

    /**
     * Device key for the customer portal (shown in the app, like the id).
     * Made by the app; the server only keeps a hash of it.
     */
    fun deviceKey(context: Context): String {
        val p = prefs(context)
        p.getString("device_key", null)?.let { stored ->
            runCatching { SecretStore().decrypt(stored) }.getOrNull()?.let { return it }
        }
        return newDeviceKey(context)
    }

    /** Makes a new device key (old one stops working once the server got the new one). */
    fun newDeviceKey(context: Context): String {
        val random = SecureRandom()
        val key = (1..12).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("").chunked(4).joinToString("-")
        prefs(context).edit().putString("device_key", SecretStore().encrypt(key)).apply()
        return key
    }

    /** Customer portal with id and key filled in (for the QR code). */
    fun portalUrl(context: Context): String =
        "$serverUrl/portal?d=" + deviceId(context) + "&k=" + deviceKey(context)

    /** Secret that proves to the server that this app owns the id (stored encrypted). */
    internal fun deviceSecret(context: Context): String {
        val p = prefs(context)
        p.getString("device_secret", null)?.let { stored ->
            runCatching { SecretStore().decrypt(stored) }.getOrNull()?.let { return it }
        }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val secret = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        p.edit().putString("device_secret", SecretStore().encrypt(secret)).apply()
        return secret
    }

    // ---------- request signatures
    //
    // An ECDSA P-256 key in the Android Keystore (it cannot be read out of the
    // device). The public key is registered once together with the secret;
    // afterwards requests are signed and the secret is no longer sent.

    private const val SIGN_ALIAS = "avio.device.sign.v1"

    private fun signingKey(): java.security.KeyStore.PrivateKeyEntry? = runCatching {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(SIGN_ALIAS, null) as? java.security.KeyStore.PrivateKeyEntry)?.let { return@runCatching it }
        val generator = java.security.KeyPairGenerator.getInstance(
            android.security.keystore.KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore"
        )
        generator.initialize(
            android.security.keystore.KeyGenParameterSpec.Builder(
                SIGN_ALIAS, android.security.keystore.KeyProperties.PURPOSE_SIGN
            )
                .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                .setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
                .build()
        )
        generator.generateKeyPair()
        store.getEntry(SIGN_ALIAS, null) as? java.security.KeyStore.PrivateKeyEntry
    }.onFailure { AppLog.w("License", "Keystore-Schlüssel nicht verfügbar: ${it.javaClass.simpleName}") }.getOrNull()

    private fun signPublicKey(): String? = signingKey()?.certificate?.publicKey?.encoded
        ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }

    /** True once the server stored our public key: then requests are signed. */
    private fun signRegistered(context: Context) = prefs(context).getBoolean("sign_registered", false)

    /**
     * Builds a POST to the AVIO server. Signed when the key is registered,
     * otherwise with the device secret (first contact) and the public key.
     */
    internal fun authorizedPost(context: Context, path: String, fields: JSONObject): Request {
        val entry = if (signRegistered(context)) signingKey() else null
        if (entry == null) {
            fields.put("device_id", deviceId(context)).put("device_secret", deviceSecret(context))
            signPublicKey()?.let { fields.put("sign_key", it) }
        }
        val raw = fields.toString()
        val builder = Request.Builder().url(serverUrl + path)
            .header("User-Agent", "AVIO/" + BuildConfig.VERSION_NAME)
            .post(raw.toRequestBody(json))
        if (entry != null) {
            val ts = System.currentTimeMillis().toString()
            val nonce = ByteArray(18).also { SecureRandom().nextBytes(it) }
                .let { Base64.encodeToString(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
            val bodyHash = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val message = listOf("POST", path, deviceId(context), ts, nonce, bodyHash).joinToString("\n")
            val signature = Signature.getInstance("SHA256withECDSA").run {
                initSign(entry.privateKey)
                update(message.toByteArray(Charsets.UTF_8))
                sign()
            }
            builder.header("X-Avio-Device", deviceId(context))
                .header("X-Avio-Time", ts)
                .header("X-Avio-Nonce", nonce)
                .header("X-Avio-Signature", Base64.encodeToString(signature, Base64.NO_WRAP))
        }
        return builder.build()
    }

    /** Address of the activation page with this device filled in (for the QR code). */
    fun activationUrl(context: Context): String = "$serverUrl/aktivieren?d=" + deviceId(context)

    /** Loads the last verified status from storage; call once at start. */
    fun load(context: Context) {
        if (!enabled) { state = State.ACTIVE; return }
        val p = prefs(context)
        val payload = p.getString("payload", null)
        val sig = p.getString("sig", null)
        lastContact = p.getLong("last_contact", 0L)
        if (payload == null || sig == null || !verify(payload, sig)) { state = State.UNKNOWN; return }
        apply(context, payload, fromCache = true)
    }

    /** Asks the server; keeps the cached status when it cannot be reached. */
    suspend fun check(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext true
        checking = true
        try {
            val fields = JSONObject()
                .put("model", (Build.MANUFACTURER + " " + Build.MODEL).trim().take(80))
                .put("app_version", BuildConfig.VERSION_NAME)
                .put("android", Build.VERSION.SDK_INT.toString())
                .put("device_key", deviceKey(context))
                .put("enc_key", PortalInbox.publicKey(context))
            val request = authorizedPost(context, "/api/v1/device/hello", fields)
            http.newCall(request).execute().use { response ->
                val text = response.body.string()
                if (response.code == 401 && text.contains("signature_required")) {
                    // The server already has our key (e.g. app data restored): sign from now on.
                    if (!signRegistered(context) && signingKey() != null) {
                        prefs(context).edit().putBoolean("sign_registered", true).apply()
                    }
                    AppLog.w("License", "Server verlangt signierte Anfragen")
                    return@withContext false
                }
                if (response.code == 403 && text.contains("device_mismatch")) {
                    AppLog.w("License", "Server kennt diese Geräte-ID mit anderem Schlüssel")
                    return@withContext false
                }
                if (!response.isSuccessful) { AppLog.w("License", "HTTP ${response.code}"); return@withContext false }
                val o = JSONObject(text)
                val payload = o.getString("payload")
                val sig = o.getString("sig")
                if (!verify(payload, sig)) { AppLog.w("License", "Signatur ungültig – Antwort verworfen"); return@withContext false }
                val now = System.currentTimeMillis()
                val signedAuth = runCatching { JSONObject(payload).optBoolean("signed_auth") }.getOrDefault(false)
                prefs(context).edit().putString("payload", payload).putString("sig", sig).putLong("last_contact", now)
                    .putBoolean("sign_registered", signedAuth && signingKey() != null).apply()
                lastContact = now
                apply(context, payload, fromCache = false)
                AppLog.i("License", "Status: $state" + (until?.let { " bis " + java.util.Date(it) } ?: ""))
                true
            }
        } catch (e: Exception) {
            AppLog.w("License", "Server nicht erreichbar: ${e.javaClass.simpleName}")
            // Offline for too long: no longer trust the cached status.
            if (lastContact > 0 && System.currentTimeMillis() - lastContact > OFFLINE_GRACE_MS &&
                state in setOf(State.ACTIVE, State.TRIAL)) state = State.UNKNOWN
            false
        } finally {
            checking = false
            checkedOnce = true
        }
    }

    private fun apply(context: Context, payload: String, fromCache: Boolean) {
        val o = runCatching { JSONObject(payload) }.getOrNull() ?: return
        if (o.optString("device_id") != deviceId(context)) { state = State.UNKNOWN; return }
        val serverTime = o.optLong("server_time")
        // A clock turned back must not bring a licence back to life.
        val now = maxOf(System.currentTimeMillis(), serverTime)
        val end = if (o.isNull("until")) null else o.optLong("until")
        until = end
        plan = o.optString("plan").takeIf { !o.isNull("plan") && it.isNotBlank() }
        message = o.optString("message").takeIf { !o.isNull("message") && it.isNotBlank() }
        inbox = o.optInt("inbox", 0)
        state = when (o.optString("state")) {
            "active" -> if (end == null || end > now) State.ACTIVE else State.EXPIRED
            "trial" -> if (end != null && end > now) State.TRIAL else State.EXPIRED
            "blocked" -> State.BLOCKED
            "expired" -> State.EXPIRED
            else -> State.UNKNOWN
        }
        if (fromCache && lastContact > 0 && System.currentTimeMillis() - lastContact > OFFLINE_GRACE_MS &&
            state in setOf(State.ACTIVE, State.TRIAL)) state = State.UNKNOWN
    }

    /** True while the app may be used. */
    /** Store edition: the licence server never locks the app (Google Play handles the purchase). */
    private val gating: Boolean get() = BuildConfig.LICENSE_GATING
    val usable: Boolean get() = !enabled || !gating || state == State.ACTIVE || state == State.TRIAL

    /** The lock screen shows once the state is known to be bad, or after a failed first check. */
    val locked: Boolean get() = enabled && gating && !usable && (checkedOnce || state != State.UNKNOWN)

    private fun verify(payload: String, signature: String): Boolean = runCatching {
        val key = KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(Base64.decode(BuildConfig.LICENSE_PUBLIC_KEY.trim(), Base64.DEFAULT))
        )
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(payload.toByteArray(Charsets.UTF_8))
            verify(Base64.decode(signature, Base64.DEFAULT))
        }
    }.getOrDefault(false)

    /** Days left (rounded up), or null for unlimited / unknown. */
    fun daysLeft(): Long? = until?.let { ((it - System.currentTimeMillis()) / 86_400_000.0).let { d -> kotlin.math.ceil(d).toLong().coerceAtLeast(0) } }
}
