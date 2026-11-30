
#include "BluetoothSerial.h"
#include "DHT.h"

// -----------------------------
// Configuracion de hardware
// -----------------------------
#define DHT_PIN 4
#define DHT_TYPE DHT11
#define LED_PIN 27

// -----------------------------
// Bluetooth
// -----------------------------
BluetoothSerial SerialBT;

const char* BT_NAME = "ESP32_Sentinel";

// -----------------------------
// Sensor DHT11
// -----------------------------
DHT dht(DHT_PIN, DHT_TYPE);

unsigned long lastTelemetry = 0;
const unsigned long TELEMETRY_INTERVAL = 2000;

// Buffer de mensajes Bluetooth
String incomingLine = "";

// -----------------------------
// Obtener un campo String JSON
// -----------------------------
String getJsonString(String json, String key) {
  String search = "\"" + key + "\"";

  int position = json.indexOf(search);
  if (position < 0) return "";

  position = json.indexOf(':', position + search.length());
  if (position < 0) return "";

  position++;

  while (position < json.length() &&
         (json[position] == ' ' || json[position] == '\t')) {
    position++;
  }

  if (position >= json.length() || json[position] != '"') {
    return "";
  }

  int endPosition = json.indexOf('"', position + 1);
  if (endPosition < 0) return "";

  return json.substring(position + 1, endPosition);
}

// -----------------------------
// Procesar comandos Android
// -----------------------------
void sendActuatorResponse(String status, String code,
                          String actuator, String action) {
  String json = "{";
  json += "\"type\":\"actuator_response\",";
  json += "\"status\":\"" + status + "\",";
  json += "\"code\":\"" + code + "\",";
  json += "\"actuator\":\"" + actuator + "\",";
  json += "\"action\":\"" + action + "\"";
  json += "}";

  SerialBT.println(json);
  Serial.println("Respuesta enviada: " + json);
}

void receiveBluetoothMessages() {
  while (SerialBT.available()) {
    char incoming = SerialBT.read();

    if (incoming == '\n') {
      if (incomingLine.length() > 0) {
        processBluetoothMessage(incomingLine);
      }

      incomingLine = "";
    }
    else if (incoming != '\r') {
      if (incomingLine.length() < 256) {
        incomingLine += incoming;
      }
      else {
        incomingLine = "";
      }
    }
  }
}

// -----------------------------
// Recibir mensajes Bluetooth
// -----------------------------

void processBluetoothMessage(String message) {
  String type = getJsonString(message, "type");
  String actuator = getJsonString(message, "actuator");
  String action = getJsonString(message, "action");

  // Ignorar mensajes de telemetría del nodo Android
  if (type == "") {
    return;
  }

  // Rechazar tipos de comando desconocidos
  if (type != "actuator_command") {
    sendActuatorResponse("ERR", "ERR_UNKNOWN_CMD",
                         actuator, action);
    return;
  }

  // Validar actuador
  if (actuator != "led") {
    sendActuatorResponse("ERR", "ERR_UNKNOWN_CMD",
                         actuator, action);
    return;
  }

  // Ejecutar comando y confirmar resultado
  if (action == "on") {
    digitalWrite(LED_PIN, HIGH);
    Serial.println("LED ENCENDIDO");

    sendActuatorResponse("ACK", "OK", "led", "on");
  }
  else if (action == "off") {
    digitalWrite(LED_PIN, LOW);
    Serial.println("LED APAGADO");

    sendActuatorResponse("ACK", "OK", "led", "off");
  }
  else {
    sendActuatorResponse("ERR", "ERR_INVALID_VALUE",
                         "led", action);
  }
}


// -----------------------------
// Enviar temperatura y humedad
// -----------------------------
void sendTelemetry() {
  if (!SerialBT.hasClient()) return;

  float temperature = dht.readTemperature();
  float humidity = dht.readHumidity();

  if (isnan(temperature) || isnan(humidity)) {
    Serial.println("Error leyendo DHT11");
    return;
  }

  if (temperature < -40.0 || temperature > 85.0 ||
      humidity < 0.0 || humidity > 100.0) {
    Serial.println("Lectura fuera de rango");
    return;
  }

  String json = "{";
  json += "\"protocolVersion\":1,";
  json += "\"deviceId\":\"ESP32-WROOM-32D\",";
  json += "\"role\":\"sensor\",";
  json += "\"source\":\"REAL\",";
  json += "\"temperatureC\":" + String(temperature, 1) + ",";
  json += "\"humidityPercent\":" + String(humidity, 1) + ",";
  json += "\"mq135Raw\":null,";
  json += "\"airQualityStatus\":\"NORMAL\"";
  json += "}";

  SerialBT.println(json);

  Serial.print("Telemetria enviada: ");
  Serial.println(json);
}

// -----------------------------
// Inicializacion
// -----------------------------
void setup() {
  Serial.begin(115200);

  pinMode(LED_PIN, OUTPUT);
  digitalWrite(LED_PIN, LOW);

  dht.begin();

  Serial.println();
  Serial.println("Iniciando IoT Sentinel ESP32...");

  if (SerialBT.begin(BT_NAME)) {
    Serial.println("Bluetooth SPP iniciado correctamente");
    Serial.println("Nombre: ESP32_Sentinel");
  }
  else {
    Serial.println("ERROR: No se pudo iniciar Bluetooth");
  }
}

// -----------------------------
// Bucle principal
// -----------------------------
void loop() {
  receiveBluetoothMessages();

  unsigned long currentTime = millis();

  if (currentTime - lastTelemetry >= TELEMETRY_INTERVAL) {
    lastTelemetry = currentTime;
    sendTelemetry();
  }

  delay(10);
}
