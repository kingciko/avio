package com.azeyn.player.data

import android.content.Context
import android.os.Build
import com.azeyn.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** A newer version announced in latest.json. */
data class UpdateInfo(val versionCode: Long, val versionName: String, val apkUrl: String, val notes: String?)

/**
 * In-app update: reads a small latest.json from the update address, e.g.
 * {"versionCode": 101, "versionName": "0.0.21", "apk": "https://…/AzeynPlayer-0.0.21.apk", "notes": "…"},
 * downloads the APK when it is newer and hands it to [UpdateInstaller].
 */
object UpdateChecker {
    private const val PREFS = "azeyn_settings"
    const val DEFAULT_URL = "https://github.com/kingciko/azeyn-player-releases/releases/latest/download/latest.json"

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun url(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("update_url", null)
            ?: BuildConfig.UPDATE_URL.ifBlank { DEFAULT_URL }

    fun setUrl(context: Context, value: String?) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (value.isNullOrBlank()) remove("update_url") else putString("update_url", value.trim())
        }.apply()

    fun autoCheck(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("update_auto", true)

    fun setAutoCheck(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("update_auto", on).apply()

    private fun installedCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }

    /** The newer version, or null when the app is up to date (or the address can't be read). */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url(context)).header("Cache-Control", "no-cache").get().build()).execute().use { response ->
                if (!response.isSuccessful) {
                    AppLog.w("Update", "Prüfung: HTTP ${response.code}")
                    return@runCatching null
                }
                val json = JSONObject(response.body.string())
                val info = UpdateInfo(
                    versionCode = json.getLong("versionCode"),
                    versionName = json.optString("versionName", "?"),
                    apkUrl = json.getString("apk"),
                    notes = json.optString("notes").takeIf { it.isNotBlank() }
                )
                val installed = installedCode(context)
                AppLog.i("Update", "Prüfung: verfügbar ${info.versionName} (${info.versionCode}), installiert $installed")
                info.takeIf { it.versionCode > installed }
            }
        }.onFailure { AppLog.w("Update", "Prüfung fehlgeschlagen", it) }.getOrNull()
    }

    /** Downloads the APK; [progress] gets 0..1 (or -1 when the size is unknown). */
    suspend fun download(context: Context, info: UpdateInfo, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "update.apk")
        http.newCall(Request.Builder().url(info.apkUrl).get().build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Download fehlgeschlagen (HTTP ${response.code}).")
            val total = response.body.contentLength()
            response.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        progress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
        }
        file
    }
}
