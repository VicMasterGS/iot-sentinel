package com.example.data.network

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Protocol definition for IoT Sentinel communication between ESP32 and Android devices.
 * Compliant with CE 2.1.2 & CE 2.1.4.
 *
 * Example message:
 * {"protocolVersion":1,"deviceId":"NODE-01","role":"sensor","timestamp":1792600000000,
 *  "source":"SIMULATED","temperatureC":24.6,"humidityPercent":51.2,"mq135Raw":420,
 *  "airQualityStatus":"NORMAL"}
 */
data class SensorMessage(
    val protocolVersion: Int = 1,
    val deviceId: String,
    val role: String, // "sensor" or "station"
    val timestamp: Long = System.currentTimeMillis(),
    val source: String, // "REAL" or "SIMULATED"
    val temperatureC: Double?,
    val humidityPercent: Double?,
    val mq135Raw: Int?,
    val airQualityStatus: String
) {
    fun toJsonString(): String {
        val json = JSONObject()
        json.put("protocolVersion", protocolVersion)
        json.put("deviceId", deviceId)
        json.put("role", role)
        json.put("timestamp", timestamp)
        json.put("source", source)
        if (temperatureC != null) json.put("temperatureC", temperatureC)
        if (humidityPercent != null) json.put("humidityPercent", humidityPercent)
        if (mq135Raw != null) json.put("mq135Raw", mq135Raw)
        json.put("airQualityStatus", airQualityStatus)
        return json.toString()
    }

    companion object {
        fun parse(rawJson: String): Result<SensorMessage> {
            return try {
                val json = JSONObject(rawJson)
                val version = json.optInt("protocolVersion", 1)
                if (version != 1) {
                    return Result.failure(IllegalArgumentException("Versión de protocolo no soportada: $version"))
                }

                val deviceId = json.optString("deviceId", "UNKNOWN-NODE")
                val role = json.optString("role", "sensor")
                val timestamp = json.optLong("timestamp", System.currentTimeMillis())
                val source = json.optString("source", "SIMULATED")

                val temp = if (json.has("temperatureC") && !json.isNull("temperatureC")) {
                    val t = json.getDouble("temperatureC")
                    if (t in -40.0..85.0) t else null
                } else null

                val hum = if (json.has("humidityPercent") && !json.isNull("humidityPercent")) {
                    val h = json.getDouble("humidityPercent")
                    if (h in 0.0..100.0) h else null
                } else null

                val mqRaw = if (json.has("mq135Raw") && !json.isNull("mq135Raw")) {
                    val raw = json.getInt("mq135Raw")
                    if (raw in 0..4095) raw else null
                } else null

                val airStatus = json.optString("airQualityStatus", "NORMAL")

                Result.success(
                    SensorMessage(
                        protocolVersion = version,
                        deviceId = deviceId,
                        role = role,
                        timestamp = timestamp,
                        source = source,
                        temperatureC = temp,
                        humidityPercent = hum,
                        mq135Raw = mqRaw,
                        airQualityStatus = airStatus
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

enum class ConnectionState {
    DISCONNECTED,
    LISTENING,    // Server mode waiting for incoming connection
    CONNECTING,   // Client mode establishing socket
    CONNECTED,    // Actively transmitting/receiving
    CONNECTION_LOST,
    ERROR
}

enum class TransportType {
    BLUETOOTH_RFCOMM,
    WIFI_TCP
}

enum class DeviceRole {
    MONITORING_STATION, // Receives live data
    SENSOR_NODE         // Transmits real/simulated data
}

/**
 * Actuator command message sent from IoT Sentinel to a connected IoT device (e.g., ESP32)
 * over the existing newline-delimited Bluetooth RFCOMM JSON channel.
 */
data class ActuatorCommand(
    val type: String = TYPE_ACTUATOR_COMMAND,
    val actuator: String,
    val action: String
) {
    fun toJsonString(): String {
        val json = JSONObject()
        json.put("type", type)
        json.put("actuator", actuator)
        json.put("action", action)
        return json.toString()
    }

    companion object {
        const val TYPE_ACTUATOR_COMMAND = "actuator_command"
        const val ACTUATOR_LED = "led"
        const val ACTION_ON = "on"
        const val ACTION_OFF = "off"

        fun ledOn(): ActuatorCommand = ActuatorCommand(
            type = TYPE_ACTUATOR_COMMAND,
            actuator = ACTUATOR_LED,
            action = ACTION_ON
        )

        fun ledOff(): ActuatorCommand = ActuatorCommand(
            type = TYPE_ACTUATOR_COMMAND,
            actuator = ACTUATOR_LED,
            action = ACTION_OFF
        )

        fun isActuatorCommandJson(rawJson: String): Boolean {
            return try {
                val json = JSONObject(rawJson)
                json.optString("type") == TYPE_ACTUATOR_COMMAND
            } catch (_: Exception) {
                false
            }
        }
    }
}

enum class ActuatorResponseStatus {
    NONE,
    PENDING,
    ACK,
    ERR,
    INCOMPLETE
}

/**
 * Execution response sent by ESP32 over Bluetooth RFCOMM after processing an actuator command.
 * Expected examples:
 * {"type":"actuator_response","status":"ACK","code":"OK","actuator":"led","action":"on"}
 * {"type":"actuator_response","status":"ERR","code":"ERR_UNKNOWN_CMD","actuator":"led","action":"on"}
 */
data class ActuatorResponse(
    val type: String = TYPE_ACTUATOR_RESPONSE,
    val status: String,
    val code: String,
    val actuator: String,
    val action: String,
    val receivedTimestamp: Long = System.currentTimeMillis(),
    val rawJson: String = ""
) {
    val isAck: Boolean
        get() = status.equals("ACK", ignoreCase = true)

    val isErr: Boolean
        get() = status.equals("ERR", ignoreCase = true)

    val responseStatus: ActuatorResponseStatus
        get() = when {
            isAck -> ActuatorResponseStatus.ACK
            isErr -> ActuatorResponseStatus.ERR
            else -> ActuatorResponseStatus.INCOMPLETE
        }

    val formattedDateTime: String
        get() {
            val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
            return sdf.format(Date(receivedTimestamp))
        }

    companion object {
        const val TYPE_ACTUATOR_RESPONSE = "actuator_response"

        fun isActuatorResponseJson(rawJson: String): Boolean {
            return try {
                val json = JSONObject(rawJson.trim())
                json.optString("type").equals(TYPE_ACTUATOR_RESPONSE, ignoreCase = true)
            } catch (_: Exception) {
                false
            }
        }

        private fun JSONObject.safeString(key: String, defaultValue: String = ""): String {
            if (!has(key) || isNull(key)) return defaultValue
            val value = optString(key, defaultValue).trim()
            return if (value.equals("null", ignoreCase = true)) defaultValue else value
        }

        fun parse(
            rawJson: String,
            receivedTimestamp: Long = System.currentTimeMillis()
        ): Result<ActuatorResponse> {
            return try {
                val trimmed = rawJson.trim()
                val json = JSONObject(trimmed)
                val type = json.safeString("type")
                if (!type.equals(TYPE_ACTUATOR_RESPONSE, ignoreCase = true)) {
                    return Result.failure(IllegalArgumentException("Tipo de mensaje no es actuator_response"))
                }

                val status = json.safeString("status").uppercase(Locale.ROOT)
                val code = json.safeString("code")
                val actuator = json.safeString("actuator")
                val action = json.safeString("action").lowercase(Locale.ROOT)

                Result.success(
                    ActuatorResponse(
                        type = type,
                        status = status,
                        code = code,
                        actuator = actuator,
                        action = action,
                        receivedTimestamp = receivedTimestamp,
                        rawJson = trimmed
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

