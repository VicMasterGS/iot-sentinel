package com.example.ui.mqtt

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.network.MqttConfig
import com.example.data.network.MqttConnectionStatus
import com.example.data.network.MqttTelemetryData
import com.example.ui.main.IoTViewModel
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.RedAlert

@Composable
fun MqttScreen(
    viewModel: IoTViewModel,
    modifier: Modifier = Modifier
) {
    val mqttState by viewModel.mqttUiState.collectAsState()
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current

    // Editable form state initialized with persisted config
    var hostInput by remember(mqttState.config.brokerHost) { mutableStateOf(mqttState.config.brokerHost) }
    var portInput by remember(mqttState.config.brokerPort) { mutableStateOf(mqttState.config.brokerPort.toString()) }
    var topicInput by remember(mqttState.config.topic) { mutableStateOf(mqttState.config.topic) }
    var selectedQos by remember(mqttState.config.qos) { mutableStateOf(mqttState.config.qos) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showConfigSection by remember { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // --- 1. Header Banner & HiveMQ Status ---
        MqttHeaderCard(
            status = mqttState.connectionStatus,
            activeTopic = mqttState.activeTopic,
            brokerUri = mqttState.config.serverUri,
            clientId = mqttState.config.clientId,
            totalReceived = mqttState.totalMessagesReceived
        )

        // --- 2. Live Telemetry Monitor Card (Reusable TarjetaTelemetria) ---
        TarjetaTelemetria(
            telemetry = mqttState.lastTelemetry,
            topic = mqttState.activeTopic.ifBlank { mqttState.config.topic },
            connectionStatus = mqttState.connectionStatus
        )

        // --- 3. Configuration & Connection Controls ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mqtt_config_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Configuración",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Parámetros de Conexión MQTT",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    OutlinedButton(
                        onClick = { showConfigSection = !showConfigSection },
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                        modifier = Modifier.testTag("toggle_mqtt_config_btn")
                    ) {
                        Text(
                            text = if (showConfigSection) "Ocultar" else "Editar",
                            fontSize = 12.sp
                        )
                    }
                }

                AnimatedVisibility(visible = showConfigSection) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Info Note
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Conexión TCP directa al broker público de HiveMQ sin autenticación (puerto 1883). Compatible con ESP32.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Host
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = {
                                hostInput = it
                                validationError = null
                            },
                            label = { Text("Broker Host") },
                            placeholder = { Text("broker.hivemq.com") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mqtt_host_input"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )

                        // Port
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = {
                                portInput = it
                                validationError = null
                            },
                            label = { Text("Puerto TCP") },
                            placeholder = { Text("1883") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mqtt_port_input"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )

                        // Topic
                        OutlinedTextField(
                            value = topicInput,
                            onValueChange = {
                                topicInput = it
                                validationError = null
                            },
                            label = { Text("Tópico de Suscripción") },
                            placeholder = { Text("inacap/ti3042/dupla_GS/telemetria") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mqtt_topic_input"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )

                        // QoS selector
                        Column {
                            Text(
                                text = "Nivel de Calidad de Servicio (QoS):",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(0, 1, 2).forEach { qosVal ->
                                    FilterChip(
                                        selected = selectedQos == qosVal,
                                        onClick = { selectedQos = qosVal },
                                        label = {
                                            Text(
                                                text = when (qosVal) {
                                                    0 -> "QoS 0 (Predeterminado)"
                                                    1 -> "QoS 1"
                                                    else -> "QoS 2"
                                                },
                                                fontSize = 11.sp
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("mqtt_qos_chip_$qosVal")
                                    )
                                }
                            }
                        }

                        // Client ID display
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Client ID único generado:",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = mqttState.config.clientId.ifBlank { "Auto-generado" },
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        // Validation Error display
                        if (validationError != null) {
                            Text(
                                text = validationError ?: "",
                                color = RedAlert,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.testTag("mqtt_validation_error")
                            )
                        }

                        if (mqttState.errorMessage != null && mqttState.connectionStatus == MqttConnectionStatus.ERROR) {
                            Text(
                                text = mqttState.errorMessage ?: "",
                                color = RedAlert,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // Controls: Conectar, Desconectar, Restaurar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Connect Button
                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    // Validation
                                    val trimmedHost = hostInput.trim()
                                    val parsedPort = portInput.trim().toIntOrNull()
                                    val trimmedTopic = topicInput.trim()

                                    if (trimmedHost.isEmpty()) {
                                        validationError = "El host del broker no puede estar vacío."
                                        return@Button
                                    }
                                    if (parsedPort == null || parsedPort !in 1..65535) {
                                        validationError = "El puerto TCP debe ser un número válido entre 1 y 65535."
                                        return@Button
                                    }
                                    if (trimmedTopic.isEmpty()) {
                                        validationError = "El tópico de suscripción no puede estar vacío."
                                        return@Button
                                    }

                                    validationError = null
                                    viewModel.updateMqttConfig(trimmedHost, parsedPort, trimmedTopic, selectedQos)
                                    viewModel.connectMqtt()
                                },
                                enabled = mqttState.connectionStatus != MqttConnectionStatus.CONNECTING &&
                                        mqttState.connectionStatus != MqttConnectionStatus.RECONNECTING &&
                                        mqttState.connectionStatus != MqttConnectionStatus.CONNECTED,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldAccent,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mqtt_connect_btn")
                            ) {
                                if (mqttState.isConnecting || mqttState.connectionStatus == MqttConnectionStatus.RECONNECTING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.Black
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (mqttState.connectionStatus == MqttConnectionStatus.RECONNECTING) "Reconectando..." else "Conectando...",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Conectar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            // Disconnect Button
                            Button(
                                onClick = { viewModel.disconnectMqtt() },
                                enabled = mqttState.connectionStatus == MqttConnectionStatus.CONNECTED ||
                                        mqttState.connectionStatus == MqttConnectionStatus.CONNECTING ||
                                        mqttState.connectionStatus == MqttConnectionStatus.RECONNECTING,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RedAlert,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mqtt_disconnect_btn")
                            ) {
                                Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Desconectar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Restore Defaults Button
                        OutlinedButton(
                            onClick = {
                                hostInput = MqttConfig.DEFAULT_BROKER_HOST
                                portInput = MqttConfig.DEFAULT_BROKER_PORT.toString()
                                topicInput = MqttConfig.DEFAULT_TOPIC
                                selectedQos = MqttConfig.DEFAULT_QOS
                                validationError = null
                                viewModel.restoreMqttDefaults()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mqtt_restore_defaults_btn")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar valores predeterminados (HiveMQ)", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // --- 4. Telemetry History (Last received packets) ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mqtt_history_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Historial Reciente de Telemetría ESP32",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (mqttState.telemetryHistory.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.clearMqttHistory() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Limpiar historial MQTT",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (mqttState.telemetryHistory.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "No hay registros recibidos aún.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Los paquetes JSON emitidos por el ESP32 aparecerán aquí.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        mqttState.telemetryHistory.take(8).forEachIndexed { idx, item ->
                            MqttHistoryRow(item = item, index = idx)
                        }
                    }
                }
            }
        }

        // --- 5. Real-Time MQTT Event Log Console ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mqtt_logs_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Consola de Diagnóstico MQTT",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = { viewModel.clearMqttLogs() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Limpiar consola",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .background(Color(0xFF0D1117), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (mqttState.logs.isEmpty()) {
                        Text(
                            text = "A la espera de eventos de conexión...",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color.Gray
                        )
                    } else {
                        Column {
                            mqttState.logs.forEach { logLine ->
                                Text(
                                    text = logLine,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = when {
                                        logLine.contains("Error", ignoreCase = true) || logLine.contains("Fallo", ignoreCase = true) -> RedAlert
                                        logLine.contains("exitosamente", ignoreCase = true) || logLine.contains("Conectado", ignoreCase = true) -> EmeraldAccent
                                        logLine.contains("recibido", ignoreCase = true) -> CyanAccent
                                        else -> Color(0xFFC9D1D9)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MqttHeaderCard(
    status: MqttConnectionStatus,
    activeTopic: String,
    brokerUri: String,
    clientId: String,
    totalReceived: Int
) {
    val statusColor by animateColorAsState(
        targetValue = when (status) {
            MqttConnectionStatus.CONNECTED -> EmeraldAccent
            MqttConnectionStatus.CONNECTING, MqttConnectionStatus.RECONNECTING -> AmberWarning
            MqttConnectionStatus.CONNECTION_LOST -> AmberWarning
            MqttConnectionStatus.ERROR -> RedAlert
            MqttConnectionStatus.DISCONNECTED -> Color.Gray
        },
        label = "status_color"
    )

    val statusText = when (status) {
        MqttConnectionStatus.CONNECTED -> "CONECTADO A HIVEMQ"
        MqttConnectionStatus.CONNECTING -> "CONECTANDO AL BROKER..."
        MqttConnectionStatus.RECONNECTING -> "RECONECTANDO A HIVEMQ..."
        MqttConnectionStatus.CONNECTION_LOST -> "CONEXIÓN PERDIDA"
        MqttConnectionStatus.ERROR -> "ERROR DE CONEXIÓN"
        MqttConnectionStatus.DISCONNECTED -> "DESCONECTADO"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mqtt_header_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }

                Surface(
                    color = statusColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "$totalReceived msgs",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Broker URI & Active Topic
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Servidor:",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = brokerUri,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1.2f)) {
                    Text(
                        text = "Tópico Activo:",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = activeTopic.ifBlank { "Sin suscripción activa" },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (activeTopic.isNotBlank()) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MqttHistoryRow(
    item: MqttTelemetryData,
    index: Int
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mqtt_history_item_$index")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.temperature?.let { "%.1f°C".format(it) } ?: "--",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if ((item.temperature ?: 0.0) > 30.0) AmberWarning else EmeraldAccent
                    )
                    Text(
                        text = "  |  ",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = item.humidity?.let { "%.1f%%".format(it) } ?: "--",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent
                    )
                }
                Text(
                    text = item.formattedTime,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                color = if (item.isAlert) RedAlert.copy(alpha = 0.2f) else EmeraldAccent.copy(alpha = 0.2f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = item.status.uppercase(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (item.isAlert) RedAlert else EmeraldAccent,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
