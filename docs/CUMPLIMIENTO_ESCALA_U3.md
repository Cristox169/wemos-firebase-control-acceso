# Cumplimiento · Escala EVA3 y Guía Unidad 3

Mapeo entre los **14 indicadores** de `Escala de apreciacion eva3 (1).xlsx`
(códigos 3.1.1.1 a 3.1.4.14) y los **6 pasos** de
`TI3042_U3_ES_GUÍA (1).docx`, con la evidencia concreta en este repositorio.

Validación funcional: **noviembre de 2026**, emulador Pixel 8 (API 37) y
servidor TCP de laboratorio `tools/simulador_wemos.js`. El hardware real no
estuvo conectado durante la validación; el firmware se revisó por inspección y
con el sketch de autoverificación.

## A. Indicadores de la escala

| Código | Indicador | Evidencia en el repositorio | Cómo verificarlo |
|---|---|---|---|
| **3.1.1.1** | Verifica si las instrucciones de programación cumplen con los estándares de envío de información segura. | `SecureChannel.kt` firma cada trama con HMAC-SHA256 y compara en tiempo constante; `DeviceLinkManager` rechaza firmas inválidas; el firmware valida con `verificarTrama()`. Firebase solo acepta `https://`. | El simulador imprime `hmac=OK`; al cambiar `DEVICE_KEY` en un extremo, la app muestra rechazo y registra `TRAMA_RECHAZADA`. |
| **3.1.1.2** | Evalúa si los datos enviados y recibidos mantienen su integridad durante el proceso de codificación. | Firma `hmac16` sobre `seq\|TIPO\|payload\|ts`; prueba unitaria con el vector `9a77f9162ac9e347`; cualquier alteración invalida la firma. | `./gradlew testDebugUnitTest` (5/5). Modificar un carácter de una trama y reenviarla: se rechaza. |
| **3.1.1.3** | Implementa mecanismos de reconexión automática en caso de pérdida de conexión con el dispositivo IoT. | `DeviceLinkManager` reintenta con backoff de 1 s a 30 s, heartbeat PING cada 10 s y timeout de 30 s. El firmware ejecuta `WiFi.reconnect()` cada 5 s. | Detener y reiniciar el simulador: la app pasa por `RECONECTANDO` y vuelve a `CONECTADO` sin reiniciar la app. |
| **3.1.1.4** | Evalúa la capacidad de almacenamiento temporal de datos en el dispositivo móvil y en el microcontrolador cuando no haya conexión. | App: `OfflineQueue` (200 por cola) y `TelemetryStore` (2000 muestras). Wemos: `/eventos.ndjson` y `/telemetria.ndjson` en LittleFS, con recorte al superar el límite. | Desconectar la red y generar eventos/telemetría: la cola y el contador de muestras crecen; al reconectar se vacían. |
| **3.1.2.5** | Envía instrucciones mediante comunicación serial desde la aplicación móvil. | `MainActivity.enviarComando()` y `DeviceLinkManager.sendCommand()` construyen tramas `CMD` con `{"cmd":"OPEN"}` etc. Botones ABRIR, CERRAR, AUTO, EMERGENCIA y comando manual. | El simulador registra `rx type=CMD payload={"cmd":"EMERG_ON"}` y la app recibe su `ACK`. |
| **3.1.2.6** | Recibe instrucciones mediante comunicación serial en la aplicación móvil. | `DeviceLinkManager.handleLine()` procesa `PONG`, `TELEMETRIA`, `ACK` y `EVENT`; actualiza métricas, tarjetas y registro de tramas. | La app muestra `[TELEMETRIA]`, `[ACK] #seq confirmado` y el estado `CONECTADO`. Capturas 11–13. |
| **3.1.2.7** | Implementa almacenamiento temporal de datos en la aplicación móvil para sincronización con almacenamiento externo cuando se restablezca la conexión. | `FirebaseSyncManager` mantiene colas `fb_events`, `fb_cmds` y `fb_hist`; cada 2,5 s vacía eventos, comandos e historial y consulta telemetría. `TelemetryStore` conserva las muestras. Botón para borrar colas. | Con URL Firebase válida, el historial y los eventos aparecen en RTDB. Sin red, la cola crece y se drena al volver. |
| **3.1.3.8** | Envía instrucciones mediante comunicación serial desde el microcontrolador. | El firmware emite `TELEMETRIA`, `ACK`, `PONG` y `EVENT` firmados; además imprime líneas `TELEMETRIA\|...` y `EVENT\|...` por el puerto serie. | Monitor serie a 115200 baudios o tramas recibidas en el simulador. |
| **3.1.3.9** | Recibe instrucciones mediante comunicación serial en el microcontrolador. | `atenderLineaTcp()` valida HMAC y `ejecutarComando()` interpreta `OPEN`, `CLOSE`, `AUTO`, `EMERG_ON`, `EMERG_OFF` y `TH`. | Enviar `CMD` desde la app y observar el cambio de servo/LED y el `ACK`. |
| **3.1.3.10** | Evalúa el consumo de energía de los sensores IoT y del dispositivo móvil, optimizando la duración de la batería. | La app pausa los enlaces en `onPause` y los reanuda en `onResume`; heartbeat de 10 s en lugar de sondeo continuo; backoff; telemetría cada 2 s. El Wemos usa `WIFI_MODEM_SLEEP`, `delay(10)` en el bucle y telemetría cada 2 s. | `adb shell dumpsys batterystats` antes/después; con la app en segundo plano no se observan tramas nuevas. |
| **3.1.4.11** | Verifica si la conexión entre la aplicación Android y el dispositivo IoT cumple con los estándares ISO de seguridad. | HMAC en el enlace, PBKDF2 para credenciales, bloqueo tras 3 intentos, auditoría encadenada SHA-256 y TLS en Firebase. Prácticas alineadas con ISO/IEC 27001, **sin certificación**. | Diálogo AUDITORÍA: “Cadena de auditoría: ÍNTEGRA”; captura 07. |
| **3.1.4.12** | Evalúa las medidas implementadas para proteger los datos personales durante la conexión. | El enlace IoT solo transporta distancia, luz, servo, LEDs, modo y estado; no envía credenciales ni datos personales. La auditoría usa el identificador de operador y un detalle acotado. El token Firebase es opcional y no se muestra en la interfaz. | Inspeccionar las tramas del simulador: no aparecen usuarios ni contraseñas. |
| **3.1.4.13** | Implementa un plan de contingencia y continuidad operativa en caso de fallas en la comunicación entre la aplicación móvil y los sensores. | El Wemos conserva la lógica local (sigue midiendo y accionando sin red), guarda eventos y telemetría en LittleFS y los reenvía al reconectar. La app guarda muestras y colas, y se reconecta automáticamente. Existe modo demo. | Apagar el WiFi del Wemos: la barrera sigue funcionando; al volver, los datos pendientes se sincronizan. `docs/CONTINGENCIA.md`. |
| **3.1.4.14** | Asegura la compatibilidad de la aplicación con diferentes versiones de Android y arquitecturas de hardware. | `minSdk 24`, `targetSdk 37`, Kotlin/Java y recursos sin bibliotecas nativas (`.so`). Firebase se consume por REST, sin dependencia de Play Services. | Instalar el mismo APK en API 24 o superior; probado en API 37. No hay ABI específica. |

