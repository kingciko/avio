package com.azeyn.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double)

data class WeatherNow(val temperature: Double, val code: Int) {
    /** Small symbol for the WMO weather code. */
    val symbol: String
        get() = when (code) {
            0 -> "☀️"
            1, 2 -> "🌤️"
            3 -> "☁️"
            45, 48 -> "🌫️"
            in 51..67, in 80..82 -> "🌧️"
            in 71..77, 85, 86 -> "❄️"
            in 95..99 -> "⛈️"
            else -> "🌡️"
        }
}

/**
 * Weather for the top bar from Open-Meteo (no key needed): the place is
 * looked up once in the settings, the current weather is refreshed at most
 * every 30 minutes.
 */
object WeatherRepository {
    private const val PREFS = "azeyn_settings"
    private const val CACHE_MS = 30L * 60L * 1000L
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile private var cached: Pair<Long, WeatherNow>? = null

    fun place(context: Context): WeatherPlace? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = p.getString("weather_name", null) ?: return null
        return WeatherPlace(name, p.getFloat("weather_lat", 0f).toDouble(), p.getFloat("weather_lon", 0f).toDouble())
    }

    fun setPlace(context: Context, place: WeatherPlace?) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (place == null) {
            editor.remove("weather_name").remove("weather_lat").remove("weather_lon")
        } else {
            editor.putString("weather_name", place.name)
                .putFloat("weather_lat", place.latitude.toFloat())
                .putFloat("weather_lon", place.longitude.toFloat())
        }
        editor.apply()
        cached = null
    }

    /** Finds a town by name, e.g. "Hamburg" or "Köln". */
    suspend fun search(query: String): List<WeatherPlace> = withContext(Dispatchers.IO) {
        val url = HttpUrl.Builder().scheme("https").host("geocoding-api.open-meteo.com")
            .addPathSegments("v1/search")
            .addQueryParameter("name", query.trim())
            .addQueryParameter("count", "5")
            .addQueryParameter("language", "de")
            .build()
        http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) return@withContext emptyList()
            val results = JSONObject(response.body.string()).optJSONArray("results") ?: return@withContext emptyList()
            (0 until results.length()).mapNotNull { i ->
                val o = results.optJSONObject(i) ?: return@mapNotNull null
                val label = listOfNotNull(
                    o.optString("name").takeIf(String::isNotBlank),
                    o.optString("admin1").takeIf(String::isNotBlank),
                    o.optString("country").takeIf(String::isNotBlank)
                ).distinct().joinToString(", ")
                WeatherPlace(label, o.optDouble("latitude"), o.optDouble("longitude"))
            }
        }
    }

    suspend fun current(context: Context): WeatherNow? {
        val place = place(context) ?: return null
        cached?.let { (time, value) -> if (System.currentTimeMillis() - time < CACHE_MS) return value }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = HttpUrl.Builder().scheme("https").host("api.open-meteo.com")
                    .addPathSegments("v1/forecast")
                    .addQueryParameter("latitude", place.latitude.toString())
                    .addQueryParameter("longitude", place.longitude.toString())
                    .addQueryParameter("current", "temperature_2m,weather_code")
                    .build()
                http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                    val current = JSONObject(response.body.string()).getJSONObject("current")
                    WeatherNow(current.getDouble("temperature_2m"), current.optInt("weather_code"))
                }
            }.getOrNull()?.also { cached = System.currentTimeMillis() to it }
        }
    }
}
