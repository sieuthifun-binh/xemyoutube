package vn.canhan.xemtrenxe

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

data class CityOption(
    val name: String,
    val lat: Double,
    val lon: Double
)

object Settings {
    private const val PREF_NAME = "xemtrenxe_settings"
    private const val KEY_MAX_HEIGHT = "max_video_height"
    private const val KEY_AUTO_NEXT = "auto_play_next"
    private const val KEY_HUD_VISIBLE = "show_player_hud"
    private const val KEY_USE_GPS = "use_gps_weather"
    private const val KEY_CITY_INDEX = "fallback_city_index"

    val cities: List<CityOption> = listOf(
        CityOption("Hải Phòng", 20.8449, 106.6881),
        CityOption("Hà Nội", 21.0285, 105.8542),
        CityOption("TP. Hồ Chí Minh", 10.8231, 106.6297),
        CityOption("Đà Nẵng", 16.0544, 108.2022),
        CityOption("Hạ Long", 20.9599, 107.0425),
        CityOption("Nha Trang", 12.2388, 109.1967),
        CityOption("Huế", 16.4637, 107.5909),
        CityOption("Cần Thơ", 10.0452, 105.7469),
        CityOption("Vũng Tàu", 10.3460, 107.0843),
        CityOption("Đà Lạt", 11.9404, 108.4583),
        CityOption("Vinh", 18.6796, 105.6813),
        CityOption("Phú Quốc", 10.2899, 103.9840)
    )

    val qualityOptions: List<Pair<Int, String>> = listOf(
        0 to "Tự động (khuyến nghị)",
        1080 to "1080p Full HD",
        720 to "720p HD",
        480 to "480p SD",
        360 to "360p Tiết kiệm 4G"
    )

    private lateinit var prefs: SharedPreferences

    /** 0 = Tự động (tối đa 1080p), hoặc 360 / 480 / 720 / 1080 */
    val maxVideoHeight = MutableStateFlow(0)
    val autoPlayNext = MutableStateFlow(true)
    val showPlayerHud = MutableStateFlow(true)
    val useGpsWeather = MutableStateFlow(true)
    val fallbackCityIndex = MutableStateFlow(0)

    fun load(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        maxVideoHeight.value = prefs.getInt(KEY_MAX_HEIGHT, 0)
        autoPlayNext.value = prefs.getBoolean(KEY_AUTO_NEXT, true)
        showPlayerHud.value = prefs.getBoolean(KEY_HUD_VISIBLE, true)
        useGpsWeather.value = prefs.getBoolean(KEY_USE_GPS, true)
        fallbackCityIndex.value = prefs.getInt(KEY_CITY_INDEX, 0).coerceIn(0, cities.lastIndex)
    }

    fun setMaxVideoHeight(height: Int) {
        maxVideoHeight.value = height
        if (::prefs.isInitialized) prefs.edit().putInt(KEY_MAX_HEIGHT, height).apply()
    }

    fun setAutoPlayNext(enabled: Boolean) {
        autoPlayNext.value = enabled
        if (::prefs.isInitialized) prefs.edit().putBoolean(KEY_AUTO_NEXT, enabled).apply()
    }

    fun setShowPlayerHud(visible: Boolean) {
        showPlayerHud.value = visible
        if (::prefs.isInitialized) prefs.edit().putBoolean(KEY_HUD_VISIBLE, visible).apply()
    }

    fun setUseGpsWeather(enabled: Boolean) {
        useGpsWeather.value = enabled
        if (::prefs.isInitialized) prefs.edit().putBoolean(KEY_USE_GPS, enabled).apply()
    }

    fun setFallbackCityIndex(index: Int) {
        val safe = index.coerceIn(0, cities.lastIndex)
        fallbackCityIndex.value = safe
        if (::prefs.isInitialized) prefs.edit().putInt(KEY_CITY_INDEX, safe).apply()
    }

    fun currentFallbackCity(): CityOption = cities[fallbackCityIndex.value.coerceIn(0, cities.lastIndex)]

    fun qualityBadge(height: Int = maxVideoHeight.value): String =
        if (height <= 0) "Auto" else "${height}p"
}
