package com.example.ui.mqtt

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.network.MqttConnectionStatus
import com.example.data.network.MqttTelemetryData
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.RedAlert
import kotlinx.coroutines.delay

/**
 * Reusable Telemetry Card for IoT Sentinel (ESP32 via MQTT).
 * Complies with requirement 5:
 * - Real-time temperature (°C) and humidity (%)
 * - ESP32 reported status ('st') with red alert indicator or normal theme
 * - Reception timestamp and real-time updating elapsed time counter ("Hace Xs")
 * - Source topic display
 * - Empty state showing "Esperando primera telemetría MQTT…" (no false zeros)
 * - Retains last reading when messages stop, cleanly separating data age from connection status.
 */
@Composable
fun TarjetaTelemetria(
    telemetry: MqttTelemetryData?,
    topic: String,
    connectionStatus: MqttConnectionStatus,
    modifier: Modifier = Modifier
) {
    // Real-time ticking counter: updates every second to calculate elapsed time
    var currentClockMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(telemetry?.timestamp) {
        while (true) {
            delay(1000L)
            currentClockMillis = System.currentTimeMillis()
        }
    }

    val hasTelemetry = telemetry != null
    val isAlert = telemetry?.isAlert == true

    // Infinite pulsing animation for alert state
    val infiniteTransition = rememberInfiniteTransition(label = "alert_pulse")
    val alertAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alert_alpha"
    )

    val cardBorderColor by animateColorAsState(
        targetValue = when {
            isAlert -> RedAlert
            hasTelemetry -> EmeraldAccent.copy(alpha = 0.4f)
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
        },
        label = "border_color"
    )

    val cardContainerColor = when {
        isAlert -> RedAlert.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surface
    }

    // Format elapsed time cleanly
    val elapsedSeconds: Long? = if (telemetry != null) {
        maxOf(0L, (currentClockMillis - telemetry.timestamp) / 1000L)
    } else null

    val elapsedText: String = when {
        elapsedSeconds == null -> "Sin datos"
        elapsedSeconds < 5L -> "Hace unos segundos"
        elapsedSeconds < 60L -> "Hace ${elapsedSeconds}s"
        elapsedSeconds < 3600L -> "Hace ${elapsedSeconds / 60}m ${elapsedSeconds % 60}s"
        else -> "Hace ${elapsedSeconds / 3600}h ${(elapsedSeconds % 3600) / 60}m"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tarjeta_telemetria_root"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        border = BorderStroke(if (isAlert) 2.dp else 1.dp, cardBorderColor)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            // --- Header: Sensor Title, Source Badge & Status Indicator ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (isAlert) RedAlert.copy(alpha = 0.2f) else CyanAccent.copy(alpha = 0.15f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isAlert) Icons.Default.Warning else Icons.Default.Sensors,
                            contentDescription = "Telemetría ESP32",
                            tint = if (isAlert) RedAlert else CyanAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Telemetría ESP32",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Lecturas en tiempo real vía MQTT",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Origin Pill
                Surface(
                    color = if (hasTelemetry) CyanAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "ESP32 / MQTT REAL",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasTelemetry) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // --- Source Topic Banner ---
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tópico:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = topic.ifBlank { "inacap/ti3042/dupla_GS/telemetria" },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = CyanAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // --- Central Telemetry Content ---
            if (!hasTelemetry) {
                // Empty state: Explicitly "Esperando primera telemetría MQTT…" (no fake 0 values)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            RoundedCornerShape(14.dp)
                        )
                        .padding(24.dp)
                        .testTag("tarjeta_telemetria_esperando"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.CloudSync,
                            contentDescription = null,
                            tint = CyanAccent.copy(alpha = 0.7f),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Esperando primera telemetría MQTT…",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (connectionStatus == MqttConnectionStatus.CONNECTED) {
                                "Conectado a HiveMQ. A la espera de que el ESP32 publique en el tópico."
                            } else {
                                "Presione «Conectar» para iniciar la suscripción al broker."
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Temp: -- °C",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Humedad: -- %",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                // Real Received Data: Large and legible cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Temperature Card (Large Metric)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tarjeta_telemetria_temp")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Thermostat,
                                    contentDescription = "Temperatura",
                                    tint = if (isAlert || (telemetry?.temperature ?: 0.0) > 30.0) RedAlert else EmeraldAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Temperatura",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            val tempText = telemetry?.temperature?.let { "%.1f".format(it) } ?: "--"
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = tempText,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isAlert || (telemetry?.temperature ?: 0.0) > 30.0) RedAlert else EmeraldAccent
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "°C",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                        }
                    }

                    // Humidity Card (Large Metric)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tarjeta_telemetria_hum")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.WaterDrop,
                                    contentDescription = "Humedad Relativa",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Humedad Relativa",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            val humText = telemetry?.humidity?.let { "%.1f".format(it) } ?: "--"
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = humText,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = CyanAccent
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "%",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // --- ESP32 Status ('st') Badge Row ---
                Surface(
                    color = if (isAlert) RedAlert.copy(alpha = 0.18f) else EmeraldAccent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isAlert) RedAlert else EmeraldAccent.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tarjeta_telemetria_st")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isAlert) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "Alerta",
                                    tint = RedAlert,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .alpha(alertAlpha)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Normal",
                                    tint = EmeraldAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Estado ESP32 (st):",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = (telemetry?.status ?: "normal").uppercase(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isAlert) RedAlert else EmeraldAccent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Reception Timestamps & Real-Time Elapsed Counter ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Last Reception Timestamp
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = "Hora",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (telemetry != null) "Hora: ${telemetry.formattedTime}" else "Hora: --:--:--",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Elapsed Time Counter (Ticking in Real Time)
                Surface(
                    color = when {
                        elapsedSeconds == null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        elapsedSeconds > 30L -> AmberWarning.copy(alpha = 0.2f)
                        else -> EmeraldAccent.copy(alpha = 0.15f)
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = elapsedText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = when {
                            elapsedSeconds == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            elapsedSeconds > 30L -> AmberWarning
                            else -> EmeraldAccent
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Note when messages stop arriving but connection is active
            if (hasTelemetry && (elapsedSeconds ?: 0L) > 20L) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Última lectura conservada (${elapsedText}). Sin nuevas publicaciones del nodo.",
                        fontSize = 10.sp,
                        color = AmberWarning
                    )
                }
            }
        }
    }
}
