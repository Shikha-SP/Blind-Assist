package io.github.shikhasp.netra.feature.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherReportTest {

    @Test
    fun `describes the weather and suggests an umbrella when rain is likely`() {
        val text = WeatherReport.describe(
            Weather(temperature = 18.4, feelsLike = 17.9, code = 2, todayMax = 22.1, todayMin = 10.6, rainChance = 70),
            place = "Kathmandu"
        )
        assertEquals(
            "It's 18 degrees and partly cloudy in Kathmandu. Today, up to 22 and down to 11 degrees. " +
                "There's a 70 percent chance of rain, so take an umbrella.",
            text
        )
    }

    @Test
    fun `mentions when it feels very different, and when it is raining now`() {
        val text = WeatherReport.describe(
            Weather(temperature = 6.0, feelsLike = 2.0, code = 63, todayMax = null, todayMin = null, rainChance = null),
            place = null
        )
        assertTrue(text, text.startsWith("It's 6 degrees and raining, but it feels like 2."))
        assertTrue(text, text.contains("umbrella"))
        assertTrue(text, text.contains("cold"))
    }

    // ── Later, tonight, tomorrow ─────────────────────────────────────────────

    @Test
    fun `works out the time a question is about`() {
        assertEquals(WeatherWindow("Later today", 15, 24), WeatherTime.parse("how will the weather be later in the day", nowHour = 14))
        assertEquals("This evening", WeatherTime.parse("will it rain this evening", nowHour = 9)?.label)
        assertEquals(WeatherWindow("Tomorrow", 24, 48), WeatherTime.parse("what's the weather tomorrow", nowHour = 9))
        assertEquals(WeatherWindow("In the next 3 hours", 10, 13), WeatherTime.parse("weather in 3 hours", nowHour = 9))
        // Asked in the afternoon, "morning" can only mean tomorrow's.
        assertEquals("Tomorrow morning", WeatherTime.parse("will it be cold in the morning", nowHour = 15)?.label)
        assertEquals(null, WeatherTime.parse("what's the weather like", nowHour = 9))
    }

    @Test
    fun `describes the hours asked about, rain first`() {
        val hours = (0 until 48).map { i ->
            HourForecast(index = i, temperature = if (i in 17..20) 14.0 else 20.0, rainChance = if (i == 19) 80 else 10, code = if (i == 19) 61 else 3)
        }
        val weather = Weather(20.0, null, 3, 22.0, 12.0, 80, currentHour = 9, hourly = hours)
        val text = WeatherReport.describe(weather, place = null, window = WeatherWindow("This evening", 17, 21))
        assertEquals("This evening, raining, around 14 degrees. Take an umbrella, and watch for puddles and slippery paths.", text)
    }

    @Test
    fun `tomorrow as a whole uses the daily forecast`() {
        val weather = Weather(20.0, null, 3, 22.0, 12.0, 10, tomorrow = DayForecast(max = 24.4, min = 11.2, rainChance = 5, code = 0))
        assertEquals(
            "Tomorrow, clear, up to 24 and down to 11 degrees. Rain is unlikely.",
            WeatherReport.describe(weather, place = null, window = WeatherWindow("Tomorrow", 24, 48))
        )
    }

    @Test
    fun `tells advice questions from plain forecast questions`() {
        assertTrue(WeatherReport.wantsAdvice("can you give me tips for the weather today"))
        assertTrue(WeatherReport.wantsAdvice("what should I wear today"))
        assertEquals(false, WeatherReport.wantsAdvice("will it rain later"))
    }
}
