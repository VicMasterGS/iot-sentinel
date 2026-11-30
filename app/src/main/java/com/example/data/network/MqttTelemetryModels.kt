package com.example.data.network

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Connection status for the MQTT client.
 */
enum class MqttConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    CONNECTION_LOST,
    RECONNECTING,
    ERROR
}

/**
 * Configuration parameters for the MQTT connection to HiveMQ broker.
 */
data class MqttConfig(
    val brokerHost: String = DEFAULT_BROKER_HOST,
    val brokerPort: Int = DEFAULT_BROKER_PORT,
    val topic: String = DEFAULT_TOPIC,
    val qos: Int = DEFAULT_QOS,
    val clientId: String = ""
) {
    companion object {
        const val DEFAULT_BROKER_HOST = "broker.hivemq.com"
        const val DEFAULT_BROKER_PORT = 1883
        const val DEFAULT_TOPIC = "inacap/ti3042/dupla_GS/telemetria"
        const val DEFAULT_QOS = 0
    }

    val serverUri: String
        get() = "tcp://$brokerHost:$brokerPort"
}

/**
 * Model representing a telemetry payload received from the ESP32 via MQTT.
 * Example payload from ESP32:
 * {"temp":24.5,"hum":60,"st":"normal"}
 */
data class MqttTelemetryData(
    val temperature: Double?,
    val humidity: Double?,
    val status: String,
    val timestamp: Long = System.currentTimeMillis(),
    val rawJson: String = ""
) {
    val formattedTime: String
        get() {
            val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            return sdf.format(Date(timestamp))
        }

    val formattedFullDate: String
        get() {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            return sdf.format(Date(timestamp))
        }

    val isAlert: Boolean
        get() = status.equals("alerta", ignoreCase = true) ||
                status.equals("alert", ignoreCase = true) ||
                status.equals("danger", ignoreCase = true) ||
                (temperature != null && temperature > 35.0)

    companion object {
        /**
         * Safely parses JSON strings received from the ESP32.
         * Handles missing, malformed, or null fields gracefully without crashing.
         */
        fun parse(rawJson: String, receivedTimestamp: Long = System.currentTimeMillis()): Result<MqttTelemetryData> {
            return try {
                val trimmed = rawJson.trim()
                if (trimmed.isEmpty()) {
                    return Result.failure(IllegalArgumentException("Payload vacío"))
                }

                val json = JSONObject(trimmed)

                // Safe parsing of temperature: accepts "temp", "temperature", "temperatureC"
                val temp: Double? = when {
                    json.has("temp") && !json.isNull("temp") -> {
                        val v = json.optDouble("temp", Double.NaN)
                        if (!v.isNaN() && v in -40.0..125.0) v else null
                    }
                    json.has("temperature") && !json.isNull("temperature") -> {
                        val v = json.optDouble("temperature", Double.NaN)
                        if (!v.isNaN() && v in -40.0..125.0) v else null
                    }
                    json.has("temperatureC") && !json.isNull("temperatureC") -> {
                        val v = json.optDouble("temperatureC", Double.NaN)
                        if (!v.isNaN() && v in -40.0..125.0) v else null
                    }
                    else -> null
                }

                // Safe parsing of humidity: accepts "hum", "humidity", "humidityPercent"
                val hum: Double? = when {
                    json.has("hum") && !json.isNull("hum") -> {
                        val v = json.optDouble("hum", Double.NaN)
                        if (!v.isNaN() && v in 0.0..100.0) v else null
                    }
                    json.has("humidity") && !json.isNull("humidity") -> {
                        val v = json.optDouble("humidity", Double.NaN)
                        if (!v.isNaN() && v in 0.0..100.0) v else null
                    }
                    json.has("humidityPercent") && !json.isNull("humidityPercent") -> {
                        val v = json.optDouble("humidityPercent", Double.NaN)
                        if (!v.isNaN() && v in 0.0..100.0) v else null
                    }
                    else -> null
                }

                // Safe parsing of status: accepts "st", "status", "state"
                val statusStr: String = when {
                    json.has("st") && !json.isNull("st") -> json.optString("st", "normal")
                    json.has("status") && !json.isNull("status") -> json.optString("status", "normal")
                    json.has("state") && !json.isNull("state") -> json.optString("state", "normal")
                    else -> "normal"
                }

                Result.success(
                    MqttTelemetryData(
                        temperature = temp,
                        humidity = hum,
                        status = statusStr,
                        timestamp = receivedTimestamp,
                        rawJson = trimmed
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

/**
 * Observable UI state for the MQTT telemetry screen.
 */
data class TelemetriaUiState(
    val config: MqttConfig = MqttConfig(),
    val connectionStatus: MqttConnectionStatus = MqttConnectionStatus.DISCONNECTED,
    val activeTopic: String = "",
    val lastTelemetry: MqttTelemetryData? = null,
    val telemetryHistory: List<MqttTelemetryData> = emptyList(),
    val totalMessagesReceived: Int = 0,
    val lastReceivedTimestamp: Long = 0L,
    val errorMessage: String? = null,
    val isConnecting: Boolean = false,
    val logs: List<String> = emptyList()
)
