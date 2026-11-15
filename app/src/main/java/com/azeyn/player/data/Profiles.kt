package com.azeyn.player.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A user of the app with own favourites, history and recent channels. */
data class Profile(
    val id: String,
    val name: String,
    /** Index into [Profiles.colors]. */
    val color: Int = 0,
    /** Own picture (file in the app's storage), else a coloured circle with the initial. */
    val picture: String? = null,
    /** Kids profile: the parental PIN is always asked, leaving the profile too. */
    val kids: Boolean = false,
    /** Ready-made picture (index into [Profiles.avatars]), -1 = none. */
    val avatar: Int = -1
)

/**
 * Profiles: everyone gets their own favourites, "Weiterschauen" and recent
 * channels; playlists and settings are shared. A kids profile always asks for
 * the parental PIN.
 */
object Profiles {
    private const val PREFS = "azeyn_profiles"
    const val DEFAULT_ID = "default"
    val colors = listOf(0xFF00C8F0, 0xFFFF2D55, 0xFF39D353, 0xFFFF8A00, 0xFFB15CFF, 0xFFFFD60A)

    /** Twelve ready-made profile pictures on coloured backgrounds. */
    val avatars = listOf(
        com.azeyn.player.R.drawable.avatar_01, com.azeyn.player.R.drawable.avatar_02, com.azeyn.player.R.drawable.avatar_03,
        com.azeyn.player.R.drawable.avatar_04, com.azeyn.player.R.drawable.avatar_05, com.azeyn.player.R.drawable.avatar_06,
        com.azeyn.player.R.drawable.avatar_07, com.azeyn.player.R.drawable.avatar_08, com.azeyn.player.R.drawable.avatar_09,
        com.azeyn.player.R.drawable.avatar_10, com.azeyn.player.R.drawable.avatar_11, com.azeyn.player.R.drawable.avatar_12
    )

    val items = mutableStateListOf<Profile>()
    var current by mutableStateOf(Profile(DEFAULT_ID, "Profil 1"))
        private set
    private var appContext: Context? = null

    fun load(context: Context) {
        appContext = context.applicationContext
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        items.clear()
        runCatching {
            val array = JSONArray(p.getString("list", "[]"))
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                items.add(Profile(o.getString("id"), o.getString("name"), o.optInt("color"),
                    o.optString("picture").ifBlank { null }?.takeIf { File(it).exists() }, o.optBoolean("kids"), o.optInt("avatar", -1)))
            }
        }
        if (items.none { it.id == DEFAULT_ID }) items.add(0, Profile(DEFAULT_ID, "Profil 1", avatar = 0))
        current = items.firstOrNull { it.id == p.getString("current", DEFAULT_ID) } ?: items.first()
    }

    private fun save() {
        val array = JSONArray()
        items.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)
                .put("picture", it.picture ?: "").put("kids", it.kids).put("avatar", it.avatar))
        }
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString("list", array.toString())?.putString("current", current.id)?.apply()
    }

    /** Storage suffix for per-profile data; the first profile keeps the old names. */
    fun suffix(): String = if (current.id == DEFAULT_ID) "" else "_" + current.id

    fun select(profile: Profile) {
        current = profile
        if (profile.kids) ParentalControl.lockNow()
        save()
    }

    fun add(name: String, color: Int, kids: Boolean, avatar: Int = -1): Profile {
        val profile = Profile("p" + System.currentTimeMillis(), name.trim().ifBlank { "Profil ${items.size + 1}" }, color, null, kids, avatar)
        items.add(profile)
        save()
        return profile
    }

    fun update(profile: Profile) {
        val i = items.indexOfFirst { it.id == profile.id }
        if (i >= 0) items[i] = profile
        if (current.id == profile.id) current = profile
        save()
    }

    /** Copies a picture chosen in the file manager and uses it for [profile]. */
    fun setPicture(context: Context, profile: Profile, uri: Uri): Boolean = runCatching {
        val dir = File(context.filesDir, "profiles").apply { mkdirs() }
        val target = File(dir, profile.id + "_" + System.currentTimeMillis() + ".img")
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        profile.picture?.let { File(it).delete() }
        update(profile.copy(picture = target.absolutePath))
    }.isSuccess

    fun remove(profile: Profile) {
        if (profile.id == DEFAULT_ID) return
        profile.picture?.let { File(it).delete() }
        items.removeAll { it.id == profile.id }
        if (current.id == profile.id) current = items.first()
        save()
    }
}
