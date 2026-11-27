# WemosFirebase · Control de acceso IoT

Aplicación Android nativa (Kotlin + XML) y firmware para **Wemos D1 mini
(ESP8266)** que controlan una barrera de acceso con servomotor, sensores
HC-SR04 y LDR, enlace TCP autenticado con HMAC-SHA256 y sincronización con
**Firebase Realtime Database** por HTTPS.

Proyecto académico de la asignatura **TI3042 · Aplicaciones Móviles para IoT**
(Unidad 3). El repositorio incluye el código fuente completo, el firmware, la
documentación de cumplimiento y un ZIP descargable.

![Pantalla de inicio de sesión](docs/capturas/01-login.png)

## Características

| Área | Implementación |
|---|---|
| Autenticación local | Usuario `admin`, contraseña derivada con PBKDF2-HMAC-SHA1 (120 000 iteraciones + sal aleatoria). Bloqueo de 30 s tras 3 fallos. |
| Enlace IoT | TCP 8080 contra el Wemos, tramas `seq\|TIPO\|payload\|ts\|hmac16` firmadas con HMAC-SHA256. |
| Comandos | `OPEN`, `CLOSE`, `AUTO`, `EMERG_ON`, `EMERG_OFF`, `TH <distancia> <luz>` y comando manual libre. |
| Telemetría | Distancia, luz, ángulo del servo, LEDs, modo, emergencia, secuencia y marca de tiempo. |
| Salud del enlace | PING/PONG cada 10 s, timeout de 30 s, reconexión con backoff 1 → 30 s, latencia, paquetes Tx/Rx y pérdida. |
| Almacenamiento local | Hasta 2000 muestras NDJSON en el teléfono y cola de comandos/eventos/historial (200 elementos por cola). |
| Firebase | Telemetría, historial, eventos y comandos por REST HTTPS; colas que se vacían al recuperar la conexión. |
| Auditoría | Cadena SHA-256 de eventos de seguridad, con verificación completa desde la app. |
| Modo demo | Simulación interna sin hardware ni red para presentar la app. |
| Compatibilidad | `minSdk 24` (Android 7.0), `targetSdk 37`, sin bibliotecas nativas por ABI. |

### Capturas

| Panel en vivo | Control | Auditoría |
|---|---|---|
| ![Panel](docs/capturas/10-tcp-conectado.png) | ![Control](docs/capturas/04-control.png) | ![Auditoría](docs/capturas/07-auditoria.png) |

Más evidencia en [`docs/capturas/`](docs/capturas/): login, registro de tramas,
ajustes, comando enviado y ACK recibido.

## Estructura del repositorio

```
WemosFirebase/
├── app/                      App Android (Kotlin, ViewBinding, Material 3)
├── firmware/
│   ├── wemos_firebase/       Sketch principal del Wemos D1 mini
│   └── esp8266_core_verification/  Autoverificación de HMAC y LittleFS
├── firebase/database.rules.json    Reglas cerradas para RTDB
├── tools/simulador_wemos.js  Servidor TCP de laboratorio (Node.js)
├── docs/                     Cumplimiento, protocolo, seguridad, pruebas, capturas
├── dist/WemosFirebase.zip    Copia del código fuente para entrega
└── README.md
```

## Requisitos

- Android Studio con JDK 17 o superior (se probó con el JBR de Android Studio).
- Android SDK 37 y un emulador o teléfono con Android 7.0 o superior.
- Para el firmware: Arduino IDE con el core **ESP8266 >= 3.0** y placa
  *LOLIN(WEMOS) D1 R2 & mini*.
- Node.js solo si se desea usar el simulador TCP.

## Puesta en marcha de la app

> **No abra el archivo `.zip` directamente en Android Studio.** Descomprímalo y
> abra la **carpeta** que contiene `settings.gradle.kts`. Si selecciona el ZIP en
> `File > Open`, Android Studio no reconoce el proyecto ni muestra el botón Run.
> Tampoco abra una carpeta que solo contenga otra carpeta: debe ver
> `settings.gradle.kts` al mismo nivel que `app/`, `gradle/` y `build.gradle.kts`.
> Pasos exactos en [`ABRIR_AQUI.txt`](ABRIR_AQUI.txt).

1. Descomprima `WemosFirebase.zip` o use la versión ya preparada
   [`dist/ControlAccesoIoT-EVA3-AndroidStudio.zip`](dist/ControlAccesoIoT-EVA3-AndroidStudio.zip),
   que incluye `local.properties` para este equipo.
