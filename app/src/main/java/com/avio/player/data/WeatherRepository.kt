package com.avio.player.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double)

data class WeatherNow(val temperature: Double, val code: Int, val isDay: Boolean = true) {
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
 * Weather for the top bar from Open-Meteo (no key, Celsius). Uses the device
 * location when that permission is granted and the user has not pinned a city;
 * otherwise the city from Einstellungen. Refreshed at most every 20 minutes.
 * A failed refresh keeps the last reading.
 */
object WeatherRepository {
    private const val PREFS = "azeyn_settings"
    private const val CACHE_MS = 20L * 60L * 1000L
    private const val KEY_DEVICE = "weather_device"
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile private var cached: Pair<Long, WeatherNow>? = null

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** True when a granted location should win over a saved city. Default on. */
    fun prefersDevice(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DEVICE, true)

    fun setPreferDevice(context: Context, prefer: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DEVICE, prefer).apply()
        cached = null
    }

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
        editor.putBoolean(KEY_DEVICE, false)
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
        cached?.let { (time, value) -> if (System.currentTimeMillis() - time < CACHE_MS) return value }
        val place = resolvePlace(context) ?: return cached?.second
        val fresh = withContext(Dispatchers.IO) {
            runCatching {
                val url = HttpUrl.Builder().scheme("https").host("api.open-meteo.com")
                    .addPathSegments("v1/forecast")
                    .addQueryParameter("latitude", place.latitude.toString())
                    .addQueryParameter("longitude", place.longitude.toString())
                    .addQueryParameter("current", "temperature_2m,weather_code,is_day")
                    .addQueryParameter("temperature_unit", "celsius")
                    .build()
                http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val current = JSONObject(response.body.string()).getJSONObject("current")
                    WeatherNow(current.getDouble("temperature_2m"), current.optInt("weather_code"), current.optInt("is_day", 1) == 1)
                }
            }.getOrNull()
        }
        if (fresh != null) cached = System.currentTimeMillis() to fresh
        return fresh ?: cached?.second
    }

    /** Device fix when allowed, otherwise the city saved in Einstellungen. */
    private suspend fun resolvePlace(context: Context): WeatherPlace? {
        if (prefersDevice(context)) devicePlace(context)?.let { return it }
        return place(context)
    }

    private suspend fun devicePlace(context: Context): WeatherPlace? {
        if (!hasLocationPermission(context)) return null
        val location = lastLocation(context)?.takeIf { System.currentTimeMillis() - it.time < 60L * 60L * 1000L }
            ?: requestLocation(context)
            ?: return null
        return WeatherPlace("", round2(location.latitude), round2(location.longitude))
    }

    private fun lastLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return providers(manager).mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    private suspend fun requestLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val provider = providers(manager).firstOrNull() ?: return null
        return withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                            if (cont.isActive) cont.resume(location)
                        }
                    }.onFailure { if (cont.isActive) cont.resume(null) }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            runCatching { manager.removeUpdates(this) }
                            if (cont.isActive) cont.resume(location)
                        }
                    }
                    cont.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
                    runCatching {
                        @Suppress("DEPRECATION")
                        manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    }.onFailure { if (cont.isActive) cont.resume(null) }
                }
            }
        }
    }

    private fun providers(manager: LocationManager): List<String> =
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }

    private fun round2(value: Double) = kotlin.math.round(value * 100.0) / 100.0
}
