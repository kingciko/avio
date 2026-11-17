package com.azeyn.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Data prepared by the AVIO server (sports fixtures, TMDB, extra EPG). The
 * server keeps the API keys and answers only signed requests of devices with
 * a trial or licence. Every caller has a fallback, so a missing server or
 * source only means "do it yourself as before".
 */
object AvioCloud {
    @Volatile private var appContext: Context? = null
    /** Sources the server said it does not offer (e.g. no TMDB key there), with retry time. */
    private val off = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun init(context: Context) { appContext = context.applicationContext }

    /** Server usable right now (licence server built in and this device allowed). */
    val available: Boolean get() = appContext != null && License.enabled && License.usable

    fun offers(source: String): Boolean = available && (off[source] ?: 0L) < System.currentTimeMillis()

    /**
     * POSTs to /api/v1/meta/<name>; returns the response text or null. The
     * source is skipped for a while when the server does not offer it.
     */
    suspend fun call(name: String, fields: JSONObject = JSONObject(), source: String = name): String? {
        val context = appContext ?: return null
        if (!offers(source)) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = License.authorizedPost(context, "/api/v1/meta/$name", fields)
                http.newCall(request).execute().use { r ->
                    when {
                        r.isSuccessful -> r.body.string()
                        // Not configured / not allowed: don't ask again for 30 minutes.
                        r.code == 503 || r.code == 402 || r.code == 403 || r.code == 401 || r.code == 404 && name != "tmdb" && name != "epg" -> {
                            off[source] = System.currentTimeMillis() + 30 * 60_000L
                            AppLog.w("Cloud", "$name → HTTP ${r.code}")
                            null
                        }
                        else -> { AppLog.w("Cloud", "$name → HTTP ${r.code}"); null }
                    }
                }
            }.onFailure { AppLog.w("Cloud", "$name fehlgeschlagen", it) }.getOrNull()
        }
    }
}