2. Android Studio → `File > Open` → seleccione la carpeta `WemosFirebase`.
3. Espere la sincronización de Gradle. Si no aparece Run:
   `File > Sync Project with Gradle Files`.
4. Seleccione el módulo `app` y un emulador o teléfono, y pulse **Run**.
5. Ejecute la configuración `app`.
4. Inicie sesión con **usuario `admin`** y **contraseña `Admin123!`**.
   - La contraseña se guarda derivada, nunca en texto plano.
   - Tras 3 intentos fallidos la cuenta se bloquea 30 segundos.
   - Para una entrega real cambie `DEFAULT_PASSWORD` en
     `app/src/main/java/com/example/wemosfirebase/SecurityManager.kt` y
     reinstale; no existe pantalla de cambio de contraseña.

Compilación por consola:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

APK generado en `app/build/outputs/apk/debug/app-debug.apk`.

## Conexión con el hardware

### Cableado del Wemos D1 mini

| Elemento | Pin Wemos | GPIO | Nota |
|---|---|---|---|
| HC-SR04 TRIG | D1 | 5 | Salida de disparo |
| HC-SR04 ECHO | D2 | 4 | Entrada; use divisor de tensión si el sensor es de 5 V |
| Servomotor | D5 | 14 | Señal PWM; alimente el servo con fuente externa y tierra común |
| LED verde | D6 | 12 | Con resistencia de 220 Ω |
| LED rojo | D7 | 13 | Con resistencia de 220 Ω |
| Pulsador de emergencia | D3 | 0 | `INPUT_PULLUP`; el otro extremo a GND |
| Buzzer | D8 | 15 | Activo o pasivo según el modelo |

### Configurar el firmware

Edite las primeras constantes de
[`firmware/wemos_firebase/wemos_firebase.ino`](firmware/wemos_firebase/wemos_firebase.ino):

```cpp
const char* WIFI_SSID     = "TU_WIFI";
const char* WIFI_PASS     = "TU_CLAVE";
const char* FIREBASE_HOST = "tu-proyecto-default-rtdb.firebaseio.com";
const char* FIREBASE_AUTH = "TU_DATABASE_SECRET";
const char* DEVICE_KEY    = "CAMBIA_ESTA_CLAVE_2026";
```

`DEVICE_KEY` debe coincidir con la clave configurada en la app (Ajustes).
Cargue el sketch y anote la IP que asigna el router; en la app use esa IP y el
puerto `8080`. El firmware sigue operando la barrera sin WiFi y guarda eventos y
telemetría en LittleFS para reenviarlos al reconectar.

Antes de cargar, ejecute el sketch de
[`firmware/esp8266_core_verification`](firmware/esp8266_core_verification/esp8266_core_verification.ino)
si desea comprobar HMAC y LittleFS; debe imprimir `RESULTADO|OK`.

## Probar sin hardware

```bash
node tools/simulador_wemos.js
```

En el emulador de Android, redirija el puerto:

```bash
adb reverse tcp:8080 tcp:8080
```

En **Ajustes** configure host `127.0.0.1`, puerto `8080` y la misma
`DEVICE_KEY`. Pulse **CONECTAR**. El simulador registra las tramas y responde
`PONG`, `ACK` y telemetría firmada.

También puede pulsar **DEMO** para usar el generador interno de telemetría sin
servidor ni red.

## Firebase Realtime Database

La app no necesita `google-services.json`: usa la API REST de RTDB. Cree su
propio proyecto y habilite Realtime Database. En **Ajustes** pegue la URL
`https://<proyecto>-default-rtdb.firebaseio.com` y, si corresponde, el token de
base (`?auth=`). Solo se aceptan URL `https://`.

Estructura:

```
acceso/
  telemetria : {seq, dist, luz, servo, verde, rojo, emerg, modo, ts}
  comandos   : {seq, cmd, dist?, luz?, ts}
  estado     : {ultimoCmdSeq, cmd, ok, ts}
  eventos    : lista push {evento, detalle, ok?, ts, seq?}
  historial  : lista push {seq, dist, luz, servo, verde, rojo, emerg, modo, ts}
```

Aplique [`firebase/database.rules.json`](firebase/database.rules.json): niega
todo por defecto y exige autenticación bajo `acceso`. El *database secret* de
Firebase omite las reglas, por lo que es solo para laboratorio; en producción
use Firebase Authentication y tokens de usuario.

## Arquitectura del enlace

