# Protocolo de enlace app ↔ Wemos

## 1. Transporte

- TCP sobre WiFi, puerto **8080** por defecto (configurable en Ajustes).
- Una trama por línea, terminador `\n`, UTF-8.
- La app actúa como cliente; el Wemos escucha con `WiFiServer`.
- `TCP_NODELAY` activo en ambos extremos.

El mismo formato de líneas se imprime por el puerto serie del Wemos
(115200 baudios) para diagnóstico, y es el que valida el sketch de
autoverificación.

## 2. Formato de trama

```
seq|TIPO|payload|ts|hmac16
```

| Campo | Descripción |
|---|---|
| `seq` | Secuencia entera creciente por emisor. |
| `TIPO` | `PING`, `PONG`, `CMD`, `ACK`, `TELEMETRIA` o `EVENT`. |
| `payload` | JSON compacto en una sola línea, sin `|` ni saltos de línea. |
| `ts` | Segundos Unix del emisor; si el Wemos aún no tiene NTP usa `millis()/1000`. |
| `hmac16` | Primeros 16 caracteres hex de `HMAC-SHA256(DEVICE_KEY, "seq\|TIPO\|payload\|ts")`. |

Ejemplo con `DEVICE_KEY = CAMBIA_ESTA_CLAVE_2026`:

```
1|PING|{}|1700000000|9a77f9162ac9e347
```

Cualquier cambio en `seq`, tipo, payload o `ts` invalida la firma. El receptor
calcula el HMAC y compara en tiempo constante; si no coincide, descarta la
trama y registra el evento `TRAMA_RECHAZADA` (en la app) o responde
`ACK {"ok":false,"error":"HMAC"}` (en el Wemos).

## 3. Tipos de mensaje

### PING / PONG

- La app envía `PING` cada **10 s**.
- El Wemos responde `PONG` con `{"ts":<epoch>}`.
- Si pasan **30 s** sin `PONG`, la app cierra el socket y reintenta.
- La app también reacciona a `TELEMETRIA` como señal de vida.

### CMD (app → Wemos)

Payload:

```json
{"cmd":"OPEN"}
{"cmd":"TH","dist":25,"luz":350}
```

| Comando | Efecto en el Wemos |
|---|---|
| `OPEN` | Fuerza apertura (servo 90°), modo manual, verde encendido. |
| `CLOSE` | Fuerza cierre (servo 0°), modo manual, rojo encendido. |
| `AUTO` | Vuelve al control por sensores. |
| `EMERG_ON` | Emergencia: barrera cerrada, rojo, sin automatismo. |
| `EMERG_OFF` | Desactiva la emergencia. |
| `TH <d> <l>` | Ajusta umbral de distancia (2–100 cm) y luz (1–1023). |

Respuesta:

```json
{"seq":7,"ok":true}
```

### TELEMETRIA (Wemos → app)

El Wemos la envía cada **2 s**, al conectar un cliente y al reconectar:

```json
{"seq":42,"dist":18,"luz":320,"servo":90,"verde":true,"rojo":false,
 "emerg":false,"modo":"AUTO","ts":1700000123}
```

| Campo | Significado |
|---|---|
| `dist` | Distancia en cm; `999` si el HC-SR04 no responde. |
| `luz` | Lectura analógica de la LDR (0–1023). |
| `servo` | Ángulo actual: `0` cerrado, `90` abierto. |
| `verde` / `rojo` | Estado de los indicadores. |
| `emerg` | Emergencia activa. |
| `modo` | `AUTO`, `OPEN`, `CLOSE` o `EMERGENCIA`. |
| `ts` | Segundos Unix o `millis()/1000` si no hay NTP. |

### EVENT (Wemos → app)

```json
{"evento":"EMERGENCIA_ON","detalle":"Pulsador fisico","ts":1700000200,"seq":43}
```

La app lo muestra en el registro y lo incluye en su auditoría local.

### ACK (Wemos → app)

Confirma un `CMD` recibido con HMAC válido:

```json
{"seq":7,"ok":true}
```

Si el comando no se reconoce o la firma falla:

```json
{"seq":7,"ok":false,"error":"HMAC"}
```

## 4. Máquina de estados del enlace (app)

```
DISABLED ──(IP configurada)──► CONNECTING ──(socket)──► CONNECTED
     ▲                              │                      │
     │                              │ error                │ sin PONG 30 s
     │                              ▼                      ▼
     └──────────────────────── RECONNECTING ◄──────────────┘
                              backoff 1→2→4…→30 s
```

- `onPause` pausa el bucle sin cerrar la configuración; `onResume` lo reanuda.
- Los comandos se encolan antes de intentar enviarlos. Al conectar, la cola se
  vacía en orden.
- La cola TCP guarda hasta 200 elementos (`OfflineQueue`).

## 5. Cola offline

| Extremo | Archivo / almacén | Límite | Contenido |
|---|---|---|---|
| App | `SharedPreferences` `tcp_cmds` | 200 | Comandos pendientes |
| App | `SharedPreferences` `fb_events`, `fb_cmds`, `fb_hist` | 200 c/u | Eventos, comandos e historial para Firebase |
| App | `filesDir/telemetria.ndjson` | 2000 | Muestras de telemetría |
| Wemos | `/eventos.ndjson` (LittleFS) | 64 KB | Eventos pendientes de Firebase |
| Wemos | `/telemetria.ndjson` (LittleFS) | 24 KB | Telemetría sin cliente TCP |

Al superar el límite, el archivo se recorta conservando la mitad más reciente.
Al reconectar, el Wemos reenvía la telemetría guardada como tramas firmadas y
luego borra el archivo.

## 6. Compatibilidad

- La app usa sockets Java estándar y HMAC con `javax.crypto`; no requiere
  Play Services.
- El Wemos usa `ESP8266WiFi`, `WiFiServer` y BearSSL incluidos en el core
  ESP8266.
- El payload no contiene `|`; los textos de eventos se escapan para JSON.
- Las tramas no llevan acuse de telemetría: la app mide pérdida sobre PING/CMD.
- No hay control de replay por ventana temporal; el HMAC garantiza autenticidad
  e integridad, no unicidad. Ver `SEGURIDAD.md`.