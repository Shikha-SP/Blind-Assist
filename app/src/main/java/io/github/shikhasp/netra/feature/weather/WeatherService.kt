package io.github.shikhasp.netra.feature.weather

import android.util.Log
import io.github.shikhasp.netra.core.geo.LatLon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=1",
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
            fun firstDouble(key: String) = daily?.optJSONArray(key)?.takeIf { it.length() > 0 }?.optDouble(0)?.takeUnless { it.isNaN() }
            Weather(
                temperature = current.getDouble("temperature_2m"),
                feelsLike = current.optDouble("apparent_temperature").takeUnless { it.isNaN() },
                code = current.optInt("weather_code", -1),
                todayMax = firstDouble("temperature_2m_max"),
                todayMin = firstDouble("temperature_2m_min"),
                rainChance = firstDouble("precipitation_probability_max")?.toInt(),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Weather request failed: ${e.message}")
            null
        } finally {
            connection.disconnect()
        }
    }
}
