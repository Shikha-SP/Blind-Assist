package io.github.shikhasp.netra.feature.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherReportTest {

    @Test
    fun `describes the weather and suggests an umbrella when rain is likely`() {
        val text = WeatherReport.describe(
            Weather(temperature = 18.4, feelsLike = 17.9, code = 2, todayMax = 22.1, todayMin = 10.6, rainChance = 70),
            place = "Kathmandu",
        )
        assertEquals(
            "It's 18 degrees and partly cloudy in Kathmandu. Today, up to 22 and down to 11 degrees. " +
                "There's a 70 percent chance of rain, so take an umbrella.",
            text,
        )
    }

    @Test
    fun `mentions when it feels very different, and when it is raining now`() {
        val text = WeatherReport.describe(
            Weather(temperature = 6.0, feelsLike = 2.0, code = 63, todayMax = null, todayMin = null, rainChance = null),
            place = null,
        )
        assertTrue(text, text.startsWith("It's 6 degrees and raining, but it feels like 2."))
        assertTrue(text, text.contains("umbrella"))
        assertTrue(text, text.contains("cold"))
    }
}
