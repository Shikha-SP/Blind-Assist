package io.github.shikhasp.netra.feature.weather

import kotlin.math.roundToInt

/** Current conditions and today's forecast, as Open-Meteo returns them. */
data class Weather(
    val temperature: Double,
    val feelsLike: Double?,
    /** WMO weather code. */
    val code: Int,
    val todayMax: Double?,
    val todayMin: Double?,
    /** Highest chance of rain today, percent. */
    val rainChance: Int?,
)

/** What Netra says about the weather. Pure Kotlin so it can be unit-tested. */
object WeatherReport {

    fun describe(weather: Weather, place: String?): String = buildString {
        append("It's ").append(weather.temperature.roundToInt()).append(" degrees")
        append(" and ").append(conditions(weather.code))
        place?.let { append(" in ").append(it) }
        val feels = weather.feelsLike?.roundToInt()
        if (feels != null && kotlin.math.abs(feels - weather.temperature.roundToInt()) >= FEELS_DIFFERENT) {
            append(", but it feels like ").append(feels)
        }
        append('.')
        if (weather.todayMax != null && weather.todayMin != null) {
            append(" Today, up to ").append(weather.todayMax.roundToInt())
            append(" and down to ").append(weather.todayMin.roundToInt()).append(" degrees.")
        }
        val rain = weather.rainChance
        when {
            isRaining(weather.code) -> append(" Take an umbrella, and watch for puddles and slippery paths.")
            rain != null && rain >= UMBRELLA -> append(" There's a ").append(rain).append(" percent chance of rain, so take an umbrella.")
            rain != null && rain >= MAYBE_RAIN -> append(" There's a ").append(rain).append(" percent chance of rain.")
        }
        if (weather.temperature <= COLD) append(" It's cold, so wrap up warm.")
    }

    /** WMO code in words: https://open-meteo.com/en/docs (weather_code). */
    fun conditions(code: Int): String = when (code) {
        0 -> "clear"
        1 -> "mostly clear"
        2 -> "partly cloudy"
        3 -> "cloudy"
        45, 48 -> "foggy"
        51, 53, 55, 56, 57 -> "drizzling"
        61, 63, 66 -> "raining"
        65, 67 -> "raining heavily"
        71, 73, 75, 77 -> "snowing"
        80, 81 -> "showery"
        82 -> "pouring with rain"
        85, 86 -> "snowing"
        95, 96, 99 -> "stormy, with thunder"
        else -> "changeable"
    }

    private fun isRaining(code: Int) = code in 51..67 || code in 80..82 || code in 95..99

    private const val FEELS_DIFFERENT = 3
    private const val UMBRELLA = 50
    private const val MAYBE_RAIN = 25
    private const val COLD = 8.0
}
