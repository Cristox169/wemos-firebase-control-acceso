# Plan de contingencia y continuidad operativa

El objetivo es que la barrera **siga funcionando** aunque falle la app, el
WiFi o Firebase, y que los datos se recuperen al restablecer la comunicación.

## 1. Principio de diseño

La lógica de seguridad vive en el microcontrolador. La app es un centro de
mando y monitoreo, no un requisito para que la barrera opere.

```
Sensores ──► lógica local del Wemos ──► servo / LEDs / buzzer
                     │
                     └── telemetría y eventos (TCP y Firebase, si hay red)
```

## 2. Matriz de fallas

| Falla | Efecto inmediato | Continuidad | Recuperación |
|---|---|---|---|
| Se cierra la app | No hay monitoreo remoto | El Wemos sigue midiendo y accionando | Al reabrir, la app reconecta y recibe telemetría |
| App en segundo plano | Se pausan los enlaces | El Wemos sigue operando | `onResume` reanuda el bucle |
| Se cae el WiFi del Wemos | Sin app ni Firebase | Control local por sensores y pulsador | `WiFi.reconnect()` cada 5 s |
| Se cae el servidor TCP | `RECONECTANDO` | Comandos locales del Wemos; app encola | Backoff 1→30 s; al volver se vacía la cola |
| Firebase no responde | Cola local crece | App y Wemos siguen operando | `FirebaseSyncManager` reintenta cada 2,5 s con backoff |
| Se llena la cola | Se recorta lo más antiguo | Se conservan los datos recientes | El archivo se reduce a la mitad |
| Se reinicia el Wemos | Vuelve a `setup()` | LittleFS conserva eventos y telemetría | Reenvía al conectar un cliente TCP |
| Se reinicia el teléfono | Se pierde la sesión | La configuración y las colas persisten | Nuevo login; las colas siguen ahí |
| Se pulsa EMERGENCIA | Barrera cerrada, rojo | No depende de la red | `EMERG_OFF` o el pulsador físico |

## 3. Operación sin red

### En el Wemos

1. El bucle principal sigue ejecutando `actualizarSensores()` cada 2 s.
2. Si no hay cliente TCP conectado, cada muestra se agrega a
   `/telemetria.ndjson`.
3. Los eventos se agregan a `/eventos.ndjson`.
4. Al superar 64 KB (eventos) o 24 KB (telemetría), se conserva la mitad más
   reciente.
5. Cuando un cliente TCP se conecta, se reenvían las muestras pendientes como
   tramas `TELEMETRIA` firmadas y se borra el archivo.
6. Si vuelve el WiFi, `flushCola()` envía los eventos a Firebase.

### En la app

1. Los comandos se guardan en `tcp_cmds` aunque no haya socket.
2. Las muestras se guardan en `filesDir/telemetria.ndjson` (máximo 2000).
3. Los eventos, el historial y los comandos para Firebase usan colas separadas
   de 200 elementos.
4. Al reconectar, `flushQueue()` y `flush()` envían en orden y eliminan solo lo
   confirmado.
5. El operador puede borrar las colas desde Ajustes; las muestras locales no se
   borran con esa acción.

## 4. Degradación controlada

| Nivel | Situación | Indicador en la app |
|---|---|---|
| Normal | TCP + Firebase | `CONECTADO` y sincronización activa |
| Parcial | TCP activo, Firebase sin URL o caído | `CONECTADO`; los eventos quedan en cola |
| Sin enlace | Sin TCP, app abierta | `RECONECTANDO` o `DESCONECTADO`; comandos en cola |
| Autónomo | Sin app ni red | La barrera opera localmente; sin indicador remoto |
| Demostración | Sin hardware | `DEMO` con telemetría simulada |

## 5. Recuperación paso a paso

1. **Volver a conectar:** pulse CONECTAR; la app reintenta y vacía la cola.
2. **Verificar integridad:** Registro → AUDITORÍA debe mostrar “ÍNTEGRA”.
3. **Revisar pendientes:** Panel → COLA OFFLINE y “Muestras locales”.
4. **Forzar sincronización:** mantenga la app en primer plano; Firebase se
   sincroniza cada 2,5 s.
5. **Si la cola está corrupta:** Ajustes → Borrar colas; luego reconecte.
6. **Si el Wemos no responde:** verifique alimentación, IP, puerto 8080 y que
   `DEVICE_KEY` coincida. El monitor serie muestra `WIFI|CONNECTED`,
   `TCP|CLIENT_CONNECTED` y `TELEMETRIA|...`.

## 6. Energía

- La app no mantiene un socket en segundo plano: `onPause` pausa los bucles.
- Heartbeat cada 10 s en lugar de sondeo continuo.
- Backoff hasta 30 s cuando falla la conexión.
- El Wemos usa `WIFI_MODEM_SLEEP`, telemetría cada 2 s y `delay(10)` en el
  bucle; el servo solo recibe pulsos cuando cambia de posición.
- El HC-SR04 se mide cada 2 s, no de forma continua.

## 7. Límites

- No hay watchdog de hardware ni reinicio automático del Wemos.
- La cola LittleFS no está cifrada; un acceso físico a la placa permite leerla.
- El modo autónomo mantiene la última configuración de umbrales en RAM; tras un
  reinicio vuelve a los valores por defecto (`20 cm`, luz `400`).
- La app no envía notificaciones push; el operador debe abrirla para ver el
  estado.
- Este plan cubre fallas de comunicación, no fallas mecánicas del servo ni
  cortes de energía del conjunto.