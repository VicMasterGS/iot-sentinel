package com.example.data.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Reusable MQTT Manager for IoT Sentinel.
 * Manages TCP connection to HiveMQ public broker (broker.hivemq.com:1883),
 * anti-duplication lifecycle, controlled automatic reconnection, and thread-safe message reception.
 */
class MqttManager(
    private val scope: CoroutineScope
) {
    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 3
    }

    private val mutex = Mutex()
    private var mqttClient: MqttClient? = null
    private var currentConfig: MqttConfig? = null

    private var reconnectJob: Job? = null
    private var userRequestedDisconnect: Boolean = false
    private var retryAttempt: Int = 0
    private val subscribedTopics = mutableSetOf<String>()

    private val _connectionStatus = MutableStateFlow(MqttConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<MqttConnectionStatus> = _connectionStatus.asStateFlow()

    private val _incomingTelemetry = MutableSharedFlow<MqttTelemetryData>(extraBufferCapacity = 64)
    val incomingTelemetry: SharedFlow<MqttTelemetryData> = _incomingTelemetry.asSharedFlow()

    private val _rawMessages = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 64)
    val rawMessages: SharedFlow<Pair<String, String>> = _rawMessages.asSharedFlow()

    private val _logFlow = MutableSharedFlow<String>(extraBufferCapacity = 100)
    val logFlow: SharedFlow<String> = _logFlow.asSharedFlow()

    private val _activeTopic = MutableStateFlow("")
    val activeTopic: StateFlow<String> = _activeTopic.asStateFlow()

    /**
     * Generates a unique client ID to prevent collisions on the public HiveMQ broker.
     */
    fun generateClientId(): String {
        val shortUuid = UUID.randomUUID().toString().replace("-", "").take(8)
        return "IoTSentinel_ESP32_$shortUuid"
    }

    /**
     * Connects to HiveMQ via TCP (port 1883) and subscribes to the telemetry topic.
     * Prevents duplicate connections and cancels any pending reconnect jobs.
     */
    suspend fun connect(config: MqttConfig): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            userRequestedDisconnect = false
            reconnectJob?.cancel()
            reconnectJob = null
            retryAttempt = 0

            // If already connected to the same broker and topic, avoid duplicate socket creation
            if (mqttClient?.isConnected == true && currentConfig == config) {
                emitLog("Ya conectado al broker ${config.brokerHost}:${config.brokerPort}")
                return@withContext Result.success(Unit)
            }

            internalDisconnect()
            internalConnect(config)
        }
    }

    /**
     * Core internal connect logic.
     */
    private fun internalConnect(config: MqttConfig): Result<Unit> {
        return try {
            _connectionStatus.value = if (retryAttempt > 0) MqttConnectionStatus.RECONNECTING else MqttConnectionStatus.CONNECTING
            currentConfig = config

            val effectiveClientId = if (config.clientId.isNotBlank()) {
                config.clientId
            } else {
                generateClientId()
            }

            emitLog("Iniciando conexión MQTT TCP a ${config.serverUri} (Cliente: $effectiveClientId)...")

            val client = MqttClient(
                config.serverUri,
                effectiveClientId,
                MemoryPersistence()
            )
            mqttClient = client

            val connectOptions = MqttConnectOptions().apply {
                isCleanSession = true
                connectionTimeout = 12 // seconds
                keepAliveInterval = 30 // seconds
                isAutomaticReconnect = false // Handled manually to avoid aggressive loops
            }

            client.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    scope.launch(Dispatchers.IO) {
                        retryAttempt = 0
                        _connectionStatus.value = MqttConnectionStatus.CONNECTED
                        emitLog("Conectado exitosamente al broker HiveMQ ($serverURI)")
                        subscribeToTopic(client, config.topic, config.qos)
                    }
                }

                override fun connectionLost(cause: Throwable?) {
                    scope.launch(Dispatchers.IO) {
                        val msg = cause?.localizedMessage ?: "Conexión perdida con el broker"
                        emitLog("Aviso MQTT: $msg")

                        if (!userRequestedDisconnect && currentConfig != null) {
                            scheduleControlledReconnect()
                        } else {
                            _connectionStatus.value = MqttConnectionStatus.CONNECTION_LOST
                        }
                    }
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    if (topic == null || message == null) return
                    val receivedTime = System.currentTimeMillis()
                    val payload = String(message.payload, StandardCharsets.UTF_8)

                    scope.launch(Dispatchers.IO) {
                        _rawMessages.emit(Pair(topic, payload))
                        emitLog("Mensaje MQTT recibido en [$topic]: $payload")

                        val result = MqttTelemetryData.parse(payload, receivedTime)
                        result.onSuccess { data ->
                            _incomingTelemetry.emit(data)
                        }.onFailure { err ->
                            emitLog("Error al analizar JSON de telemetría: ${err.message ?: "Formato inválido"}")
                        }
                    }
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) {
                    // Not used for subscriber
                }
            })

            client.connect(connectOptions)
            _connectionStatus.value = MqttConnectionStatus.CONNECTED
            subscribeToTopic(client, config.topic, config.qos)

            Result.success(Unit)
        } catch (e: MqttException) {
            _connectionStatus.value = MqttConnectionStatus.ERROR
            val errorReason = when (e.reasonCode.toInt()) {
                MqttException.REASON_CODE_SERVER_CONNECT_ERROR.toInt() -> "No se pudo alcanzar el broker en ${config.serverUri}. Verifique su conexión a Internet."
                MqttException.REASON_CODE_CLIENT_TIMEOUT.toInt() -> "Tiempo de espera agotado al conectar al broker."
                MqttException.REASON_CODE_CONNECTION_LOST.toInt() -> "Conexión rechazada o perdida por el servidor."
                else -> "Error MQTT (${e.reasonCode}): ${e.message}"
            }
            emitLog("Fallo de conexión: $errorReason")
            Result.failure(Exception(errorReason, e))
        } catch (e: Exception) {
            _connectionStatus.value = MqttConnectionStatus.ERROR
            val errorMsg = "Error inesperado al conectar MQTT: ${e.message}"
            emitLog(errorMsg)
            Result.failure(Exception(errorMsg, e))
        }
    }

    /**
     * Controlled automatic reconnection on unexpected disconnection.
     * Prevents aggressive looping using exponential backoff up to MAX_RECONNECT_ATTEMPTS.
     */
    private fun scheduleControlledReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            val config = currentConfig ?: return@launch
            if (retryAttempt >= MAX_RECONNECT_ATTEMPTS) {
                _connectionStatus.value = MqttConnectionStatus.CONNECTION_LOST
                emitLog("Reconexión automática detenida tras $MAX_RECONNECT_ATTEMPTS intentos para proteger la red. Presione «Conectar» para reintentar.")
                return@launch
            }

            retryAttempt++
            val backoffSeconds = when (retryAttempt) {
                1 -> 3L
                2 -> 6L
                else -> 12L
            }

            _connectionStatus.value = MqttConnectionStatus.RECONNECTING
            emitLog("Pérdida de conectividad detectada. Reintentando en ${backoffSeconds}s (Intento $retryAttempt/$MAX_RECONNECT_ATTEMPTS)...")
            delay(backoffSeconds * 1000L)

            if (userRequestedDisconnect) return@launch

            emitLog("Ejecutando intento de reconexión $retryAttempt/$MAX_RECONNECT_ATTEMPTS a ${config.serverUri}...")
            mutex.withLock {
                if (userRequestedDisconnect) return@withLock
                internalDisconnect()
                val result = internalConnect(config)
                if (result.isSuccess) {
                    retryAttempt = 0
                    emitLog("Reconexión automática exitosa con HiveMQ.")
                } else {
                    emitLog("Intento de reconexión $retryAttempt fallido: ${result.exceptionOrNull()?.message}")
                    if (retryAttempt < MAX_RECONNECT_ATTEMPTS) {
                        scheduleControlledReconnect()
                    } else {
                        _connectionStatus.value = MqttConnectionStatus.CONNECTION_LOST
                        emitLog("Reconexión automática finalizada. Presione «Conectar» para reanudar.")
                    }
                }
            }
        }
    }

    /**
     * Subscribes to the designated topic with specified QoS.
     * Prevents duplicate subscriptions to the same topic.
     */
    private fun subscribeToTopic(client: MqttClient, topic: String, qos: Int) {
        try {
            if (!client.isConnected) {
                emitLog("No se pudo suscribir: cliente desconectado")
                return
            }
            if (subscribedTopics.contains(topic)) {
                emitLog("Ya suscrito al tópico: $topic")
                _activeTopic.value = topic
                return
            }
            client.subscribe(topic, qos)
            subscribedTopics.add(topic)
            _activeTopic.value = topic
            emitLog("Suscrito al tópico: $topic (QoS $qos)")
        } catch (e: Exception) {
            emitLog("Error al suscribirse al tópico $topic: ${e.message}")
        }
    }

    /**
     * Disconnects from the broker and cancels any pending reconnect jobs.
     */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            userRequestedDisconnect = true
            reconnectJob?.cancel()
            reconnectJob = null
            retryAttempt = 0
            internalDisconnect()
            emitLog("Desconectado de HiveMQ por el usuario")
        }
    }

    private fun internalDisconnect() {
        try {
            subscribedTopics.clear()
            mqttClient?.let { client ->
                if (client.isConnected) {
                    client.disconnectForcibly(1000)
                }
                client.close()
            }
        } catch (e: Exception) {
            // Ignore during cleanup
        } finally {
            mqttClient = null
            _connectionStatus.value = MqttConnectionStatus.DISCONNECTED
            _activeTopic.value = ""
        }
    }

    private fun emitLog(msg: String) {
        scope.launch(Dispatchers.IO) {
            _logFlow.emit(msg)
        }
    }
}
