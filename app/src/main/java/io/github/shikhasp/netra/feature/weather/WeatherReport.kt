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
    /** The local hour now, 0-23. */
    val currentHour: Int? = null,
    /** Hour by hour from midnight today, for "later" and "tonight". */
    val hourly: List<HourForecast> = emptyList(),
    val tomorrow: DayForecast? = null,
)

/** One hour of the forecast. [index] counts hours from midnight today: 25 is 1 am tomorrow. */
data class HourForecast(val index: Int, val temperature: Double, val rainChance: Int?, val code: Int)

data class DayForecast(val max: Double, val min: Double, val rainChance: Int?, val code: Int)

/** A stretch of time a question asks about, as hour indexes from midnight today. */
data class WeatherWindow(val label: String, val from: Int, val until: Int)

/** Works out what time a weather question is about. Pure Kotlin so it can be unit-tested. */
object WeatherTime {

    /** Null for "now", which is the current conditions. A whole of tomorrow is from 24 until 48. */
    fun parse(question: String, nowHour: Int): WeatherWindow? {
        val q = " " + question.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ") + " "
        fun has(vararg words: String) = words.any { q.contains(" $it ") }
        val tomorrow = has("tomorrow")
        val day = if (tomorrow) 24 else 0
        val inHours = Regex(" in (\\d+|an|one|two|three|four|five|six) hours? ").find(q)?.groupValues?.get(1)
        return when {
            inHours != null -> {
                val n = when (inHours) {
                    "an", "one" -> 1
                    "two" -> 2
                    "three" -> 3
                    "four" -> 4
                    "five" -> 5
                    "six" -> 6
                    else -> inHours.toIntOrNull()?.coerceIn(1, MAX_AHEAD) ?: 1
                }
                WeatherWindow(if (n == 1) "In an hour" else "In the next $n hours", nowHour + 1, nowHour + n + 1)
            }

            has("next few hours", "coming hours", "few hours") -> WeatherWindow("In the next few hours", nowHour + 1, nowHour + 4)

            has("morning") -> if (!tomorrow && nowHour >= MORNING_END) {
                WeatherWindow("Tomorrow morning", 24 + MORNING_START, 24 + MORNING_END)
            } else {
                WeatherWindow(if (tomorrow) "Tomorrow morning" else "This morning", day + maxOf(MORNING_START, if (tomorrow) 0 else nowHour), day + MORNING_END)
            }

            has("afternoon") -> if (!tomorrow && nowHour >= AFTERNOON_END) {
                WeatherWindow("Tomorrow afternoon", 24 + AFTERNOON_START, 24 + AFTERNOON_END)
            } else {
                WeatherWindow(if (tomorrow) "Tomorrow afternoon" else "This afternoon", day + maxOf(AFTERNOON_START, if (tomorrow) 0 else nowHour), day + AFTERNOON_END)
            }

            has("evening") -> WeatherWindow(if (tomorrow) "Tomorrow evening" else "This evening", day + maxOf(EVENING_START, if (tomorrow) 0 else nowHour), day + EVENING_END)

            has("tonight", "night") -> WeatherWindow(if (tomorrow) "Tomorrow night" else "Tonight", day + maxOf(EVENING_END, if (tomorrow) 0 else nowHour), day + 24)

            tomorrow -> WeatherWindow("Tomorrow", 24, 48)

            has("later", "rest of the day", "rest of today", "rest of day") && nowHour < LAST_HOUR ->
                WeatherWindow("Later today", nowHour + 1, 24)

            else -> null
        }?.takeIf { it.until > it.from }
    }

    private const val MAX_AHEAD = 12
    private const val MORNING_START = 6
    private const val MORNING_END = 12
    private const val AFTERNOON_START = 12
    private const val AFTERNOON_END = 17
    private const val EVENING_START = 17
    private const val EVENING_END = 21
    private const val LAST_HOUR = 22
}

/** What Netra says about the weather. Pure Kotlin so it can be unit-tested. */
object WeatherReport {

    /**
     * True when the question wants advice about the weather ("any tips for
     * today?", "what should I wear?"), not just the forecast.
     */
    fun wantsAdvice(question: String): Boolean {
        val words = question.lowercase().split(Regex("[^a-z]+")).toSet()
        return words.any { it in ADVICE_WORDS }
    }

    private val ADVICE_WORDS = setOf(
        "tip", "tips", "advice", "advise", "wear", "wearing", "clothes", "jacket", "coat", "sweater", "should",
        "prepare", "plan", "recommend", "suggest", "suggestions", "safe", "careful", "bring", "carry", "precautions",
    )

    /**
     * The answer for [window] when the question asked about a time ("later",
     * "tonight", "tomorrow"); otherwise the current conditions.
     */
    fun describe(weather: Weather, place: String?, window: WeatherWindow?): String {
        if (window == null) return describe(weather, place)
        val tomorrowWhole = weather.tomorrow
        if (window.from == 24 && window.until == 48 && tomorrowWhole != null) {
            return buildString {
                append("Tomorrow, ").append(conditions(tomorrowWhole.code))
                append(", up to ").append(tomorrowWhole.max.roundToInt())
                append(" and down to ").append(tomorrowWhole.min.roundToInt()).append(" degrees.")
                rainAdvice(tomorrowWhole.rainChance, raining = false)
            }
        }
        val hours = weather.hourly.filter { it.index >= window.from && it.index < window.until }
        if (hours.isEmpty()) return describe(weather, place)
        val low = hours.minOf { it.temperature }.roundToInt()
        val high = hours.maxOf { it.temperature }.roundToInt()
        // The wettest hour decides: "cloudy, then rain" is "rain" for someone on foot.
        val worst = hours.firstOrNull { isRaining(it.code) }?.code
            ?: hours.groupingBy { it.code }.eachCount().maxByOrNull { it.value }!!.key
        val rain = hours.mapNotNull { it.rainChance }.maxOrNull()
        return buildString {
            append(window.label).append(", ").append(conditions(worst))
            if (low == high) {
                append(", around ").append(low).append(" degrees.")
            } else {
                append(", between ").append(low).append(" and ").append(high).append(" degrees.")
            }
            rainAdvice(rain, raining = isRaining(worst))
            if (hours.minOf { it.temperature } <= COLD) append(" It'll be cold, so wrap up warm.")
        }
    }

    private fun StringBuilder.rainAdvice(chance: Int?, raining: Boolean) {
        when {
            raining -> append(" Take an umbrella, and watch for puddles and slippery paths.")
            chance != null && chance >= UMBRELLA -> append(" There's a ").append(chance).append(" percent chance of rain, so take an umbrella.")
            chance != null && chance >= MAYBE_RAIN -> append(" There's a ").append(chance).append(" percent chance of rain.")
            chance != null -> append(" Rain is unlikely.")
        }
    }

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
