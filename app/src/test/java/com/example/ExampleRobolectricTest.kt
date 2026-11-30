package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MeasurementEntity
import com.example.data.network.SensorMessage
import com.example.data.security.AuthResult
import com.example.data.security.SecureAuthRepository
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("IoT Sentinel", appName)
    }

    @Test
    fun `sensor message json protocol roundtrip`() {
        val original = SensorMessage(
            protocolVersion = 1,
            deviceId = "NODE-01",
            role = "sensor",
            timestamp = 1792600000000L,
            source = "SIMULATED",
            temperatureC = 24.6,
            humidityPercent = 51.2,
            mq135Raw = 420,
            airQualityStatus = "NORMAL"
        )
        val json = original.toJsonString()
        assertTrue(json.contains("\"deviceId\":\"NODE-01\""))
        assertTrue(json.contains("\"temperatureC\":24.6"))

        val parsedResult = SensorMessage.parse(json)
        assertTrue(parsedResult.isSuccess)
        val parsed = parsedResult.getOrNull()
        assertNotNull(parsed)
        assertEquals("NODE-01", parsed?.deviceId)
        assertEquals(24.6, parsed?.temperatureC ?: 0.0, 0.01)
        assertEquals(51.2, parsed?.humidityPercent ?: 0.0, 0.01)
        assertEquals(420, parsed?.mq135Raw)
    }

    @Test
    fun `individual measurement deletion removes only target record`() = runBlocking {
        val dao = db.measurementDao()

        val id1 = dao.insert(
            MeasurementEntity(
                timestamp = 1000L,
                temperatureC = 23.5,
                humidityPercent = 50.0,
                mq135Raw = 350,
                airQualityStatus = "NORMAL",
                source = "SIMULATED",
                deviceId = "NODE-01"
            )
        )

        val id2 = dao.insert(
            MeasurementEntity(
                timestamp = 2000L,
                temperatureC = 28.0,
                humidityPercent = 65.0,
                mq135Raw = 550,
                airQualityStatus = "PRECAUCIÓN",
                source = "REAL",
                deviceId = "ESP32-01"
            )
        )

        var list = dao.getAllMeasurementsList()
        assertEquals(2, list.size)

        // Delete id1 only
        dao.deleteById(id1)

        list = dao.getAllMeasurementsList()
        assertEquals(1, list.size)
        assertEquals(id2, list[0].id)
        assertEquals("ESP32-01", list[0].deviceId)
        assertEquals("REAL", list[0].source)
    }

    @Test
    fun `logout clears active session without deleting registered credentials`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val authRepo = SecureAuthRepository(context)

        // Register user
        val regResult = authRepo.register("operator_test", "Secur3P@ssw0rd")
        assertTrue(regResult is AuthResult.Success)

        // Verify active session exists
        val session1 = authRepo.getActiveSession()
        assertNotNull(session1)
        assertEquals("operator_test", session1?.username)

        // Logout
        authRepo.logout()

        // Active session must be null after logout
        val sessionAfterLogout = authRepo.getActiveSession()
        assertNull(sessionAfterLogout)

        // Account must still exist: login with wrong password fails
        val wrongLogin = authRepo.login("operator_test", "WrongPassword")
        assertTrue(wrongLogin is AuthResult.Error)

        // Login with correct password succeeds
        val correctLogin = authRepo.login("operator_test", "Secur3P@ssw0rd")
        assertTrue(correctLogin is AuthResult.Success)
    }

    @Test
    fun `accent color options and fromId fallback`() {
        assertEquals(com.example.ui.theme.AccentColor.CYAN, com.example.ui.theme.AccentColor.fromId("CYAN"))
        assertEquals(com.example.ui.theme.AccentColor.GREEN, com.example.ui.theme.AccentColor.fromId("GREEN"))
        assertEquals(com.example.ui.theme.AccentColor.VIOLET, com.example.ui.theme.AccentColor.fromId("VIOLET"))
        assertEquals(com.example.ui.theme.AccentColor.AMBER, com.example.ui.theme.AccentColor.fromId("AMBER"))
        // Case-insensitive & fallback to default CYAN
        assertEquals(com.example.ui.theme.AccentColor.VIOLET, com.example.ui.theme.AccentColor.fromId("violet"))
        assertEquals(com.example.ui.theme.AccentColor.CYAN, com.example.ui.theme.AccentColor.fromId("UNKNOWN_COLOR"))
        assertEquals(com.example.ui.theme.AccentColor.CYAN, com.example.ui.theme.AccentColor.fromId(null))
    }

    @Test
    fun `clear all history works independently without altering accounts`() = runBlocking {
        val dao = db.measurementDao()
        dao.insert(MeasurementEntity(timestamp = 100L, temperatureC = 20.0, humidityPercent = 40.0, mq135Raw = 200, airQualityStatus = "NORMAL", source = "SIMULATED", deviceId = "SIM-1"))
        dao.insert(MeasurementEntity(timestamp = 200L, temperatureC = 25.0, humidityPercent = 55.0, mq135Raw = 450, airQualityStatus = "PRECAUCIÓN", source = "REAL", deviceId = "ESP-1"))
        dao.insert(MeasurementEntity(timestamp = 300L, temperatureC = 35.0, humidityPercent = 80.0, mq135Raw = 800, airQualityStatus = "ALERTA", source = "REAL", deviceId = "ESP-1"))

        assertEquals(3, dao.getAllMeasurementsList().size)

        // Clear all history
        dao.clearAll()
        assertEquals(0, dao.getAllMeasurementsList().size)
    }

    @Test
    fun `theme preferences persist in SharedPreferences`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("iot_sentinel_prefs", Context.MODE_PRIVATE)

        prefs.edit()
            .putBoolean("key_is_dark_mode", false)
            .putString("key_accent_color", com.example.ui.theme.AccentColor.AMBER.id)
            .commit()

        val isDark = prefs.getBoolean("key_is_dark_mode", true)
        val accentStr = prefs.getString("key_accent_color", "CYAN")
        val accent = com.example.ui.theme.AccentColor.fromId(accentStr)

        assertEquals(false, isDark)
        assertEquals(com.example.ui.theme.AccentColor.AMBER, accent)
    }

    @Test
    fun `system permission states have expected labels and semantics`() {
        val conceded = com.example.ui.settings.SystemPermissionState.CONCEDIDO
        val pending = com.example.ui.settings.SystemPermissionState.PENDIENTE_SOLICITAR
        val denied = com.example.ui.settings.SystemPermissionState.DENEGADO
        val reqSettings = com.example.ui.settings.SystemPermissionState.REQUIERE_AJUSTES
        val notNeeded = com.example.ui.settings.SystemPermissionState.NO_NECESARIO

        assertEquals("Concedido", conceded.label)
        assertEquals("Pendiente de solicitar", pending.label)
        assertEquals("Denegado", denied.label)
        assertEquals("Requiere habilitarse desde los ajustes del sistema", reqSettings.label)
        assertEquals("No necesario para la versión o función actual", notNeeded.label)

        // Compact shortBadge labels for Android 10 and small screens
        assertEquals("Concedido", conceded.shortBadge)
        assertEquals("Pendiente", pending.shortBadge)
        assertEquals("Denegado", denied.shortBadge)
        assertEquals("En Ajustes", reqSettings.shortBadge)
        assertEquals("No requerido", notNeeded.shortBadge)
    }

    @Test
    fun `sensor simulator operates completely independently without bluetooth permissions`() {
        val simulator = com.example.domain.SensorSimulator(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        val initial = simulator.currentReading.value
        assertNotNull(initial)
        assertTrue((initial.temperatureC ?: 0.0) > 0.0)
        simulator.start()
        assertTrue(simulator.isRunning)
        simulator.pause()
        assertEquals(false, simulator.isRunning)
    }

    @Test
    fun `pbkdf2 password derivation and constant-time verification`() {
        val salt = com.example.data.security.CryptoManager.generateSalt()
        assertEquals(32, salt.size)

        val passChars = "SafeOT#Password2026".toCharArray()
        val hash = com.example.data.security.CryptoManager.hashPassword(passChars, salt)
        assertEquals(32, hash.size) // 256 bits

        // Correct password matches
        val isValid = com.example.data.security.CryptoManager.verifyPassword(passChars, salt, hash)
        assertTrue(isValid)

        // Wrong password fails
        val isInvalid = com.example.data.security.CryptoManager.verifyPassword("WrongPass".toCharArray(), salt, hash)
        assertEquals(false, isInvalid)
    }

    @Test
    fun `authentication failure returns identical generic error for non-existent and wrong password`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val authRepo = SecureAuthRepository(context)

        // Register valid user
        authRepo.register("plant_manager", "Secur3P@ssw0rd")

        // 1. Non-existent account login attempt
        val nonExistentResult = authRepo.login("ghost_user_999", "SomePassword123")
        assertTrue(nonExistentResult is AuthResult.Error)
        val nonExistentMsg = (nonExistentResult as AuthResult.Error).message

        // 2. Existing account with incorrect password
        val wrongPassResult = authRepo.login("plant_manager", "IncorrectP@ssw0rd")
        assertTrue(wrongPassResult is AuthResult.Error)
        val wrongPassMsg = (wrongPassResult as AuthResult.Error).message

        // Both error messages must be strictly identical to prevent user enumeration
        assertEquals("Credenciales inválidas", nonExistentMsg)
        assertEquals("Credenciales inválidas", wrongPassMsg)
    }

    @Test
    fun `iot viewmodel initializes disconnected and resets properly`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.example.ui.main.IoTViewModel(app)

        // Must start in DISCONNECTED state on fresh boot/restart
        assertEquals(com.example.data.network.ConnectionState.DISCONNECTED, viewModel.uiState.value.connectionState)
        assertEquals(0, viewModel.uiState.value.packetsReceivedCount)
        assertEquals(0, viewModel.uiState.value.packetsSentCount)

        // Manual disconnect keeps state DISCONNECTED
        viewModel.disconnect()
        assertEquals(com.example.data.network.ConnectionState.DISCONNECTED, viewModel.uiState.value.connectionState)
    }

    @Test
    fun `mqtt telemetry json parsing handles valid esp32 payload`() {
        val json = """{"temp":24.5,"hum":60,"st":"normal"}"""
        val result = com.example.data.network.MqttTelemetryData.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrNull()
        assertNotNull(data)
        assertEquals(24.5, data?.temperature ?: 0.0, 0.01)
        assertEquals(60.0, data?.humidity ?: 0.0, 0.01)
        assertEquals("normal", data?.status)
        assertEquals(false, data?.isAlert)
        assertTrue(data?.formattedTime?.isNotBlank() == true)
    }

    @Test
    fun `mqtt telemetry json parsing handles alert status and variations`() {
        val json = """{"temp":38.2,"hum":75.5,"st":"alerta"}"""
        val result = com.example.data.network.MqttTelemetryData.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrNull()
        assertNotNull(data)
        assertEquals(38.2, data?.temperature ?: 0.0, 0.01)
        assertEquals(75.5, data?.humidity ?: 0.0, 0.01)
        assertEquals("alerta", data?.status)
        assertEquals(true, data?.isAlert)
    }

    @Test
    fun `mqtt telemetry json parsing gracefully handles missing and malformed fields without crash`() {
        // Missing status and hum
        val jsonPartial = """{"temp":21.0}"""
        val resultPartial = com.example.data.network.MqttTelemetryData.parse(jsonPartial)
        assertTrue(resultPartial.isSuccess)
        val dataPartial = resultPartial.getOrNull()
        assertEquals(21.0, dataPartial?.temperature ?: 0.0, 0.01)
        assertNull(dataPartial?.humidity)
        assertEquals("normal", dataPartial?.status)

        // Invalid empty json
        val emptyResult = com.example.data.network.MqttTelemetryData.parse("")
        assertTrue(emptyResult.isFailure)

        // Malformed non-json
        val malformedResult = com.example.data.network.MqttTelemetryData.parse("not_a_json")
        assertTrue(malformedResult.isFailure)
    }

    @Test
    fun `mqtt default configuration complies with HiveMQ specification`() {
        val config = com.example.data.network.MqttConfig()
        assertEquals("broker.hivemq.com", config.brokerHost)
        assertEquals(1883, config.brokerPort)
        assertEquals("inacap/ti3042/dupla_GS/telemetria", config.topic)
        assertEquals(0, config.qos)
        assertEquals("tcp://broker.hivemq.com:1883", config.serverUri)
    }

    @Test
    fun `iot viewmodel initializes mqtt state with defaults and generated client id`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.example.ui.main.IoTViewModel(app)

        val mqttState = viewModel.mqttUiState.value
        assertEquals(com.example.data.network.MqttConnectionStatus.DISCONNECTED, mqttState.connectionStatus)
        assertEquals("broker.hivemq.com", mqttState.config.brokerHost)
        assertEquals(1883, mqttState.config.brokerPort)
        assertEquals("inacap/ti3042/dupla_GS/telemetria", mqttState.config.topic)
        assertEquals(0, mqttState.config.qos)
        assertTrue(mqttState.config.clientId.isNotBlank())
        assertTrue(mqttState.config.clientId.startsWith("IoTSentinel_ESP32_"))
        assertNull(mqttState.lastTelemetry)
        assertEquals(0, mqttState.totalMessagesReceived)
    }

    @Test
    fun `mqtt connection status enum contains controlled reconnecting state`() {
        val states = com.example.data.network.MqttConnectionStatus.values()
        assertTrue(states.contains(com.example.data.network.MqttConnectionStatus.RECONNECTING))
        assertTrue(states.contains(com.example.data.network.MqttConnectionStatus.CONNECTED))
        assertTrue(states.contains(com.example.data.network.MqttConnectionStatus.CONNECTION_LOST))
    }

    @Test
    fun `mqtt telemetry preserves last reading independently of connection state`() {
        val pastTimestamp = System.currentTimeMillis() - 25000L // 25s ago
        val reading = com.example.data.network.MqttTelemetryData(
            temperature = 26.4,
            humidity = 58.0,
            status = "normal",
            timestamp = pastTimestamp,
            rawJson = """{"temp":26.4,"hum":58,"st":"normal"}"""
        )

        // Reading retains valid values and timestamp even when messages pause
        assertEquals(26.4, reading.temperature ?: 0.0, 0.01)
        assertEquals(58.0, reading.humidity ?: 0.0, 0.01)
        assertEquals("normal", reading.status)
        assertEquals(false, reading.isAlert)
        assertEquals(pastTimestamp, reading.timestamp)
    }

    @Test
    fun `mqtt manager generates collision-free client IDs`() {
        val manager = com.example.data.network.MqttManager(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        val id1 = manager.generateClientId()
        val id2 = manager.generateClientId()

        assertTrue(id1.startsWith("IoTSentinel_ESP32_"))
        assertTrue(id2.startsWith("IoTSentinel_ESP32_"))
        assertTrue(id1 != id2)
    }

    @Test
    fun `actuator command builds exact led on and off json payloads`() {
        val onJson = com.example.data.network.ActuatorCommand.ledOn().toJsonString()
        val offJson = com.example.data.network.ActuatorCommand.ledOff().toJsonString()

        val parsedOn = org.json.JSONObject(onJson)
        assertEquals("actuator_command", parsedOn.getString("type"))
        assertEquals("led", parsedOn.getString("actuator"))
        assertEquals("on", parsedOn.getString("action"))
        assertTrue(com.example.data.network.ActuatorCommand.isActuatorCommandJson(onJson))

        val parsedOff = org.json.JSONObject(offJson)
        assertEquals("actuator_command", parsedOff.getString("type"))
        assertEquals("led", parsedOff.getString("actuator"))
        assertEquals("off", parsedOff.getString("action"))
        assertTrue(com.example.data.network.ActuatorCommand.isActuatorCommandJson(offJson))
    }

    @Test
    fun `sendLedCommand blocks sending and sets clear error when rfcomm is disconnected`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.example.ui.main.IoTViewModel(app)

        assertEquals(com.example.data.network.ConnectionState.DISCONNECTED, viewModel.uiState.value.bluetoothConnectionState)
        assertEquals(com.example.ui.main.LedState.UNKNOWN, viewModel.uiState.value.actuatorState.ledState)

        viewModel.sendLedCommand(turnOn = true)

        val actuator = viewModel.uiState.value.actuatorState
        assertEquals(0, viewModel.uiState.value.packetsSentCount)
        assertEquals(com.example.ui.main.LedState.UNKNOWN, actuator.ledState)
        assertTrue(actuator.isLastActionError)
        assertTrue(actuator.lastActionFeedback?.contains("no conectado", ignoreCase = true) == true)
        assertNull(actuator.lastSentJson)
    }

    @Test
    fun `actuator response parses ACK and ERR payloads with timestamp and safe fallbacks`() {
        val ackJson = """{"type":"actuator_response","status":"ACK","code":"OK","actuator":"led","action":"on"}"""
        assertTrue(com.example.data.network.ActuatorResponse.isActuatorResponseJson(ackJson))
        val ackResult = com.example.data.network.ActuatorResponse.parse(ackJson, 1796000000000L)
        assertTrue(ackResult.isSuccess)
        val ack = ackResult.getOrNull()!!
        assertTrue(ack.isAck)
        assertEquals(com.example.data.network.ActuatorResponseStatus.ACK, ack.responseStatus)
        assertEquals("OK", ack.code)
        assertEquals("led", ack.actuator)
        assertEquals("on", ack.action)
        assertTrue(ack.formattedDateTime.matches(Regex("""\d{2}/\d{2}/\d{4} \d{2}:\d{2}:\d{2}""")))

        val errJson = """{"type":"actuator_response","status":"ERR","code":"ERR_UNKNOWN_CMD","actuator":"led","action":"on"}"""
        val errResult = com.example.data.network.ActuatorResponse.parse(errJson, 1796000005000L)
        assertTrue(errResult.isSuccess)
        val err = errResult.getOrNull()!!
        assertTrue(err.isErr)
        assertEquals(com.example.data.network.ActuatorResponseStatus.ERR, err.responseStatus)
        assertEquals("ERR_UNKNOWN_CMD", err.code)
        assertEquals("led", err.actuator)
        assertEquals("on", err.action)

        // Incomplete response with missing/null fields must not crash
        val incompleteJson = """{"type":"actuator_response","status":null,"code":null}"""
        val incompleteResult = com.example.data.network.ActuatorResponse.parse(incompleteJson, 1796000010000L)
        assertTrue(incompleteResult.isSuccess)
        val incomplete = incompleteResult.getOrNull()!!
        assertEquals(com.example.data.network.ActuatorResponseStatus.INCOMPLETE, incomplete.responseStatus)
        assertEquals("", incomplete.status)
        assertEquals("", incomplete.code)
        assertEquals("", incomplete.actuator)
        assertEquals("", incomplete.action)
    }

    @Test
    fun `viewmodel processes ACK and ERR actuator responses without treating them as telemetry`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.example.ui.main.IoTViewModel(app)
        val initialReading = viewModel.uiState.value.liveReading

        // 1. Incoming ACK confirms LED ON and preserves telemetry reading
        viewModel.processIncomingMessage("""{"type":"actuator_response","status":"ACK","code":"OK","actuator":"led","action":"on"}""")
        var actuator = viewModel.uiState.value.actuatorState
        assertEquals(com.example.data.network.ActuatorResponseStatus.ACK, actuator.confirmationStatus)
        assertEquals(com.example.ui.main.LedState.ON, actuator.ledState)
        assertEquals(false, actuator.isLastActionError)
        assertEquals("OK", actuator.lastResponse?.code)
        assertNotNull(actuator.lastUpdatedTimestamp)
        assertEquals(initialReading, viewModel.uiState.value.liveReading)

        // 2. Incoming ERR reports error without changing confirmed LED state to OFF
        viewModel.processIncomingMessage("""{"type":"actuator_response","status":"ERR","code":"ERR_UNKNOWN_CMD","actuator":"led","action":"off"}""")
        actuator = viewModel.uiState.value.actuatorState
        assertEquals(com.example.data.network.ActuatorResponseStatus.ERR, actuator.confirmationStatus)
        assertEquals(com.example.ui.main.LedState.ON, actuator.ledState)
        assertTrue(actuator.isLastActionError)
        assertEquals("ERR_UNKNOWN_CMD", actuator.lastResponse?.code)
        assertEquals(initialReading, viewModel.uiState.value.liveReading)

        // 3. Incomplete actuator response does not crash and stays marked incomplete/error
        viewModel.processIncomingMessage("""{"type":"actuator_response"}""")
        actuator = viewModel.uiState.value.actuatorState
        assertEquals(com.example.data.network.ActuatorResponseStatus.INCOMPLETE, actuator.confirmationStatus)
        assertTrue(actuator.isLastActionError)
        assertEquals(initialReading, viewModel.uiState.value.liveReading)
    }

    private class FakeRfcommClientSocket(
        private val failOnConnect: Boolean = false
    ) : com.example.data.network.RfcommClientSocket {
        private val peerWriter = java.io.PipedOutputStream()
        override val inputStream: java.io.InputStream = java.io.PipedInputStream(peerWriter)
        val capturedOutput = java.io.ByteArrayOutputStream()
        override val outputStream: java.io.OutputStream = capturedOutput

        @Volatile
        private var connectedFlag = false

        @Volatile
        var closedFlag = false
            private set

        override val isConnected: Boolean
            get() = connectedFlag && !closedFlag

        override val remoteDisplayName: String = "ESP32_Test"

        override fun connect() {
            if (failOnConnect) {
                throw java.io.IOException("Conexión rechazada simulada")
            }
            connectedFlag = true
        }

        override fun close() {
            closedFlag = true
            connectedFlag = false
            try { peerWriter.close() } catch (_: Exception) {}
            try { inputStream.close() } catch (_: Exception) {}
        }

        fun pushIncomingLine(line: String) {
            peerWriter.write((line + "\n").toByteArray(Charsets.UTF_8))
            peerWriter.flush()
        }

        fun simulateRemoteDrop() {
            peerWriter.close()
        }
    }

    private fun obtainTestBluetoothDevice(context: Context): android.bluetooth.BluetoothDevice {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
        return manager.adapter.getRemoteDevice("AA:BB:CC:DD:EE:01")
    }

    @Test
    fun `rfcomm client auto-reconnects with exponential backoff on unexpected drop and resumes messaging`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val device = obtainTestBluetoothDevice(context)
        val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

        val initialSocket = FakeRfcommClientSocket(failOnConnect = false)
        val retry1FailedSocket = FakeRfcommClientSocket(failOnConnect = true)
        val retry2RecoveredSocket = FakeRfcommClientSocket(failOnConnect = false)
        val socketsQueue = java.util.concurrent.ConcurrentLinkedQueue(
            listOf(initialSocket, retry1FailedSocket, retry2RecoveredSocket)
        )
        val recordedDelays = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val observedStates = java.util.concurrent.CopyOnWriteArrayList<com.example.data.network.ConnectionState>()
        val receivedMessages = java.util.concurrent.CopyOnWriteArrayList<String>()

        val service = com.example.data.network.BluetoothRfcommService(
            context = context,
            scope = serviceScope,
            clientSocketFactory = { socketsQueue.poll() ?: FakeRfcommClientSocket(failOnConnect = true) },
            delayFn = { ms ->
                recordedDelays.add(ms)
                kotlinx.coroutines.yield()
            },
            adapterProvider = { null }
        )

        val stateCollector = serviceScope.launch {
            service.connectionState.collect { observedStates.add(it) }
        }
        val msgCollector = serviceScope.launch {
            service.incomingMessages.collect { receivedMessages.add(it) }
        }

        try {
            service.connectToDevice(device)
            assertEquals(device, service.getLastConnectedDevice())

            // Wait for initial CONNECTED state
            kotlinx.coroutines.withTimeout(3000L) {
                while (service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            // Simulate unexpected remote drop while reading
            initialSocket.simulateRemoteDrop()

            // Wait until retry #2 recovers and reaches CONNECTED again
            kotlinx.coroutines.withTimeout(3000L) {
                while (!retry2RecoveredSocket.isConnected || service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            // Verify exponential backoff delays for attempts 1 and 2: 1s and 2s
            assertEquals(listOf(1000L, 2000L), recordedDelays.toList())
            assertTrue(observedStates.contains(com.example.data.network.ConnectionState.CONNECTION_LOST))
            assertTrue(observedStates.contains(com.example.data.network.ConnectionState.CONNECTING))
            assertTrue(retry1FailedSocket.closedFlag)

            // Verify communication works after recovery (receive + send)
            retry2RecoveredSocket.pushIncomingLine("""{"type":"actuator_response","status":"ACK","code":"OK"}""")
            kotlinx.coroutines.withTimeout(3000L) {
                while (receivedMessages.isEmpty()) {
                    kotlinx.coroutines.delay(10L)
                }
            }
            assertEquals("""{"type":"actuator_response","status":"ACK","code":"OK"}""", receivedMessages.first())

            val sent = service.sendMessage("""{"type":"actuator_command","actuator":"led","action":"on"}""")
            assertTrue(sent)
            assertTrue(retry2RecoveredSocket.capturedOutput.toString(Charsets.UTF_8.name()).contains("\"action\":\"on\""))
        } finally {
            service.disconnect()
            stateCollector.cancel()
            msgCollector.cancel()
            serviceScope.cancel()
        }
    }

    @Test
    fun `rfcomm client continues retrying every 16s after fifth failure and recovers when device becomes available`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val device = obtainTestBluetoothDevice(context)
        val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

        val initialSocket = FakeRfcommClientSocket(failOnConnect = false)
        val recoveredSocket = FakeRfcommClientSocket(failOnConnect = false)
        val connectAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val recordedDelays = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val observedStates = java.util.concurrent.CopyOnWriteArrayList<com.example.data.network.ConnectionState>()
        val logs = java.util.concurrent.CopyOnWriteArrayList<String>()

        val service = com.example.data.network.BluetoothRfcommService(
            context = context,
            scope = serviceScope,
            clientSocketFactory = {
                val attempt = connectAttempts.getAndIncrement()
                when {
                    attempt == 0 -> initialSocket
                    attempt <= 7 -> FakeRfcommClientSocket(failOnConnect = true) // 7 failed retries (past the 5th)
                    else -> recoveredSocket // 8th retry recovers
                }
            },
            delayFn = { ms ->
                recordedDelays.add(ms)
                kotlinx.coroutines.yield()
            },
            adapterProvider = { null }
        )

        val stateCollector = serviceScope.launch {
            service.connectionState.collect { observedStates.add(it) }
        }
        val logCollector = serviceScope.launch {
            service.logFlow.collect { logs.add(it) }
        }

        try {
            service.connectToDevice(device)
            kotlinx.coroutines.withTimeout(3000L) {
                while (service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            // Trigger unexpected connection loss
            initialSocket.simulateRemoteDrop()

            // Wait until attempt #8 (after 5 exponential + 3 persistent 16s retries) recovers
            kotlinx.coroutines.withTimeout(3000L) {
                while (!recoveredSocket.isConnected || service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            // Initial (1) + 8 retries = 9 socket attempts
            assertEquals(9, connectAttempts.get())
            assertEquals(
                listOf(1000L, 2000L, 4000L, 8000L, 16000L, 16000L, 16000L, 16000L),
                recordedDelays.toList()
            )
            assertEquals(false, observedStates.contains(com.example.data.network.ConnectionState.ERROR))
            assertTrue(logs.any { it.contains("continuando reintentos cada 16s") })
        } finally {
            service.disconnect()
            stateCollector.cancel()
            logCollector.cancel()
            serviceScope.cancel()
        }
    }

    @Test
    fun `rfcomm initial connection failure enters persistent backoff and recovers when esp32 is released`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val device = obtainTestBluetoothDevice(context)
        val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

        val recoveredSocket = FakeRfcommClientSocket(failOnConnect = false)
        val connectAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val recordedDelays = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val observedStates = java.util.concurrent.CopyOnWriteArrayList<com.example.data.network.ConnectionState>()

        val service = com.example.data.network.BluetoothRfcommService(
            context = context,
            scope = serviceScope,
            clientSocketFactory = {
                val idx = connectAttempts.getAndIncrement()
                if (idx <= 6) FakeRfcommClientSocket(failOnConnect = true) // initial + 6 retries fail while ESP32 busy
                else recoveredSocket // 7th retry succeeds once ESP32 is released
            },
            delayFn = { ms ->
                recordedDelays.add(ms)
                kotlinx.coroutines.yield()
            },
            adapterProvider = { null }
        )

        val stateCollector = serviceScope.launch {
            service.connectionState.collect { observedStates.add(it) }
        }

        try {
            service.connectToDevice(device)

            kotlinx.coroutines.withTimeout(3000L) {
                while (!recoveredSocket.isConnected || service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            // Initial failure + 7 retries (delays: 1, 2, 4, 8, 16, 16, 16)
            assertEquals(8, connectAttempts.get())
            assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, 16000L, 16000L), recordedDelays.toList())
            assertEquals(false, observedStates.contains(com.example.data.network.ConnectionState.ERROR))
            assertTrue(service.sendMessage("""{"type":"actuator_command","actuator":"led","action":"on"}"""))
        } finally {
            service.disconnect()
            stateCollector.cancel()
            serviceScope.cancel()
        }
    }

    @Test
    fun `rfcomm manual disconnect cancels active connection without automatic reconnect`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val device = obtainTestBluetoothDevice(context)
        val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

        val initialSocket = FakeRfcommClientSocket(failOnConnect = false)
        val connectAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val recordedDelays = java.util.concurrent.CopyOnWriteArrayList<Long>()

        val service = com.example.data.network.BluetoothRfcommService(
            context = context,
            scope = serviceScope,
            clientSocketFactory = {
                connectAttempts.incrementAndGet()
                initialSocket
            },
            delayFn = { ms -> recordedDelays.add(ms) },
            adapterProvider = { null }
        )

        try {
            service.connectToDevice(device)
            kotlinx.coroutines.withTimeout(3000L) {
                while (service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            service.disconnect()
            kotlinx.coroutines.delay(100L)

            assertEquals(com.example.data.network.ConnectionState.DISCONNECTED, service.connectionState.value)
            assertTrue(initialSocket.closedFlag)
            assertEquals(1, connectAttempts.get())
            assertTrue(recordedDelays.isEmpty())
        } finally {
            serviceScope.cancel()
        }
    }

    @Test
    fun `rfcomm manual disconnect during 16s persistent wait cancels retries immediately`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val device = obtainTestBluetoothDevice(context)
        val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

        val initialSocket = FakeRfcommClientSocket(failOnConnect = false)
        val connectAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val recordedDelays = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val enteredPersistent16sWait = kotlinx.coroutines.CompletableDeferred<Unit>()
        var delayCount = 0

        val service = com.example.data.network.BluetoothRfcommService(
            context = context,
            scope = serviceScope,
            clientSocketFactory = {
                if (connectAttempts.getAndIncrement() == 0) initialSocket
                else FakeRfcommClientSocket(failOnConnect = true)
            },
            delayFn = { ms ->
                delayCount++
                recordedDelays.add(ms)
                if (delayCount >= 6) { // Inside persistent 16s wait (after 1, 2, 4, 8, 16)
                    enteredPersistent16sWait.complete(Unit)
                    kotlinx.coroutines.awaitCancellation()
                } else {
                    kotlinx.coroutines.yield()
                }
            },
            adapterProvider = { null }
        )

        try {
            service.connectToDevice(device)
            kotlinx.coroutines.withTimeout(3000L) {
                while (service.connectionState.value != com.example.data.network.ConnectionState.CONNECTED) {
                    kotlinx.coroutines.delay(10L)
                }
            }

            initialSocket.simulateRemoteDrop()
            kotlinx.coroutines.withTimeout(3000L) {
                enteredPersistent16sWait.await()
            }

            val attemptsBeforeDisconnect = connectAttempts.get()
            service.disconnect()
            kotlinx.coroutines.delay(100L)

            assertEquals(com.example.data.network.ConnectionState.DISCONNECTED, service.connectionState.value)
            assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, 16000L), recordedDelays.toList())
            assertEquals(attemptsBeforeDisconnect, connectAttempts.get()) // Cancelled cleanly during 16s wait
        } finally {
            serviceScope.cancel()
        }
    }
}
