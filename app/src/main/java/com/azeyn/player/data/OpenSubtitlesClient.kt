package com.azeyn.player.data

import android.content.Context
import com.azeyn.player.BuildConfig
import com.azeyn.player.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** One subtitle file found on OpenSubtitles. */
data class OnlineSubtitle(
    val fileId: Long,
    val language: String,
    val release: String,
    val downloads: Int,
    val hearingImpaired: Boolean,
    val machineTranslated: Boolean
)

/**
 * Subtitles from OpenSubtitles.com (REST API v1). Needs an API key – the one
 * built into the app (CI secret OPENSUBTITLES_API_KEY) or one the user enters.
 * Without an account OpenSubtitles allows a few downloads per day; with a
 * free account more. Downloaded files are kept in the app cache.
 */
object OpenSubtitlesClient {
    private const val BASE = "https://api.opensubtitles.com/api/v1"
    private const val PREFS = "azeyn_settings"
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = "application/json".toMediaType()
    private var token: String? = null
    private var tokenBase: String? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ownKey(context: Context): String = prefs(context).getString("os_api_key", "") ?: ""
    fun user(context: Context): String = prefs(context).getString("os_user", "") ?: ""
    fun hasPassword(context: Context): Boolean = !prefs(context).getString("os_pass", null).isNullOrBlank()

    private fun apiKey(context: Context): String = ownKey(context).trim().ifBlank { BuildConfig.OPENSUBTITLES_KEY.trim() }

    fun available(context: Context): Boolean = apiKey(context).isNotBlank()

    fun save(context: Context, key: String, user: String, password: String?) {
        val edit = prefs(context).edit().putString("os_api_key", key.trim()).putString("os_user", user.trim())
        if (password != null) edit.putString("os_pass", if (password.isBlank()) "" else SecretStore().encrypt(password))
        edit.apply()
        token = null
    }

    private fun password(context: Context): String? =
        prefs(context).getString("os_pass", null)?.takeIf { it.isNotBlank() }
            ?.let { runCatching { SecretStore().decrypt(it) }.getOrNull() }

    private fun request(context: Context, url: String): Request.Builder =
        Request.Builder().url(url)
            .header("Api-Key", apiKey(context))
            .header("User-Agent", "AVIO v" + BuildConfig.VERSION_NAME)
            .header("Accept", "application/json")

