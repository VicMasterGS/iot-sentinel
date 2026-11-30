package com.example.data.network

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

internal interface RfcommClientSocket {
    val isConnected: Boolean
    val inputStream: InputStream
    val outputStream: OutputStream
    val remoteDisplayName: String
    fun connect()
    fun close()
}

private class RealRfcommClientSocket(
    private val socket: BluetoothSocket
) : RfcommClientSocket {
    override val isConnected: Boolean
        get() = socket.isConnected

    override val inputStream: InputStream
        get() = socket.inputStream

    override val outputStream: OutputStream
        get() = socket.outputStream

    @get:SuppressLint("MissingPermission")
    override val remoteDisplayName: String
        get() = try {
            socket.remoteDevice.name ?: socket.remoteDevice.address
        } catch (_: Exception) {
            "Remoto"
        }

    @SuppressLint("MissingPermission")
    override fun connect() {
        socket.connect()
    }

    override fun close() {
        socket.close()
    }
}

/**
 * Real Bluetooth Classic RFCOMM service.
 * Supports both:
 * 1. Client mode: Connects to a paired ESP32 or Android phone running RFCOMM server,
 *    with automatic exponential-backoff reconnection (1, 2, 4, 8, 16s) on unexpected loss.
 * 2. Server mode: Listens with BluetoothServerSocket for incoming RFCOMM connection from another phone or ESP32.
 * Uses standard Serial Port Profile (SPP) UUID: 00001101-0000-1000-8000-00805F9B34FB.
 */
