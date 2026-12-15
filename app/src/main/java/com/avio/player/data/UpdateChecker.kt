package com.avio.player.data

import android.content.Context
import android.os.Build
import com.avio.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** A newer version announced in latest.json. */
data class UpdateInfo(
    val versionCode: Long, val versionName: String, val apkUrl: String, val notes: String?,
    /** Universal APK, used when the one for this processor type cannot be downloaded. */
    val fallbackApkUrl: String? = null
)

/**
 * In-app update: reads a small latest.json from the update address, e.g.
 * {"versionCode": 101, "versionName": "0.0.21", "apk": "https://…/AzeynPlayer-0.0.21.apk", "notes": "…"},
 * downloads the APK when it is newer and hands it to [UpdateInstaller].
 */
object UpdateChecker {
    private const val PREFS = "azeyn_settings"
    /** Built-in address (from the build, decrypted only when used). */
    private fun builtIn(hex: String): String {
        if (hex.isEmpty()) return ""
        val key = BuildConfig.LINK_KEY.chunked(2).map { it.toInt(16).toByte() }
        val data = hex.chunked(2).map { it.toInt(16) }
        return String(ByteArray(data.size) { i -> (data[i] xor key[i % key.size].toInt()).toByte() }, Charsets.UTF_8)
    }

    val hasBuiltIn: Boolean get() = BuildConfig.UPDATE_JSON_LINK.isNotEmpty()

    /**
     * Google links become direct downloads: Drive files ("…/file/d/<id>/view")
     * and Google Sheets ("…/spreadsheets/d/<id>/edit" → CSV export).
     */
    fun direct(link: String): String {
        // A bare server address ("https://host/" or "https://host") means its latest.json.
        runCatching { android.net.Uri.parse(link) }.getOrNull()?.let { uri ->
            val path = uri.path.orEmpty()
            if (uri.host != null && "google" !in uri.host!! && (path.isEmpty() || path == "/")) {
                return link.trimEnd('/') + "/latest.json"
            }
        }
        Regex("docs\\.google\\.com/spreadsheets/d/([A-Za-z0-9_-]+)").find(link)?.let { m ->
            if ("/d/e/" in link) return link.substringBefore("/pub") + "/pub?output=csv"
            return "https://docs.google.com/spreadsheets/d/${m.groupValues[1]}/export?format=csv"
        }
        val id = Regex("/file/d/([A-Za-z0-9_-]+)").find(link)?.groupValues?.get(1)
            ?: Regex("[?&]id=([A-Za-z0-9_-]+)").find(link)?.groupValues?.get(1)?.takeIf { "drive.google" in link }
        return if (id != null) "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t" else link
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Own address set in the settings (empty = the built-in one). */
    fun customUrl(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("update_url", null).orEmpty()

    /** Own update server (Unraid + Cloudflare tunnel). */
    const val DEFAULT_URL = "https://avio.cko.pp.ua/latest.json"

    /** Own address from the settings, else the AVIO update server. */
    /** Always the AVIO update server (an own address can no longer be set). */
    @Suppress("UNUSED_PARAMETER")
    private fun url(context: Context): String = DEFAULT_URL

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
            val address = url(context)
            if (address.isBlank()) {
                AppLog.i("Update", "Keine Update-Adresse hinterlegt")
                return@runCatching null
            }
            http.newCall(Request.Builder().url(direct(address)).header("Cache-Control", "no-cache").get().build()).execute().use { response ->
                if (!response.isSuccessful) {
                    AppLog.w("Update", "Prüfung: HTTP ${response.code}")
                    return@runCatching null
                }
                val body = response.body.string()
                if (body.trimStart().startsWith("<")) {
                    throw IllegalStateException("Statt der Tabelle kam eine Webseite – ist sie für „Jeder mit dem Link“ freigegeben?")
                }
                val values = parse(body)
                val info = UpdateInfo(
                    versionCode = values["versioncode"]?.toLongOrNull() ?: run {
                        // Show what arrived (first lines, no links) so a wrong sheet layout is easy to spot.
                        val preview = body.lineSequence().take(4).joinToString(" | ") { it.take(60) }
                            .replace(Regex("https?://\\S+"), "<link>")
                        throw IllegalStateException("versionCode fehlt in der Update-Datei. Gelesen: $preview")
                    },
                    versionName = values["versionname"] ?: "?",
                    // The file may name the APK link; otherwise the built-in one is used.
                    // The file names the APK; a bare file name is taken relative to the server.
                    apkUrl = values["apk"]?.takeIf { it.isNotBlank() }?.let { apk ->
                        if (apk.startsWith("http")) apk else direct(address).substringBeforeLast('/') + "/" + apk.trimStart('/')
                    } ?: if ("google" !in address) {
                        // No "apk" entry: the build's usual file name next to latest.json.
                        direct(address).substringBeforeLast('/') + "/AVIO-" + (values["versionname"] ?: "") + ".apk"
                    } else builtIn(BuildConfig.UPDATE_APK_LINK),
                    notes = values["notes"]?.takeIf { it.isNotBlank() }
                ).let { base ->
                    // Smaller APK for this processor type ("apk_arm64-v8a", "apk_armeabi-v7a"), the universal one as fallback.
                    val split = Build.SUPPORTED_ABIS.firstNotNullOfOrNull { abi -> values["apk_" + abi.lowercase()]?.takeIf { it.isNotBlank() } }
                        ?.let { apk -> if (apk.startsWith("http")) apk else direct(address).substringBeforeLast('/') + "/" + apk.trimStart('/') }
                    if (split != null && split != base.apkUrl) base.copy(apkUrl = split, fallbackApkUrl = base.apkUrl) else base
                }
                val installed = installedCode(context)
                AppLog.i("Update", "Prüfung: verfügbar ${info.versionName} (${info.versionCode}), installiert $installed")
                info.takeIf { it.versionCode > installed }
            }
        }.onFailure { AppLog.w("Update", "Prüfung fehlgeschlagen", it) }.getOrNull()
    }

