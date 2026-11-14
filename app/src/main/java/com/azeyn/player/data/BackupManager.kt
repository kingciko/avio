package com.azeyn.player.data

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup and restore of settings, playlists, media servers, favourites,
 * Jugendschutz, reminders and recent channels in one file. The file holds
 * access data, so it is encrypted with a password (AES-256-GCM, key from
 * PBKDF2), and can be restored on another device.
 */
object BackupManager {
    private const val FORMAT = "avio-backup"
    private val PREF_FILES = listOf(
        "azeyn_settings", "azeyn_groups", "azeyn_parental", "azeyn_reminders", "azeyn_recent_channels", "azeyn_durations"
    )

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(text: String) = Base64.decode(text, Base64.NO_WRAP)

    private fun prefsToJson(context: Context, name: String): JSONObject {
        val json = JSONObject()
        context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
            val typed = when (v) {
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is String -> JSONObject().put("t", "s").put("v", v)
                is Set<*> -> JSONObject().put("t", "S").put("v", JSONArray(v.map { it.toString() }))
                else -> null
            }
            typed?.let { json.put(k, it) }
        }
        return json
    }

    private fun jsonToPrefs(context: Context, name: String, json: JSONObject) {
        val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
        json.keys().forEach { k ->
            val o = json.optJSONObject(k) ?: return@forEach
            when (o.optString("t")) {
                "b" -> edit.putBoolean(k, o.optBoolean("v"))
                "i" -> edit.putInt(k, o.optInt("v"))
                "l" -> edit.putLong(k, o.optLong("v"))
                "f" -> edit.putFloat(k, o.optDouble("v").toFloat())
                "s" -> edit.putString(k, o.optString("v"))
                "S" -> o.optJSONArray("v")?.let { a -> edit.putStringSet(k, (0 until a.length()).map(a::getString).toSet()) }
            }
        }
        edit.apply()
    }

    /** Everything as an encrypted file content. */
    suspend fun create(context: Context, password: String): ByteArray {
        val app = context.applicationContext
        val data = JSONObject()
        data.put("prefs", JSONObject().apply { PREF_FILES.forEach { put(it, prefsToJson(app, it)) } })
        data.put("playlists", JSONArray().apply {
            PlaylistRepository(app).all().forEach { p ->
                put(JSONObject().put("id", p.id).put("name", p.name).put("kind", p.kind).put("endpoint", p.endpoint)
                    .put("username", p.username ?: "").put("secret", p.secret ?: "").put("epgUrl", p.epgUrl ?: ""))
            }
        })
        data.put("servers", MediaServers.export(app))
        data.put("favorites", JSONArray().apply {
            FavoritesRepository(app).all().forEach { f ->
                put(JSONObject().put("key", f.key).put("playlistId", f.playlistId).put("title", f.title)
                    .put("subtitle", f.subtitle ?: "").put("url", f.streamUrl))
            }
        })
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)) }
        val sealed = cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8))
        return JSONObject().put("format", FORMAT).put("version", 1)
            .put("created", System.currentTimeMillis())
            .put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(sealed))
            .toString().toByteArray(Charsets.UTF_8)
    }

    /** Restores a backup; throws with a readable message on a wrong password or file. */
    suspend fun restore(context: Context, bytes: ByteArray, password: String) {
        val app = context.applicationContext
        val outer = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
        if (outer == null || outer.optString("format") != FORMAT) throw IllegalArgumentException("Das ist keine AVIO-Sicherung.")
        val data = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(password, unb64(outer.getString("salt"))), GCMParameterSpec(128, unb64(outer.getString("iv"))))
            }
            JSONObject(String(cipher.doFinal(unb64(outer.getString("data"))), Charsets.UTF_8))
        } catch (e: Exception) {
            throw IllegalArgumentException("Falsches Passwort oder beschädigte Datei.")
        }
        data.optJSONObject("prefs")?.let { prefs -> PREF_FILES.forEach { name -> prefs.optJSONObject(name)?.let { jsonToPrefs(app, name, it) } } }
        val repository = PlaylistRepository(app)
        data.optJSONArray("playlists")?.let { array ->
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                runCatching {
                    repository.save(PlaylistConfig(
                        id = o.getString("id"), name = o.getString("name"), kind = o.getString("kind"), endpoint = o.getString("endpoint"),
                        username = o.optString("username").ifBlank { null }, secret = o.optString("secret").ifBlank { null },
                        epgUrl = o.optString("epgUrl").ifBlank { null }
                    ))
                }.onFailure { AppLog.w("Backup", "Playlist nicht übernommen", it) }
            }
        }
        data.optJSONArray("servers")?.let { MediaServers.import(app, it) }
        val favorites = FavoritesRepository(app)
        data.optJSONArray("favorites")?.let { array ->
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                runCatching {
                    favorites.setFavorite(FavoriteItem(o.getString("key"), o.getString("playlistId"), o.getString("title"),
                        o.optString("subtitle").ifBlank { null }, o.getString("url")), true)
                }
            }
        }
        AppLog.i("Backup", "Sicherung wiederhergestellt")
    }

    fun fileName(): String =
        "AVIO-Sicherung-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date()) + ".avio"
}
