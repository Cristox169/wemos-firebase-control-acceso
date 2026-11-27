/*
  Autoverificación del núcleo ESP8266 (Wemos D1 mini)
  ===================================================
  Comprueba, sin WiFi ni sensores, que:
    1) HMAC-SHA256 genera la firma esperada de una trama conocida.
    2) LittleFS puede escribir, leer y borrar la cola local.
    3) La placa informa su chip y memoria libre.

  Vector de prueba (misma clave y formato que la app):
    clave    = CAMBIA_ESTA_CLAVE_2026
    mensaje  = 1|PING|{}|1700000000
    firma16  = 9a77f9162ac9e347

  Cargar en la placa y abrir el monitor serie a 115200 baudios.
  Resultado esperado: "RESULTADO|OK".
*/

#include <LittleFS.h>
#include <bearssl/bearssl_hmac.h>

const char* CLAVE_PRUEBA = "CAMBIA_ESTA_CLAVE_2026";
const char* MENSAJE_PRUEBA = "1|PING|{}|1700000000";
const char* FIRMA_ESPERADA = "9a77f9162ac9e347";

String hex16(const uint8_t* datos, size_t n) {
  static const char* hx = "0123456789abcdef";
  String s;
  for (size_t i = 0; i < 8 && i < n; i++) {
    s += hx[(datos[i] >> 4) & 0x0F];
    s += hx[datos[i] & 0x0F];
  }
  return s;
}

String firma(const String& mensaje) {
  uint8_t salida[32];
  br_hmac_key_context kc;
  br_hmac_key_init(&kc, &br_sha256_vtable, CLAVE_PRUEBA, strlen(CLAVE_PRUEBA));
  br_hmac_context hc;
  br_hmac_init(&hc, &kc, 0);
  br_hmac_update(&hc, mensaje.c_str(), mensaje.length());
  br_hmac_out(&hc, salida);
  return hex16(salida, sizeof(salida));
}

bool probarLittleFs() {
  if (!LittleFS.begin()) {
    Serial.println(F("FS|FAIL no se pudo montar LittleFS"));
    return false;
  }
  const char* ruta = "/autoverificacion.txt";
  File escritura = LittleFS.open(ruta, "w");
  if (!escritura) {
    Serial.println(F("FS|FAIL no se pudo abrir para escritura"));
    return false;
  }
  escritura.println(F("cola-de-prueba"));
  escritura.close();

  File lectura = LittleFS.open(ruta, "r");
  if (!lectura) {
    Serial.println(F("FS|FAIL no se pudo abrir para lectura"));
    return false;
  }
  String linea = lectura.readStringUntil('\n');
  linea.trim();
  lectura.close();
  LittleFS.remove(ruta);

  bool ok = linea == "cola-de-prueba";
  Serial.print(F("FS|")); Serial.println(ok ? F("OK") : F("FAIL"));
  return ok;
}

void setup() {
  Serial.begin(115200);
  delay(400);

  Serial.println();
  Serial.println(F("AUTOVERIFICACION|Wemos D1 mini"));
  Serial.print(F("CHIP|")); Serial.println(ESP.getChipId(), HEX);
  Serial.print(F("FLASH|")); Serial.println(ESP.getFlashChipSize());
  Serial.print(F("RAM_LIBRE|")); Serial.println(ESP.getFreeHeap());

  String obtenida = firma(MENSAJE_PRUEBA);
  bool hmacOk = obtenida == FIRMA_ESPERADA;
  Serial.print(F("HMAC|")); Serial.print(obtenida);
  Serial.print('|'); Serial.println(hmacOk ? F("OK") : F("FAIL"));

  bool fsOk = probarLittleFs();

  Serial.print(F("RESULTADO|"));
  Serial.println((hmacOk && fsOk) ? F("OK") : F("REVISAR"));
}

void loop() {
  delay(1000);
}