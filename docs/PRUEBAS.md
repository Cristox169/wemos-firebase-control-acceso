# Pruebas y evidencias

Fecha de validación: **noviembre de 2026**. Emulador Pixel 8 (Android API 37,
1080×2400) y servidor TCP de laboratorio. El hardware Wemos real no se conectó
durante esta validación.

## 1. Compilación y pruebas unitarias

```bash
./gradlew assembleDebug testDebugUnitTest
```

Resultado: `BUILD SUCCESSFUL` y **5/5** pruebas en `SecureChannelTest`.

| Prueba | Qué verifica | Resultado |
|---|---|---|
| `hmac16_esDeterministicoYAbreviado` | Vector `9a77f9162ac9e347`, largo 16 | OK |
| `verify_aceptaFirmaCorrectaYRechazaManipulada` | Acepta firma válida; rechaza firma falsa, payload alterado y clave distinta | OK |
| `verify_esCaseInsensitiveConLaFirmaRecibida` | Firma en mayúsculas | OK |
| `sha256Hex_coincideConVectorConocido` | SHA-256 de `abc` | OK |
| `constantTimeEquals_comparaLargoYContenido` | Comparación de contenido y longitud | OK |

## 2. Pruebas de interfaz en emulador

| # | Caso | Acción | Resultado observado | Evidencia |
|---|---|---|---|---|
| U1 | Login válido | `admin` / `Admin123!` | Entra a MainActivity | `01-login.png` |
| U2 | Credencial inválida | Contraseña errónea | “Credenciales incorrectas. Intentos restantes: 2” | — |
| U3 | Bloqueo | 3 fallos consecutivos | “Cuenta bloqueada temporalmente. Espere 30 segundos.” | — |
| U4 | Panel demo | DEMO | Distancia/luz/servo/LEDs cambian cada 2 s; modo AUTO | `03-demo-panel.png` |
| U5 | Control | ABRIR | Servo 90°, verde, modo OPEN | `05-demo-open.png` |
| U6 | Umbrales | Mover sliders + ENVIAR UMBRALES | “Umbrales enviados”; sin marcas de tick | `04-control.png` |
| U7 | Registro | Abrir Registro | Tramas `[TELEMETRIA]`, `[ACK]`, eventos | `06-registro.png` |
| U8 | Auditoría | AUDITORÍA | “Cadena de auditoría: ÍNTEGRA”, hashes y `prev` | `07-auditoria.png` |
| U9 | Ajustes | Guardar configuración válida | Toast “Configuración guardada” | `08-ajustes.png`, `09-config-guardada.png` |
| U10 | Validación de URL | URL Firebase sin `https://` | Se rechaza el guardado | — |

Tras el bloqueo se esperó más de 30 s y el login volvió a funcionar.

## 3. Prueba de enlace TCP real (simulador)

Preparación:

```bash
node tools/simulador_wemos.js
adb reverse tcp:8080 tcp:8080
```

Configuración en la app: host `127.0.0.1`, puerto `8080`,
`DEVICE_KEY=CAMBIA_ESTA_CLAVE_2026`. Luego CONECTAR.

| # | Caso | Resultado observado | Evidencia |
|---|---|---|---|
| T1 | Conexión | Estado `CONECTADO`; “TCP/HMAC activo 127.0.0.1:8080” | `10-tcp-conectado.png` |
| T2 | Telemetría | 15 cm / 250 / 90° / OPEN / VERDE, alternando con 80 cm / 600 / 0° / AUTO / ROJO | `11-tcp-telemetria.png` |
| T3 | Comando | `EMERG_ON` enviado; simulador registra `rx type=CMD hmac=OK` | `12-tcp-comando.png` |
| T4 | ACK | App muestra `[ACK] #6 confirmado`; latencia 1–2 ms; pérdida 0,0 % | `13-tcp-ack.png` |
| T5 | HMAC inválido | Con otra clave el simulador imprime `hmac=INVALIDO` y no responde | — |
| T6 | Pérdida de enlace | Al detener el simulador, la app pasa a `RECONECTANDO` y reintenta con backoff | — |

Salida representativa del simulador:

```
simulador Wemos escuchando en 8080 (clave CAMBIA_ESTA_CLAVE_2026)
cliente conectado ::ffff:127.0.0.1
rx seq=1 type=PING hmac=OK payload={}
rx seq=6 type=CMD hmac=OK payload={"cmd":"EMERG_ON"}
```

## 4. Pruebas de seguridad

| Caso | Resultado |
|---|---|
| Contraseña correcta | Login y evento `LOGIN_SUCCESS` en auditoría |
| Contraseña incorrecta | Contador de intentos y evento `LOGIN_FAILURE` |
| Tercer fallo | Bloqueo de 30 s y evento `LOGIN_LOCKOUT_TRIGGERED` |
| Cadena de auditoría | `verifyChain()` devuelve íntegra; el diálogo lo muestra |
| Manipulación de una trama | `SecureChannel.verify()` devuelve `false`; la app registra `HMAC inválido` |
| URL Firebase HTTP | Rechazada; solo se acepta HTTPS |
| Copia de seguridad | `allowBackup=false`; no se exportan preferencias |

## 5. Pruebas del firmware

- **Autoverificación estática:** `firmware/esp8266_core_verification` comprueba
  el vector HMAC y un ciclo de escritura/lectura/borrado en LittleFS. Debe
  imprimir `RESULTADO|OK`.
- **Revisión por inspección:** pines, `INPUT_PULLUP` del pulsador, límites de
  cola, recorte de archivos, `WiFi.reconnect()` y `setInsecure()` documentado.
- **Pendiente para hardware real:** cargar el sketch, verificar la IP, el
  divisor de tensión del ECHO y la alimentación externa del servo. Estas pruebas
  no se ejecutaron en esta entrega.

## 6. Pruebas de Firebase

- La app valida que la URL sea HTTPS y encola eventos, comandos e historial
  cuando no hay conexión.
- **No se realizó una prueba contra un proyecto Firebase real** en esta
  entrega: requiere credenciales del propietario del proyecto. Las reglas y la
  estructura quedan documentadas en `firebase/database.rules.json` y en el
  README.
- Para validarlo: cree el proyecto, aplique las reglas, configure la URL en
  Ajustes y compruebe que aparecen `acceso/telemetria`, `acceso/historial` y
  `acceso/eventos`.

## 7. Limitaciones de la validación

- El emulador se ejecutó sin ventana visible por un fallo del emulador
  windowed en este equipo; las capturas se tomaron con `adb screencap`.
- No se probó en un teléfono físico ni en Android 7–15 reales; la
  compatibilidad se sustenta en `minSdk 24`, ausencia de código nativo y el
  uso de APIs estándar.
- El servidor TCP es un simulador, no el firmware en hardware.
- Las pruebas de consumo energético son cualitativas (pausa en segundo plano,
  heartbeat y backoff); no se midió con instrumentación.