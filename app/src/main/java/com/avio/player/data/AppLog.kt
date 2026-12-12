package com.avio.player.data

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * App log for troubleshooting. Kept on the device (about 2 × 1 MB), can be
 * downloaded from the settings. Logins never end up in it: user names,
 * passwords, tokens and server names are masked before anything is written.
 */
object AppLog {
    private const val MAX_BYTES = 1_000_000L
    private var dir: File? = null
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
    private val lock = Any()

    fun init(context: Context) {
        dir = File(context.filesDir, "logs").apply { mkdirs() }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            e("CRASH", "Absturz in Thread ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }

    fun i(tag: String, message: String) = write("I", tag, message, null)
    fun w(tag: String, message: String, error: Throwable? = null) = write("W", tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = write("E", tag, message, error)

    private fun write(level: String, tag: String, message: String, error: Throwable?) {
        // Leaving a screen cancels its loading: that is normal, not an error.
        if (error is kotlinx.coroutines.CancellationException) return
        val folder = dir ?: return
        val line = buildString {
            append(synchronized(time) { time.format(Date()) }).append(' ').append(level).append('/').append(tag)
                .append(": ").append(message)
            if (error != null) append('\n').append(error.stackTraceToString().lineSequence().take(25).joinToString("\n"))
            append('\n')
        }
        runCatching {
            synchronized(lock) {
                val file = File(folder, "azeyn.log")
                if (file.length() > MAX_BYTES) {
                    File(folder, "azeyn.old.log").delete()
                    file.renameTo(File(folder, "azeyn.old.log"))
                }
                File(folder, "azeyn.log").appendText(redact(line))
            }
        }
    }

    /** Full report: device info, the app log and the recent system log of this app. */
    fun report(context: Context): String {
        val folder = dir ?: File(context.filesDir, "logs")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val header = buildString {
            appendLine("rlim – Fehlerprotokoll")
            appendLine("Erstellt: ${synchronized(time) { time.format(Date()) }}")
            appendLine("Version: ${info.versionName} (${@Suppress("DEPRECATION") info.versionCode})")
            appendLine("Gerät: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            val dm = context.resources.displayMetrics
            appendLine("Bildschirm: ${dm.widthPixels}×${dm.heightPixels} · Dichte ${dm.density}")
            appendLine("TV-Gerät: ${com.avio.player.ui.isTvDevice(context)}")
            appendLine("Signatur: ${signature(context)}")
            appendLine()
        }
        val app = synchronized(lock) {
            listOf("azeyn.old.log", "azeyn.log").joinToString("") { name ->
                File(folder, name).takeIf { it.exists() }?.readText().orEmpty()
            }
        }
        val system = runCatching {
            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "800", "--pid=${android.os.Process.myPid()}"))
            try {
                process.inputStream.bufferedReader().readText()
            } finally {
                process.destroy()
            }
        }.getOrDefault("(Systemprotokoll nicht verfügbar)")
        return header + "===== App =====\n" + app.ifBlank { "(leer)\n" } +
            "\n===== System (letzte Einträge) =====\n" + redact(system)
    }

    /** Short fingerprint of the signing key; must be the same for every update. */
    fun signature(context: Context): String = runCatching {
        val pm = context.packageManager
        val bytes = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo!!.apkContentsSigners.first().toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures!!.first().toByteArray()
        }
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("unbekannt")

    fun clear() {
        synchronized(lock) { dir?.listFiles()?.forEach { it.delete() } }
    }

    private val patterns = listOf(
        Regex("(?i)(username|password|user|pass|pwd|token|key|api_key)=([^&\\s\"']+)") to "$1=***",
        Regex("(?i)/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/") to "/$1/***/***/",
        Regex("(?i)(https?://)([^/\\s@]+@)?[^/\\s:\"']+") to "$1<server>",
        // Host names and addresses in error messages ("Unable to resolve host …").
        Regex("(?i)(host|hostname) \"[^\"]+\"") to "$1 \"<server>\"",
        Regex("(?i)(connect to )[^\\s/:\"]+") to "$1<server>",
        Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b") to "<ip>",
        // Xtream live links without /live/: <server>:port/<user>/<pass>/<id>
        Regex("(<server>(?::\\d+)?)/[^/\\s]+/[^/\\s]+/(\\d+)") to "$1/***/***/$2"
    )

    fun redact(text: String): String = patterns.fold(text) { acc, (regex, replacement) -> regex.replace(acc, replacement) }
}
