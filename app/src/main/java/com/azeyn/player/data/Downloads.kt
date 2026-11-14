package com.azeyn.player.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A movie or episode saved on the device for watching offline. */
data class DownloadEntry(
    val id: Long,
    val title: String,
    val subtitle: String?,
    val file: String,
    val posterUrl: String?
)

data class DownloadStatus(val done: Boolean, val failed: Boolean, val progress: Float)

/**
 * Downloads of Jellyfin/Emby/Plex titles via Android's download manager:
 * they continue in the background (with a notification) and are stored in
 * the app's own folder, so they are removed with the app.
 */
object Downloads {
    private const val PREFS = "azeyn_downloads"
    val items = mutableStateListOf<DownloadEntry>()
    private var appContext: Context? = null

    fun load(context: Context) {
        appContext = context.applicationContext
        items.clear()
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null) ?: return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                items.add(DownloadEntry(o.getLong("id"), o.getString("title"), o.optString("subtitle").ifBlank { null },
                    o.getString("file"), o.optString("poster").ifBlank { null }))
            }
        }
    }

    private fun save() {
        val array = JSONArray()
        items.forEach {
            array.put(JSONObject().put("id", it.id).put("title", it.title).put("subtitle", it.subtitle ?: "")
                .put("file", it.file).put("poster", it.posterUrl ?: ""))
        }
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("list", array.toString())?.apply()
    }

    private fun manager(context: Context) = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private fun extension(url: String): String {
        val path = Uri.parse(url).lastPathSegment.orEmpty()
        val ext = path.substringAfterLast('.', "").lowercase()
        val container = Uri.parse(url).getQueryParameter("container")?.substringBefore(',')
        return when {
            ext in setOf("mkv", "mp4", "m4v", "avi", "mov", "ts", "webm") -> ext
            !container.isNullOrBlank() -> container
            else -> "mkv"
        }
    }

    /** Starts a download; returns false when it is already there. */
    fun start(context: Context, title: String, subtitle: String?, url: String, posterUrl: String?): Boolean {
        val app = context.applicationContext
        if (items.any { it.title == title && it.subtitle == subtitle }) return false
        val safe = (title + (subtitle?.let { " - $it" } ?: "")).replace(Regex("[^A-Za-z0-9äöüÄÖÜß ._-]"), "_").take(80)
        val name = "$safe.${extension(url)}"
        val dir = app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setDescription(subtitle ?: "AVIO")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(app, Environment.DIRECTORY_MOVIES, name)
            .setAllowedOverMetered(true)
        val id = manager(app).enqueue(request)
        items.add(0, DownloadEntry(id, title, subtitle, File(dir, name).absolutePath, posterUrl))
        save()
        AppLog.i("Download", "Gestartet: $title ${subtitle.orEmpty()}")
        return true
    }

    fun status(context: Context, entry: DownloadEntry): DownloadStatus {
        val cursor = manager(context).query(DownloadManager.Query().setFilterById(entry.id))
        cursor?.use { c ->
            if (c.moveToFirst()) {
                val state = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                return DownloadStatus(
                    done = state == DownloadManager.STATUS_SUCCESSFUL,
                    failed = state == DownloadManager.STATUS_FAILED,
                    progress = if (total > 0) done.toFloat() / total else 0f
                )
            }
        }
        // Not known to the download manager any more: finished if the file exists.
        val exists = File(entry.file).let { it.exists() && it.length() > 0 }
        return DownloadStatus(done = exists, failed = !exists, progress = if (exists) 1f else 0f)
    }

    fun remove(context: Context, entry: DownloadEntry) {
        runCatching { manager(context).remove(entry.id) }
        runCatching { File(entry.file).delete() }
        items.remove(entry)
        save()
    }
}