class BluetoothRfcommService internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val clientSocketFactory: (BluetoothDevice) -> RfcommClientSocket,
    private val delayFn: suspend (Long) -> Unit,
    private val adapterProvider: () -> BluetoothAdapter? = { BluetoothAdapter.getDefaultAdapter() }
) {
    constructor(
        context: Context,
        scope: CoroutineScope
    ) : this(
        context = context,
        scope = scope,
        clientSocketFactory = { device ->
            @SuppressLint("MissingPermission")
            val rawSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            RealRfcommClientSocket(rawSocket)
        },
        delayFn = { millis -> delay(millis) }
    )

    companion object {
        // Standard SPP UUID compatible with ESP32 BluetoothSerial and Android RFCOMM
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val SERVICE_NAME = "IoTSentinelSPP"
        val RECONNECT_BACKOFF_SECONDS = listOf(1L, 2L, 4L, 8L, 16L)
        const val PERSISTENT_RETRY_INTERVAL_SECONDS = 16L
        private const val PERSISTENT_LOG_EVERY_N_ATTEMPTS = 5
    }

    private data class DetachedResources(
        val writer: PrintWriter?,
        val active: RfcommClientSocket?,
        val pending: RfcommClientSocket?,
        val server: BluetoothServerSocket?
    )

    private val bluetoothAdapter: BluetoothAdapter?
        get() = adapterProvider()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<String> = _incomingMessages.asSharedFlow()

    private val _logFlow = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val logFlow: SharedFlow<String> = _logFlow.asSharedFlow()

    private val sessionLock = Any()
    private val sessionCounter = AtomicLong(0L)

    @Volatile
    private var activeSessionId: Long = 0L

    @Volatile
    private var isManualDisconnect: Boolean = false

    @Volatile
    private var lastClientDevice: BluetoothDevice? = null

    @Volatile
    private var activeSocket: RfcommClientSocket? = null

    @Volatile
    private var pendingClientSocket: RfcommClientSocket? = null

    @Volatile
    private var serverSocket: BluetoothServerSocket? = null

    @Volatile
    private var workerJob: Job? = null

    @Volatile
    private var printWriter: PrintWriter? = null

    val isBluetoothSupported: Boolean
        get() = bluetoothAdapter != null

    val isBluetoothEnabled: Boolean
        get() = bluetoothAdapter?.isEnabled == true

    internal fun getLastConnectedDevice(): BluetoothDevice? = lastClientDevice

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDevice> {
        return try {
            bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Start RFCOMM server to listen for incoming connections from another phone.
     * Server mode does not perform automatic reconnection.
     */
    @SuppressLint("MissingPermission")
    fun startServer() {
        val adapter = bluetoothAdapter
        val previousResources: DetachedResources
        val mySessionId: Long

        synchronized(sessionLock) {
            isManualDisconnect = false
            lastClientDevice = null
            workerJob?.cancel()
            workerJob = null
            mySessionId = sessionCounter.incrementAndGet()
            activeSessionId = mySessionId
            previousResources = detachAllSocketsLocked()
        }
        closeResourcesQuietly(previousResources)

        if (adapter == null || !adapter.isEnabled) {
            synchronized(sessionLock) {
                if (activeSessionId == mySessionId) {
                    _connectionState.value = ConnectionState.ERROR
                }
            }
            scope.launch { _logFlow.emit("Bluetooth no está disponible o habilitado") }
            return
        }

        synchronized(sessionLock) {
            if (activeSessionId != mySessionId) return
            workerJob = scope.launch(Dispatchers.IO) {
                var localServer: BluetoothServerSocket? = null
                try {
                    if (!isSessionActive(mySessionId)) return@launch
                    _connectionState.value = ConnectionState.LISTENING
                    _logFlow.emit("Iniciando servidor RFCOMM SPP... UUID: $SPP_UUID")
                    val server = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SPP_UUID)
                    localServer = server
                    synchronized(sessionLock) {
                        if (!isSessionActive(mySessionId)) {
                            try { server.close() } catch (_: Exception) {}
                            return@launch
                        }
                        serverSocket = server
                    }

                    val rawSocket = server.accept() // Blocks until client connects or timeout/closed
                    synchronized(sessionLock) {
                        if (serverSocket === server) serverSocket = null
                    }
                    try { server.close() } catch (_: Exception) {}
                    localServer = null

                    val wrappedSocket = RealRfcommClientSocket(rawSocket)
                    var accepted = false
                    synchronized(sessionLock) {
                        if (isSessionActive(mySessionId)) {
                            activeSocket = wrappedSocket
                            accepted = true
                        }
                    }
                    if (!accepted) {
                        try { wrappedSocket.close() } catch (_: Exception) {}
                        return@launch
                    }

                    _connectionState.value = ConnectionState.CONNECTED
                    _logFlow.emit("Conexión entrante aceptada de: ${wrappedSocket.remoteDisplayName}")

                    handleSocketIo(wrappedSocket, mySessionId, isClientSession = false)
                } catch (e: Exception) {
                    if (isActive && isSessionActive(mySessionId)) {
                        _connectionState.value = ConnectionState.DISCONNECTED
                        _logFlow.emit("Servidor RFCOMM detenido: ${e.message}")
                    }
                } finally {
                    synchronized(sessionLock) {
                        if (serverSocket === localServer) serverSocket = null
                    }
                    try { localServer?.close() } catch (_: Exception) {}
                }
            }
        }
    }

    /**
     * Connect to a paired device as an RFCOMM client.
     * Uses exponential backoff (1, 2, 4, 8, 16s) and continues retrying every 16s while the client
     * session remains active (both on initial connection failure and unexpected disconnection).
     */
    @SuppressLint("MissingPermission")
    fun connectToDevice(device: BluetoothDevice) {
        val previousResources: DetachedResources
        val mySessionId: Long

        synchronized(sessionLock) {
            isManualDisconnect = false
            lastClientDevice = device
            workerJob?.cancel()
            workerJob = null
            mySessionId = sessionCounter.incrementAndGet()
            activeSessionId = mySessionId
            previousResources = detachAllSocketsLocked()
        }
        closeResourcesQuietly(previousResources)

        synchronized(sessionLock) {
            if (activeSessionId != mySessionId) return
            workerJob = scope.launch(Dispatchers.IO) {
                val devName = safeDeviceName(device)
                var currentSocket: RfcommClientSocket? = attemptClientConnect(
                    device = device,
                    devName = devName,
                    sessionId = mySessionId,
                    isRetry = false,
                    emitFailureLog = true
                )

                while (isActive && isSessionActive(mySessionId)) {
                    if (currentSocket == null) {
                        val targetDevice = lastClientDevice ?: break
                        currentSocket = runReconnectLoop(targetDevice, mySessionId)
                        if (currentSocket == null || !isActive || !isSessionActive(mySessionId)) {
                            break
                        }
                    }

                    val shouldReconnect = handleSocketIo(
                        socket = currentSocket,
                        sessionId = mySessionId,
                        isClientSession = true
                    )
                    currentSocket = null

                    if (!shouldReconnect || !isActive || !isSessionActive(mySessionId)) {
                        break
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        return try {
            device.name ?: device.address
        } catch (_: Exception) {
            device.address ?: "Dispositivo RFCOMM"
        }
    }

    private fun isSessionActive(sessionId: Long): Boolean {
        return !isManualDisconnect && activeSessionId == sessionId
    }

    @SuppressLint("MissingPermission")
    private suspend fun attemptClientConnect(
        device: BluetoothDevice,
        devName: String,
        sessionId: Long,
        isRetry: Boolean,
        emitFailureLog: Boolean = true
    ): RfcommClientSocket? {
        if (!isSessionActive(sessionId)) return null
        _connectionState.value = ConnectionState.CONNECTING
        if (!isRetry) {
            _logFlow.emit("Conectando a dispositivo: $devName...")
        }

        var candidateSocket: RfcommClientSocket? = null
        return try {
            // Cancel discovery before connecting as it slows down connection
            try { bluetoothAdapter?.cancelDiscovery() } catch (_: Exception) {}

            val socket = clientSocketFactory(device)
            candidateSocket = socket
            synchronized(sessionLock) {
                if (!isSessionActive(sessionId)) {
                    try { socket.close() } catch (_: Exception) {}
                    return null
                }
                pendingClientSocket = socket
            }

            socket.connect() // Blocks on Dispatchers.IO

            var accepted = false
            synchronized(sessionLock) {
                if (pendingClientSocket === socket) pendingClientSocket = null
                if (isSessionActive(sessionId)) {
                    activeSocket = socket
                    accepted = true
                }
            }

            if (!accepted) {
                try { socket.close() } catch (_: Exception) {}
                return null
            }

            _connectionState.value = ConnectionState.CONNECTED
            if (isRetry) {
                _logFlow.emit("Reconexión RFCOMM exitosa con $devName")
            } else {
                _logFlow.emit("Conectado exitosamente con $devName")
            }
            socket
        } catch (e: CancellationException) {
            synchronized(sessionLock) {
                if (pendingClientSocket === candidateSocket) pendingClientSocket = null
                if (activeSocket === candidateSocket) activeSocket = null
            }
            try { candidateSocket?.close() } catch (_: Exception) {}
            throw e
        } catch (e: Exception) {
            synchronized(sessionLock) {
                if (pendingClientSocket === candidateSocket) pendingClientSocket = null
                if (activeSocket === candidateSocket) activeSocket = null
            }
            try { candidateSocket?.close() } catch (_: Exception) {}

            if (isSessionActive(sessionId) && emitFailureLog) {
                if (isRetry) {
                    _logFlow.emit("Intento de reconexión fallido con $devName: ${e.message}")
                } else {
                    _logFlow.emit("Fallo de conexión RFCOMM: ${e.message}")
                }
            }
            null
        }
    }

    private suspend fun runReconnectLoop(
        device: BluetoothDevice,
        sessionId: Long
    ): RfcommClientSocket? {
        val devName = safeDeviceName(device)
        _logFlow.emit("Iniciando reconexión automática RFCOMM persistente con $devName...")

        var attempt = 0
        while (currentCoroutineContext().isActive && isSessionActive(sessionId)) {
            attempt++
            val backoffSeconds = if (attempt <= RECONNECT_BACKOFF_SECONDS.size) {
                RECONNECT_BACKOFF_SECONDS[attempt - 1]
            } else {
                PERSISTENT_RETRY_INTERVAL_SECONDS
            }

            _connectionState.value = ConnectionState.CONNECTING
            val shouldLogAttempt = attempt <= RECONNECT_BACKOFF_SECONDS.size ||
                attempt == RECONNECT_BACKOFF_SECONDS.size + 1 ||
                attempt % PERSISTENT_LOG_EVERY_N_ATTEMPTS == 0

            if (shouldLogAttempt) {
                if (attempt <= RECONNECT_BACKOFF_SECONDS.size) {
                    _logFlow.emit("Reintento RFCOMM #$attempt en ${backoffSeconds}s con $devName...")
                } else if (attempt == RECONNECT_BACKOFF_SECONDS.size + 1) {
                    _logFlow.emit("Dispositivo $devName ocupado o no disponible; continuando reintentos cada ${PERSISTENT_RETRY_INTERVAL_SECONDS}s (intento #$attempt)...")
                } else {
                    _logFlow.emit("Esperando disponibilidad de $devName (reintento #$attempt, cada ${PERSISTENT_RETRY_INTERVAL_SECONDS}s)...")
                }
            }

            delayFn(backoffSeconds * 1000L)

            if (!currentCoroutineContext().isActive || !isSessionActive(sessionId)) return null

            val reconnected = attemptClientConnect(
                device = device,
                devName = devName,
                sessionId = sessionId,
                isRetry = true,
                emitFailureLog = attempt <= RECONNECT_BACKOFF_SECONDS.size
            )
            if (reconnected != null) {
                return reconnected
            }
        }
        return null
    }

    private suspend fun handleSocketIo(
        socket: RfcommClientSocket,
        sessionId: Long,
        isClientSession: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        var localWriter: PrintWriter? = null
        var unexpectedLoss = false
        try {
            val writer = PrintWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8), true)
            localWriter = writer
            synchronized(sessionLock) {
                if (!isSessionActive(sessionId) || activeSocket !== socket) {
                    return@withContext false
                }
                printWriter = writer
            }

            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))

            while (isActive && isSessionActive(sessionId) && socket.isConnected) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) {
                    _incomingMessages.emit(line)
                }
            }
            if (isSessionActive(sessionId)) {
                unexpectedLoss = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSessionActive(sessionId)) {
                unexpectedLoss = true
                _logFlow.emit("Lectura RFCOMM finalizada: ${e.message}")
            }
        } finally {
            synchronized(sessionLock) {
                if (printWriter === localWriter) {
                    printWriter = null
                }
                if (activeSocket === socket) {
                    activeSocket = null
                }
            }
            try { localWriter?.close() } catch (_: Exception) {}
            try { socket.close() } catch (_: Exception) {}

            if (isSessionActive(sessionId) && unexpectedLoss) {
                _connectionState.value = ConnectionState.CONNECTION_LOST
                _logFlow.emit("Conexión RFCOMM perdida")
            }
        }
        return@withContext unexpectedLoss && isClientSession && isSessionActive(sessionId)
    }

    /**
     * Transmit a newline-delimited message over the active socket.
     */
    suspend fun sendMessage(message: String): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            val writer = printWriter
            val socket = activeSocket
            if (writer != null && socket != null && socket.isConnected && _connectionState.value == ConnectionState.CONNECTED) {
                writer.println(message)
                writer.flush()
                if (writer.checkError()) {
                    _logFlow.emit("Error al escribir en el socket RFCOMM")
                    false
                } else {
                    true
                }
            } else {
                false
            }
        } catch (e: Exception) {
            _logFlow.emit("Error al enviar mensaje RFCOMM: ${e.message}")
            false
        }
    }

    fun disconnect() {
        val socketsToClose = synchronized(sessionLock) {
            isManualDisconnect = true
            sessionCounter.incrementAndGet().also { activeSessionId = it }
            val job = workerJob
            workerJob = null
            job?.cancel()
            detachAllSocketsLocked()
        }
        closeResourcesQuietly(socketsToClose)
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    private fun detachAllSocketsLocked(): DetachedResources {
        val resources = DetachedResources(
            writer = printWriter,
            active = activeSocket,
            pending = pendingClientSocket,
            server = serverSocket
        )
        printWriter = null
        activeSocket = null
        pendingClientSocket = null
        serverSocket = null
        return resources
    }

    private fun closeResourcesQuietly(res: DetachedResources) {
        try { res.writer?.close() } catch (_: Exception) {}
        try { res.pending?.close() } catch (_: Exception) {}
        try { res.active?.close() } catch (_: Exception) {}
        try { res.server?.close() } catch (_: Exception) {}
    }
}

