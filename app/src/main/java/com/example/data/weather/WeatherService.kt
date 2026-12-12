package com.example.data.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class LiveWeatherReport(
    val city: String,
    val temperatureC: Double,
    val apparentTempC: Double,
    val humidityPercent: Int,
    val windKmh: Double,
    val conditionText: String
) {
    fun toSummaryString(): String =
        "$city: ${temperatureC.toInt()}°C ($conditionText), feels like ${apparentTempC.toInt()}°C, humidity $humidityPercent%, wind ${windKmh.toInt()} km/h."
}

class WeatherAndWebhookService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLiveWeather(cityQuery: String): Result<LiveWeatherReport> =
        withContext(Dispatchers.IO) {
            try {
                val query = cityQuery.trim().ifBlank { "Pune" }
                val encoded = URLEncoder.encode(query, "UTF-8")
                val geoReq = Request.Builder()
                    .url("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
                    .get()
                    .build()

                val geoBody = client.newCall(geoReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("Geocoding service returned HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
                val geoJson = JSONObject(geoBody)
                val results = geoJson.optJSONArray("results")
                if (results == null || results.length() == 0) {
                    return@withContext Result.failure(IllegalArgumentException("City \"$query\" not found."))
                }
                val first = results.getJSONObject(0)
                val lat = first.getDouble("latitude")
                val lon = first.getDouble("longitude")
                val resolvedName = buildString {
                    append(first.optString("name", query))
                    val country = first.optString("country", "")
                    if (country.isNotBlank()) append(", $country")
                }

                val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
                val weatherReq = Request.Builder().url(weatherUrl).get().build()
                val weatherBody = client.newCall(weatherReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("Weather API returned HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
                val current = JSONObject(weatherBody).getJSONObject("current")
                val report = LiveWeatherReport(
                    city = resolvedName,
                    temperatureC = current.optDouble("temperature_2m", 0.0),
                    apparentTempC = current.optDouble("apparent_temperature", 0.0),
                    humidityPercent = current.optInt("relative_humidity_2m", 0),
                    windKmh = current.optDouble("wind_speed_10m", 0.0),
                    conditionText = weatherCodeToLabel(current.optInt("weather_code", 0))
                )
                Result.success(report)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun triggerSmartHomeWebhook(
        endpointUrl: String,
        deviceName: String,
        powerState: String,
        targetValue: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = endpointUrl.trim()
            if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
                return@withContext Result.failure(IllegalArgumentException("Webhook URL must start with https:// or http://"))
            }
            val payload = JSONObject().apply {
                put("device", deviceName)
                put("powerState", powerState)
                put("targetValue", targetValue)
                put("source", "Sam")
            }.toString()

            val request = Request.Builder()
                .url(cleanUrl)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success("Webhook dispatched (HTTP ${resp.code})")
                } else {
                    Result.failure(IllegalStateException("Smart home endpoint returned HTTP ${resp.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun weatherCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Light drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snowfall"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Fair conditions"
    }
}
