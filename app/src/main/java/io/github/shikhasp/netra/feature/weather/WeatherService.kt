package io.github.shikhasp.netra.feature.weather

import android.util.Log
import io.github.shikhasp.netra.core.geo.LatLon
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Weather from Open-Meteo: free, no API key, and it covers Nepal. Returns
 * null on any failure, and the caller says it couldn't get the weather.
 */
object WeatherService {

    private const val TAG = "WeatherService"

    suspend fun fetch(at: LatLon): Weather? = withContext(Dispatchers.IO) {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=${at.lat}&longitude=${at.lon}" +
                "&current=temperature_2m,apparent_temperature,weather_code" +
                "&hourly=temperature_2m,precipitation_probability,weather_code" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=2"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Netra/1.0 (io.github.shikhasp.netra)")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Open-Meteo HTTP ${connection.responseCode}")
                return@withContext null
            }
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val current = json.getJSONObject("current")
            val daily = json.optJSONObject("daily")
            fun dailyDouble(key: String, day: Int) = daily?.optJSONArray(key)?.takeIf { it.length() > day }?.optDouble(day)?.takeUnless { it.isNaN() }

            // Times are local ("2026-11-25T14:15") because of timezone=auto, and
            // the hourly list starts at midnight today, so position = hour index.
            val hourly = json.optJSONObject("hourly")
            val temps = hourly?.optJSONArray("temperature_2m")
            val rain = hourly?.optJSONArray("precipitation_probability")
            val codes = hourly?.optJSONArray("weather_code")
            val hours = if (temps == null) {
                emptyList()
            } else {
                (0 until temps.length()).mapNotNull { i ->
                    val temp = temps.optDouble(i).takeUnless { it.isNaN() } ?: return@mapNotNull null
                    HourForecast(
                        index = i,
                        temperature = temp,
                        rainChance = rain?.optDouble(i)?.takeUnless { it.isNaN() }?.toInt(),
                        code = codes?.optInt(i, -1) ?: -1
                    )
                }
            }
            val tomorrow = dailyDouble("temperature_2m_max", 1)?.let { max ->
                DayForecast(
                    max = max,
                    min = dailyDouble("temperature_2m_min", 1) ?: max,
                    rainChance = dailyDouble("precipitation_probability_max", 1)?.toInt(),
                    code = daily?.optJSONArray("weather_code")?.optInt(1, -1) ?: -1
                )
            }
            Weather(
                temperature = current.getDouble("temperature_2m"),
                feelsLike = current.optDouble("apparent_temperature").takeUnless { it.isNaN() },
                code = current.optInt("weather_code", -1),
                todayMax = dailyDouble("temperature_2m_max", 0),
                todayMin = dailyDouble("temperature_2m_min", 0),
                rainChance = dailyDouble("precipitation_probability_max", 0)?.toInt(),
                currentHour = current.optString("time").substringAfter('T', "").substringBefore(':').toIntOrNull(),
                hourly = hours,
                tomorrow = tomorrow
            )
        } catch (e: Exception) {
            Log.w(TAG, "Weather request failed: ${e.message}")
            null
        } finally {
            connection.disconnect()
        }
    }
}