## B. Pasos de la guía U3

| Paso | Requisito del DOCX | Implementación y evidencia |
|---|---|---|
| **1** | Revisión y corrección del prototipo de la Unidad 1: hardware y código funcional. | El prototipo físico/Tinkercad de la Unidad 1 se conserva como referencia de cableado. Para esta entrega se implementó la variante Wemos D1 mini en `firmware/wemos_firebase/`, con tabla de pines en el README y autoverificación de HMAC/LittleFS en `firmware/esp8266_core_verification/`. El servo, los LEDs, el buzzer y los sensores quedan definidos y probados por inspección. |
| **2** | Revisión y corrección de la app de la Unidad 2: comunicación básica de prueba. | Nueva app Android con login, panel, control, registro y ajustes. El enlace TCP envía PING/CMD y recibe PONG/TELEMETRIA/ACK; el modo DEMO permite verificar la interfaz sin hardware. |
| **3** | Comunicación app ↔ sensores: envío, integridad, reconexión y consumo de energía. | `SecureChannel` (HMAC), `DeviceLinkManager` (backoff, heartbeat, timeout), pausa en segundo plano, `WIFI_MODEM_SLEEP` y telemetría cada 2 s. Indicadores 3.1.1.1–3.1.1.4 y 3.1.3.10. |
| **4** | Comunicación app ↔ actuadores: control remoto, compatibilidad y contingencia. | Comandos `OPEN`, `CLOSE`, `AUTO`, `EMERG_ON`, `EMERG_OFF` y `TH`; el firmware acciona servo, LEDs y buzzer. `minSdk 24`; lógica autónoma y colas offline. Indicadores 3.1.2.5–3.1.2.6 y 3.1.4.13–3.1.4.14. |
| **5** | Funcionalidades restantes: integración y almacenamiento temporal con sincronización externa. | `TelemetryStore` (2000 muestras), `OfflineQueue`, `FirebaseSyncManager` con historial, eventos y comandos; el firmware almacena en LittleFS y reenvía al reconectar. Indicadores 3.1.1.4 y 3.1.2.7. |
| **6** | Verificación del cumplimiento de la escala y de los estándares de seguridad. | Este documento, `PROTOCOLO.md`, `SEGURIDAD.md`, `PRUEBAS.md`, pruebas unitarias y auditoría encadenada visible en la app. |

## C. Evidencia de la validación

- **Compilación:** `BUILD SUCCESSFUL` con AGP 9.3.3, Gradle 9.7.1 y JBR de
  Android Studio.
- **Pruebas unitarias:** 5/5 en `SecureChannelTest` (incluye el vector HMAC
  `9a77f9162ac9e347`).
- **Emulador API 37:** login correcto, intento fallido, bloqueo de 30 s,
  telemetría demo, control de actuadores, umbrales, registro, auditoría
  “ÍNTEGRA” y guardado de configuración.
- **Enlace TCP real:** contra `tools/simulador_wemos.js`, estado `CONECTADO`,
  telemetría firmada, `Tx/Rx` sin pérdida, latencia de 1–2 ms, comando
  `EMERG_ON` con `ACK` y HMAC válido en todas las tramas.
- **Capturas:** `docs/capturas/01-login.png` … `13-tcp-ack.png`.

## D. Límites declarados

- El simulador Node y Firebase son herramientas de laboratorio; no sustituyen
  una auditoría ni una instalación OT real.
- El enlace TCP usa HMAC (integridad y autenticidad), **no cifrado**. Para
  confidencialidad se requiere TLS, VPN o una red aislada.
- `setInsecure()` en el firmware es aceptable solo en laboratorio; en producción
  se debe validar el certificado del servidor.
- Las reglas de Firebase incluidas son una base cerrada, pero el *database
  secret* omite las reglas. Antes de producción use Firebase Authentication.
- **No se declara ninguna certificación ISO.** Solo se aplican prácticas
  alineadas con ISO/IEC 27001.