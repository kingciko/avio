package com.avio.player.data

import android.content.Context
import android.os.Build
import com.avio.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Crashes and playback errors go to the admin panel of the AVIO server, with
 * device model, app and Android version. Reports wait as small files on the
 * device and are sent at the next start or after the next error. Stream
 * addresses and log-ins are removed before anything is stored.
 */
object ErrorReports {
    private const val MAX_FILES = 30
    private const val PLAYBACK_PER_DAY = 20
    private val lock = Mutex()
    @Volatile private var appContext: Context? = null
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun dir(context: Context) = File(context.filesDir, "reports").apply { mkdirs() }

    /** Catches crashes (saved, sent at the next start), then lets Android end the app as usual. */
    fun install(context: Context) {
        val app = context.applicationContext
        if (appContext != null) return
        appContext = app
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val title = (error.javaClass.simpleName + ": " + (error.message ?: "")).trim()
                save(app, "crash", title, "Thread: " + thread.name + "\n" + android.util.Log.getStackTraceString(error))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** A stream could not be played; at most [PLAYBACK_PER_DAY] a day are kept. */
    fun playback(title: String, detail: String?) {
        val app = appContext ?: return
        val prefs = app.getSharedPreferences("azeyn_reports", Context.MODE_PRIVATE)
        val day = System.currentTimeMillis() / 86_400_000L
        val count = if (prefs.getLong("day", -1) == day) prefs.getInt("count", 0) else 0
        if (count >= PLAYBACK_PER_DAY) return
        prefs.edit().putLong("day", day).putInt("count", count + 1).apply()
        runCatching { save(app, "playback", title, detail) }
        Catalogs.scope.launch { flush(app) }
    }

    private val url = Regex("[a-zA-Z][a-zA-Z0-9+.-]*://[^\\s\"'<>]+")
    private val secret = Regex("(?i)(password|username|token|key)=[^&\\s]+")

    /** Removes stream addresses and log-ins (they hold the customer's provider account). */
    internal fun clean(text: String?, max: Int): String =
        secret.replace(url.replace(text.orEmpty(), "<url>"), "$1=…").take(max)

    private fun save(context: Context, kind: String, title: String, detail: String?) {
        val files = dir(context).listFiles()?.sortedBy { it.name }.orEmpty()
        if (files.size >= MAX_FILES) files.take(files.size - MAX_FILES + 1).forEach { it.delete() }
        val o = JSONObject()
            .put("kind", kind)
            .put("title", clean(title, 300).ifBlank { kind })
            .put("detail", clean(detail, 8000))
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("android", Build.VERSION.SDK_INT.toString())
        File(dir(context), "${System.currentTimeMillis()}_${kind}.json").writeText(o.toString())
    }

    /** Sends waiting reports; keeps them when the server cannot be reached. */
    suspend fun flush(context: Context) = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!License.enabled) return@withContext
            val app = context.applicationContext
            for (file in dir(app).listFiles()?.sortedBy { it.name }.orEmpty()) {
                val fields = runCatching { JSONObject(file.readText()) }.getOrNull()
                if (fields == null) { file.delete(); continue }
                val sent = runCatching {
                    http.newCall(License.authorizedPost(app, "/api/v1/device/report", fields)).execute().use { r ->
                        // 4xx: the server will never take it (unknown device, bad data).
                        r.isSuccessful || r.code in 400..499 && r.code != 401 && r.code != 429
                    }
                }.getOrDefault(false)
                if (!sent) break
                file.delete()
            }
        }
    }
}
