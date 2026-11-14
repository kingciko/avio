package com.azeyn.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Parental PIN: movies/series from a certain age rating (FSK) and locked
 * groups only play after entering the PIN. After a correct PIN everything is
 * unlocked for a few minutes, so zapping does not ask again and again.
 */
object ParentalControl {
    private const val PREFS = "azeyn_parental"
    private const val UNLOCK_MS = 10 * 60_000L

    /** Age limits to choose from; 0 = no age check. */
    val limits = listOf(0, 12, 16, 18)

    var hasPin by mutableStateOf(false)
        private set
    var ageLimit by mutableStateOf(16)
        private set
    private var unlockedUntil = 0L
    private var appContext: Context? = null

    fun load(context: Context) {
        appContext = context.applicationContext
        val p = prefs()
        hasPin = p.getString("pin", null) != null
        ageLimit = p.getInt("age_limit", 16)
    }

    private fun prefs() = appContext!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("avio:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun setPin(pin: String) {
        prefs().edit().putString("pin", hash(pin)).apply()
        hasPin = true
    }

    fun removePin() {
        prefs().edit().remove("pin").apply()
        hasPin = false
    }

    fun changeAgeLimit(limit: Int) {
        ageLimit = limit
        prefs().edit().putInt("age_limit", limit).apply()
    }

    fun check(pin: String): Boolean {
        val ok = prefs().getString("pin", null) == hash(pin)
        if (ok) unlockedUntil = System.currentTimeMillis() + UNLOCK_MS
        return ok
    }

    fun unlocked(): Boolean = !hasPin || System.currentTimeMillis() < unlockedUntil

    fun lockNow() { unlockedUntil = 0L }

    /**
     * Why a movie/series needs the PIN (locked group or age rating at or above
     * the limit), or null when it may play. Unknown ratings are not blocked.
     */
    suspend fun reason(catalog: VodCatalog, item: VodItem, meta: VodMeta?): String? {
        if (!hasPin || unlocked()) return null
        val section = if (catalog.kind == VodKind.SERIES) ContentFilter.SERIES else ContentFilter.MOVIES
        if (ContentFilter.isLocked(catalog.playlist.id, section, item.groupId)) return "Diese Kategorie ist gesperrt."
        if (ageLimit <= 0) return null
        val age = runCatching {
            TmdbClient.ageRating(meta?.tmdbId, item.name, meta?.year, catalog.kind == VodKind.SERIES)
        }.getOrNull() ?: return null
        return if (age >= ageLimit) "Freigegeben ab $age Jahren." else null
    }

    fun channelReason(playlistId: String, groupId: String?): String? =
        if (hasPin && !unlocked() && ContentFilter.isLocked(playlistId, ContentFilter.LIVE, groupId)) "Dieser Sender ist gesperrt." else null
}

/** The PIN question shown on top of everything (see PinPromptHost). */
object PinPrompt {
    class Request(val message: String, val onResult: (Boolean) -> Unit)

    var request by mutableStateOf<Request?>(null)
        private set

    /** Runs [onSuccess] at once when no PIN is needed, otherwise after the right PIN. */
    fun ask(message: String?, onSuccess: () -> Unit) {
        if (message == null || ParentalControl.unlocked()) { onSuccess(); return }
        request = Request(message) { ok -> if (ok) onSuccess() }
    }

    suspend fun askSuspend(message: String): Boolean {
        if (ParentalControl.unlocked()) return true
        return suspendCancellableCoroutine { cont ->
            request = Request(message) { ok -> if (cont.isActive) cont.resume(ok) }
            cont.invokeOnCancellation { request = null }
        }
    }

    fun finish(ok: Boolean) {
        val r = request ?: return
        request = null
        r.onResult(ok)
    }
}