```
┌──────────────────────────┐        TCP 8080 (HMAC-SHA256)        ┌─────────────────────┐
│ App Android              │  PING / CMD / TELEMETRIA / ACK ...   │ Wemos D1 mini       │
│ LoginActivity            │ ◄──────────────────────────────────► │ Servidor TCP        │
│ MainActivity             │                                      │ Servo + HC-SR04+LDR │
│ DeviceLinkManager        │                                      │ LittleFS (offline)  │
│ FirebaseSyncManager ─────┼──── HTTPS REST ──► Firebase RTDB ◄───┼── HTTPS REST ───────┘
└──────────────────────────┘                                      └─────────────────────┘
```

- La app inicia el enlace, envía comandos firmados y valida cada respuesta.
- El Wemos mantiene su lógica local aunque se caiga la red.
- Ambos extremos guardan datos pendientes y los reenvían al reconectar.
- Firebase es el almacenamiento externo opcional de telemetría, historial y
  auditoría.

Detalle de tramas, estados y códigos en [`docs/PROTOCOLO.md`](docs/PROTOCOLO.md).

## Seguridad y límites

- **Integridad y autenticidad:** cada trama TCP lleva HMAC-SHA256 truncado a
  16 hex; una trama alterada se rechaza y se registra el evento.
- **Credenciales:** PBKDF2 con sal aleatoria; comparación en tiempo constante;
  bloqueo temporal; `allowBackup=false`.
- **Auditoría:** cadena SHA-256 verificable desde la app (pantalla Registro →
  AUDITORÍA).
- **Transporte:** Firebase exige HTTPS. El enlace TCP **no cifra** el
  contenido: HMAC protege integridad y autenticidad, no confidencialidad. Para
  datos sensibles use TLS, una red aislada o una VPN.
- El firmware usa `setInsecure()` en la demostración. En producción valide el
  certificado del servidor (huella o CA).
- Las reglas incluidas son una base cerrada; adáptelas a su proyecto y revise
  los permisos antes de publicar.
- **Ningún apartado de este repositorio constituye una certificación ISO.**
  Se siguen buenas prácticas alineadas con ISO/IEC 27001, pero no existe una
  auditoría ni un certificado asociado.

## Documentación

| Documento | Contenido |
|---|---|
| [`docs/CUMPLIMIENTO_ESCALA_U3.md`](docs/CUMPLIMIENTO_ESCALA_U3.md) | Mapa de los 14 indicadores de la escala y los 6 pasos de la guía, con evidencia y prueba reproducible. |
| [`docs/PROTOCOLO.md`](docs/PROTOCOLO.md) | Formato de tramas, comandos, estados, timeouts y ejemplos. |
| [`docs/SEGURIDAD.md`](docs/SEGURIDAD.md) | Modelo de amenazas, controles implementados y límites declarados. |
| [`docs/CONTINGENCIA.md`](docs/CONTINGENCIA.md) | Operación sin red, colas, reconexión y recuperación. |
| [`docs/PRUEBAS.md`](docs/PRUEBAS.md) | Pruebas unitarias, de emulador y de enlace TCP con resultados. |
| [`docs/GUIA_RAPIDA.md`](docs/GUIA_RAPIDA.md) | Puesta en marcha paso a paso para la demostración. |

## Pruebas realizadas

- `./gradlew assembleDebug testDebugUnitTest` → compilación correcta y 5/5
  pruebas de `SecureChannelTest`.
- Emulador Pixel 8 (API 37): login, intento fallido, bloqueo de 30 s, panel,
  control, registro, auditoría y ajustes.
- Enlace real contra `tools/simulador_wemos.js`: estado `CONECTADO`,
  telemetría firmada, `Tx/Rx` sin pérdidas, comando `EMERG_ON` confirmado con
  `ACK` y HMAC válido en todas las tramas.
- Capturas en [`docs/capturas/`](docs/capturas/).

## Entrega

- [`dist/WemosFirebase.zip`](dist/WemosFirebase.zip): código fuente portable.
- [`dist/ControlAccesoIoT-EVA3-AndroidStudio.zip`](dist/ControlAccesoIoT-EVA3-AndroidStudio.zip):
  el mismo código con `local.properties` para abrir y ejecutar directamente en
  este equipo.
- [`dist/WemosFirebase-debug.apk`](dist/WemosFirebase-debug.apk): APK ya
  compilado para instalar sin Android Studio.

Los ZIP incluyen la app, el firmware, las reglas, el simulador, la documentación
y las capturas; excluyen artefactos de compilación y credenciales.

---

Proyecto académico TI3042 · Unidad 3 · 2026.