    /**
     * Reads latest.json ({"versionCode": …}) or a Google Sheet exported as CSV
     * with rows "versionCode,105" / "versionName,0.0.23" / "apk,<link>" / "notes,…".
     */
    private fun parse(text: String): Map<String, String> {
        val body = text.trim().removePrefix("\uFEFF")
        if (body.startsWith("{")) {
            val json = JSONObject(body)
            return json.keys().asSequence().associate { it.lowercase() to json.optString(it) }
        }
        val rows = body.lines().map { line -> line.split(',', ';', '\t').map { it.trim().trim('"') } }.filter { r -> r.any { it.isNotBlank() } }
        fun norm(key: String) = key.lowercase().replace(" ", "").replace("_", "").replace("-", "")
        val known = setOf("versioncode", "versionname", "apk", "notes")
        // Layout 1: header row (versionCode | versionName | apk | notes) with the values in the row below.
        val header = rows.indexOfFirst { r -> r.count { norm(it) in known } >= 2 }
        if (header >= 0 && header + 1 < rows.size) {
            val keys = rows[header].map(::norm)
            val values = rows[header + 1]
            val map = keys.mapIndexedNotNull { i, k -> if (k in known) k to values.getOrElse(i) { "" }.trim() else null }.toMap()
            if (map["versioncode"]?.toLongOrNull() != null) return map
        }
        // Layout 2: one row per entry (versionCode | 105), also when it does not start in the first column.
        return rows.mapNotNull { cells ->
            val i = cells.indexOfFirst { norm(it) in known }
            if (i < 0 || i + 1 >= cells.size) null
            else norm(cells[i]) to cells.drop(i + 1).joinToString(",").trim().trim('"', ',')
        }.toMap()
    }

    /** Downloads the APK; [progress] gets 0..1 (or -1 when the size is unknown). */
    suspend fun download(context: Context, info: UpdateInfo, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "update.apk")
        if (info.apkUrl.isBlank()) throw IllegalStateException("Kein Download-Link für das Update hinterlegt.")
        try {
            fetch(info.apkUrl, file, progress)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val fallback = info.fallbackApkUrl ?: throw e
            AppLog.w("Update", "Passendes APK nicht ladbar, nehme das universelle", e)
            fetch(fallback, file, progress)
        }
        file
    }

    private fun fetch(url: String, file: File, progress: (Float) -> Unit) {
        http.newCall(Request.Builder().url(direct(url)).get().build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Download fehlgeschlagen (HTTP ${response.code}).")
            if (response.body.contentType()?.subtype == "html") {
                throw IllegalStateException("Google Drive hat statt der Datei eine Webseite geliefert – ist die Datei für „Jeder mit dem Link“ freigegeben?")
            }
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
    }
}