    /** Logs in once per app start when the user stored an account. */
    private fun login(context: Context): String? {
        token?.let { return it }
        val user = user(context).ifBlank { return null }
        val pass = password(context) ?: return null
        val body = JSONObject().put("username", user).put("password", pass).toString().toRequestBody(json)
        return runCatching {
            http.newCall(request(context, "$BASE/login").post(body).build()).execute().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) { AppLog.w("OpenSubtitles", "Login HTTP ${response.code}"); return null }
                val o = JSONObject(text)
                tokenBase = o.optString("base_url").takeIf { it.isNotBlank() }
                o.optString("token").takeIf { it.isNotBlank() }?.also { token = it }
            }
        }.getOrNull()
    }

    /**
     * Searches by TMDB id (series id plus season/episode for episodes) or,
     * without id, by title. [languages] like "de,en".
     */
    suspend fun search(
        context: Context, title: String, tmdbId: String?, season: Int?, episode: Int?, languages: String
    ): Result<List<OnlineSubtitle>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = okhttp3.HttpUrl.Builder().scheme("https").host("api.opensubtitles.com")
                .addPathSegments("api/v1/subtitles").apply {
                    val isEpisode = season != null && episode != null
                    if (tmdbId != null) addQueryParameter(if (isEpisode) "parent_tmdb_id" else "tmdb_id", tmdbId)
                    else addQueryParameter("query", cleanTitle(title))
                    if (isEpisode) {
                        addQueryParameter("episode_number", episode.toString())
                        addQueryParameter("season_number", season.toString())
                    }
                    addQueryParameter("languages", languages)
                    addQueryParameter("order_by", "download_count")
                }.build()
            http.newCall(request(context, url.toString()).get().build()).execute().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val data = JSONObject(text).optJSONArray("data") ?: return@use emptyList()
                buildList {
                    for (i in 0 until data.length()) {
                        val a = data.getJSONObject(i).optJSONObject("attributes") ?: continue
                        val file = a.optJSONArray("files")?.optJSONObject(0) ?: continue
                        add(OnlineSubtitle(
                            fileId = file.optLong("file_id"),
                            language = a.optString("language"),
                            release = a.optString("release").ifBlank { file.optString("file_name") },
                            downloads = a.optInt("download_count"),
                            hearingImpaired = a.optBoolean("hearing_impaired"),
                            machineTranslated = a.optBoolean("machine_translated") || a.optBoolean("ai_translated")
                        ))
                    }
                }.filter { it.fileId > 0 }
            }
        }.onFailure { AppLog.e("OpenSubtitles", "Suche fehlgeschlagen", it) }
    }

    /** Downloads the file as SRT into the cache; returns the file. */
    suspend fun download(context: Context, subtitle: OnlineSubtitle): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
            val target = File(dir, "os_${subtitle.fileId}.srt")
            if (target.length() > 0) return@runCatching target
            val auth = login(context)
            val base = tokenBase?.let { "https://$it/api/v1" } ?: BASE
            val body = JSONObject().put("file_id", subtitle.fileId).put("sub_format", "srt").toString().toRequestBody(json)
            val link = http.newCall(request(context, "$base/download").post(body)
                .apply { if (auth != null) header("Authorization", "Bearer $auth") }.build()).execute().use { response ->
                val text = response.body.string()
                if (response.code == 406) error("LIMIT")
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val o = JSONObject(text)
                AppLog.i("OpenSubtitles", "Download, verbleibend: ${o.optInt("remaining")}")
                o.getString("link")
            }
            http.newCall(Request.Builder().url(link).header("User-Agent", "AVIO v" + BuildConfig.VERSION_NAME).build())
                .execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    target.writeBytes(response.body.bytes())
                }
            target
        }.onFailure { AppLog.e("OpenSubtitles", "Download fehlgeschlagen", it) }
    }

    /** Title without "DE | ", year, quality tags and the like. */
    private fun cleanTitle(title: String): String =
        title.replace(Regex("^\\s*[\\[(]?[A-Za-z]{2,3}[\\])|:-]\\s*"), "")
            .replace(Regex("\\b(4K|UHD|FHD|HD|SD|HEVC|H\\.?26[45]|1080p|720p|2160p)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[\\[(]\\d{4}[\\])]"), "")
            .trim()

    /** Languages offered in the settings (OpenSubtitles codes and native names). */
    val languageChoices = listOf(
        "de" to "Deutsch", "en" to "English", "tr" to "Türkçe", "ar" to "العربية", "fr" to "Français",
        "es" to "Español", "it" to "Italiano", "nl" to "Nederlands", "pl" to "Polski", "pt-pt" to "Português",
        "pt-br" to "Português (BR)", "ru" to "Русский", "el" to "Ελληνικά", "ro" to "Română", "hr" to "Hrvatski",
        "sr" to "Srpski", "bs" to "Bosanski", "sq" to "Shqip", "ku" to "Kurdî", "fa" to "فارسی"
    )

    /** Languages chosen in the settings; empty = automatic. */
    fun chosenLanguages(context: Context): List<String> =
        (prefs(context).getString("os_langs", "") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun setChosenLanguages(context: Context, codes: List<String>) {
        prefs(context).edit().putString("os_langs", codes.joinToString(",")).apply()
    }

    /** Languages to search: the chosen ones, else app language and English. */
    fun languages(context: Context): String =
        chosenLanguages(context).ifEmpty { listOf(AppLanguage.code(), "en").distinct() }.joinToString(",")
}
