package vn.canhan.xemtrenxe

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class WeatherInfo(
    val tempC: Int,
    val feelsLikeC: Int,
    val windKmh: Int,
    val weatherCode: Int,
    val isDay: Boolean,
    val locationName: String,
    val fromGps: Boolean,
    val updatedAtMs: Long
) {
    val icon: String
        get() = when (weatherCode) {
            0 -> if (isDay) "☀" else "🌙"
            1, 2 -> if (isDay) "⛅" else "☁"
            3 -> "☁"
            45, 48 -> "🌫"
            51, 53, 55, 56, 57, 61, 80 -> "🌦"
            63, 65, 66, 67, 81, 82 -> "🌧"
            71, 73, 75, 77, 85, 86 -> "❄"
            95, 96, 99 -> "⛈"
            else -> "☁"
        }

    val description: String
        get() = when (weatherCode) {
            0 -> if (isDay) "Trời nắng" else "Trời quang"
            1 -> "Quang mây"
            2 -> "Ít mây"
            3 -> "Nhiều mây"
            45, 48 -> "Sương mù"
            51, 53, 55 -> "Mưa phùn"
            56, 57 -> "Mưa lạnh"
            61, 80 -> "Mưa nhẹ"
            63, 81 -> "Mưa vừa"
            65, 82 -> "Mưa to"
            66, 67 -> "Mưa băng"
            71, 73, 75, 77, 85, 86 -> "Có tuyết"
            95 -> "Mưa dông"
            96, 99 -> "Dông lốc"
            else -> "Nhiều mây"
        }

    val compactText: String
        get() = "$icon ${tempC}°C · $description"

    val fullText: String
        get() = "$icon ${tempC}°C · $description · $locationName"
}

object WeatherService {
    private const val PREF_NAME = "xemtrenxe_weather_cache"
    private const val REFRESH_INTERVAL_MS = 15 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private lateinit var prefs: SharedPreferences

    val state = MutableStateFlow<WeatherInfo?>(null)
    val loading = MutableStateFlow(false)

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            state.value = readCache()
        }
        refresh(context.applicationContext, force = false)
    }

    fun refresh(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        if (!::prefs.isInitialized) {
            prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            state.value = readCache()
        }
        val current = state.value
        val now = System.currentTimeMillis()
        if (!force && current != null && (now - current.updatedAtMs) < REFRESH_INTERVAL_MS) {
            return
        }
        if (loading.value) return
        loading.value = true

        scope.launch {
            try {
                val (lat, lon, label, fromGps) = resolveCoordinates(appCtx)
                val info = fetchOpenMeteo(lat, lon, label, fromGps)
                if (info != null) {
                    state.value = info
                    writeCache(info)
                    CarWidgetProvider.updateAll(appCtx)
                }
            } finally {
                loading.value = false
            }
        }
    }

    private data class CoordResult(
        val lat: Double,
        val lon: Double,
        val label: String,
        val fromGps: Boolean
    )

    @SuppressLint("MissingPermission")
    private fun resolveCoordinates(context: Context): CoordResult {
        if (Settings.useGpsWeather.value && hasLocationPermission(context)) {
            val loc = getBestLastKnownLocation(context)
            if (loc != null) {
                val label = resolveCityName(context, loc.latitude, loc.longitude)
                    ?: nearestCityName(loc.latitude, loc.longitude)
                return CoordResult(loc.latitude, loc.longitude, label, true)
            }
        }
        val city = Settings.currentFallbackCity()
        return CoordResult(city.lat, city.lon, city.name, false)
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(context: Context): Location? {
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val l = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || l.time > best.time) best = l
        }
        return best
    }

    @Suppress("DEPRECATION")
    private fun resolveCityName(context: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val list = Geocoder(context, Locale("vi", "VN")).getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull() ?: return@runCatching null
            addr.adminArea?.takeIf { it.isNotBlank() }
                ?: addr.locality?.takeIf { it.isNotBlank() }
                ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun nearestCityName(lat: Double, lon: Double): String {
        val nearest = Settings.cities.minByOrNull { c ->
            val dLat = c.lat - lat
            val dLon = c.lon - lon
            dLat * dLat + dLon * dLon
        }
        return nearest?.name ?: "GPS"
    }

    private fun fetchOpenMeteo(lat: Double, lon: Double, label: String, fromGps: Boolean): WeatherInfo? {
        val url = String.format(
            Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,is_day&timezone=auto",
            lat,
            lon
        )
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "XemTrenXe/1.1")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val cur = JSONObject(body).getJSONObject("current")
                WeatherInfo(
                    tempC = cur.getDouble("temperature_2m").roundToInt(),
                    feelsLikeC = cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")).roundToInt(),
                    windKmh = cur.optDouble("wind_speed_10m", 0.0).roundToInt(),
                    weatherCode = cur.optInt("weather_code", 0),
                    isDay = cur.optInt("is_day", 1) == 1,
                    locationName = label,
                    fromGps = fromGps,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
        }.getOrNull()
    }

    private fun readCache(): WeatherInfo? {
        val raw = prefs.getString("last_weather", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            WeatherInfo(
                tempC = o.getInt("tempC"),
                feelsLikeC = o.optInt("feelsLikeC", o.getInt("tempC")),
                windKmh = o.optInt("windKmh", 0),
                weatherCode = o.optInt("weatherCode", 0),
                isDay = o.optBoolean("isDay", true),
                locationName = o.optString("locationName", Settings.currentFallbackCity().name),
                fromGps = o.optBoolean("fromGps", false),
                updatedAtMs = o.optLong("updatedAtMs", 0L)
            )
        }.getOrNull()
    }

    private fun writeCache(info: WeatherInfo) {
        val o = JSONObject()
            .put("tempC", info.tempC)
            .put("feelsLikeC", info.feelsLikeC)
            .put("windKmh", info.windKmh)
            .put("weatherCode", info.weatherCode)
            .put("isDay", info.isDay)
            .put("locationName", info.locationName)
            .put("fromGps", info.fromGps)
            .put("updatedAtMs", info.updatedAtMs)
        prefs.edit().putString("last_weather", o.toString()).apply()
    }
}
