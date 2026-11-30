# IoT Sentinel — ES3 TI3042

## 1. Información del proyecto

**Nombre:** IoT Sentinel  
**Asignatura:** TI3042  
**Integrante:** Vic  
**Institución:** INACAP

### Problema que aborda
IoT Sentinel busca facilitar la supervisión de variables ambientales y el control remoto de actuadores mediante una aplicación móvil Android conectada a un dispositivo ESP32.

### Funcionalidad principal
El sistema permite:
- Recibir mediciones de temperatura y humedad desde un sensor DHT11.
- Visualizar información de telemetría en la aplicación Android.
- Controlar el encendido y apagado de un LED conectado al ESP32.
- Recibir respuestas de confirmación (ACK) y error (ERR).
- Validar comandos recibidos y rechazar acciones no reconocidas.
- Reconectar automáticamente ante interrupciones de Bluetooth.

### Hardware utilizado
- Placa ESP32-WROOM-32D.
- Sensor DHT11.
- LED.
- Resistencia de 330 Ω.
- Protoboard y cables de conexión.

### Tecnologías
- Android nativo: Kotlin y Jetpack Compose.
- Arduino IDE.
- Bluetooth Classic RFCOMM/SPP.
- Protocolo de intercambio JSON.

## 2. Conexiones del hardware

| Componente | Pin ESP32 |
|---|---|
| DHT11 — DATA | GPIO 4 |
| LED — positivo (con resistencia de 330 Ω) | GPIO 27 |
| DHT11 — alimentación | 3.3 V |
| DHT11 — GND | GND |
| LED — negativo | GND |

El LED utiliza una resistencia de 330 Ω para limitar la corriente.

## 3. Protocolo de comunicación

La comunicación entre Android y ESP32 se realiza mediante Bluetooth Classic RFCOMM/SPP.

**UUID del servicio:**

`00001101-0000-1000-8000-00805F9B34FB`

Los mensajes utilizan formato JSON y delimitación por salto de línea (`\n`).

### Comando de ejemplo

```json
{
  "type": "actuator_command",
  "actuator": "led",
  "action": "on"
}
```

Las acciones admitidas son:
- `on`: encender LED.
- `off`: apagar LED.

### Respuesta ACK

```json
{
  "type": "actuator_response",
  "status": "ACK",
  "code": "OK",
  "actuator": "led",
  "action": "on"
}
```

### Respuestas ERR

- `ERR_UNKNOWN_CMD`: comando o actuador no reconocido.
- `ERR_INVALID_VALUE`: valor de acción no permitido.

El firmware descarta mensajes de más de 256 caracteres y procesa los mensajes completos al recibir el delimitador de línea. La implementación utiliza un analizador JSON simplificado, por lo que no constituye una validación completa de todas las estructuras JSON posibles.

## 4. Seguridad

La aplicación incorpora mecanismos de protección para las credenciales y la sesión:

- Derivación de contraseñas mediante PBKDF2-HMAC-SHA256 con 65.536 iteraciones.
- Cifrado AES-GCM de 256 bits mediante Android Keystore.
- Deshabilitación de copias de seguridad de la aplicación (`allowBackup=false`).
- Permisos Bluetooth limitados según la versión de Android.

Las credenciales no deben almacenarse en texto plano ni incluirse en el repositorio.

Estas medidas se relacionan con los principios de confidencialidad, integridad y protección de la información considerados en la familia ISO/IEC 27000.

**Limitación:** estas medidas no implican que el protocolo Bluetooth tenga autenticación propia a nivel de aplicación ni que todos los mensajes estén cifrados de extremo a extremo.

## 5. Datos personales

El sistema utiliza credenciales de acceso para gestionar la sesión de la aplicación.

La comunicación de telemetría incluye mediciones ambientales y datos de identificación del dispositivo. Los comandos de control contienen el tipo de comando, el actuador y la acción solicitada.

No se deben transmitir contraseñas ni información personal innecesaria mediante el protocolo de control del ESP32.

## 6. Reconexión y contingencia

La aplicación incorpora reconexión automática para el modo cliente Bluetooth RFCOMM.

El mecanismo utiliza espera progresiva:
- 1 segundo.
- 2 segundos.
- 4 segundos.
- 8 segundos.
- 16 segundos.

Después de los primeros cinco intentos, continúa reintentando cada 16 segundos mientras la sesión permanezca activa.

La interfaz representa los estados de conexión mediante indicadores visuales.

| Situación | Comportamiento esperado |
|---|---|
| Pérdida de Bluetooth | La aplicación inicia los reintentos automáticos. |
| ESP32 reiniciado | La aplicación intenta restablecer la conexión. |
| Aplicación cerrada | La sesión de conexión deja de ejecutarse. |
| Comando inválido | El ESP32 devuelve una respuesta ERR. |
| Lectura inválida del sensor | Se debe evitar presentar la lectura como válida. |

## 7. Almacenamiento y funcionamiento sin conexión

La comunicación principal de telemetría y control se realiza mediante Bluetooth.

**Limitación:** no se declara implementado un mecanismo de almacenamiento offline con sincronización automática mediante Room/SQLite ni almacenamiento persistente de órdenes en memoria flash del ESP32 mediante NVS, Preferences o LittleFS.

## 8. Consumo energético

El prototipo se alimenta mediante USB durante las pruebas.

El consumo depende de la placa ESP32, el sensor DHT11, el LED y la actividad Bluetooth.

No se declara una autonomía de batería, debido a que el prototipo no cuenta con una batería integrada ni se ha realizado una medición de consumo energético total.

## 9. Compatibilidad

**Aplicación Android:**
- `minSdk`: 24.
- `targetSdk`: 36.
- Dispositivo físico probado: Android 10 (API 29).

La compatibilidad con otras versiones y dispositivos debe verificarse mediante pruebas adicionales.

## 10. Instalación y ejecución

### Firmware ESP32
1. Instalar Arduino IDE.
2. Instalar el soporte de placas ESP32.
3. Seleccionar la placa ESP32 Dev Module.
4. Conectar la placa mediante USB.
5. Abrir el archivo del firmware.
6. Compilar y cargar el programa.

### Aplicación Android
1. Abrir el proyecto en Android Studio.
2. Sincronizar Gradle.
3. Compilar la aplicación.
4. Instalar el APK en un dispositivo Android compatible.
5. Activar Bluetooth y conceder los permisos solicitados.
6. Emparejar el dispositivo ESP32 y conectarse desde IoT Sentinel.

### Orden recomendado para la demostración
1. Conectar y alimentar el ESP32.
2. Verificar el funcionamiento del sensor DHT11.
3. Abrir IoT Sentinel.
4. Conectar mediante Bluetooth.
5. Comprobar la recepción de telemetría.
6. Ejecutar comandos de encendido y apagado del LED.
7. Comprobar las respuestas ACK y ERR.
8. Probar la desconexión y reconexión automática.

## 11. Limitaciones conocidas

- La comunicación principal se realiza mediante Bluetooth Classic.
- El procesamiento de JSON en el firmware utiliza un analizador simplificado.
- No se implementó almacenamiento offline con sincronización automática.
- No se implementó persistencia de órdenes en memoria flash del ESP32.
- La validación de compatibilidad se realizó en un dispositivo físico Android 10.
- No se ha determinado la autonomía energética mediante una batería.

