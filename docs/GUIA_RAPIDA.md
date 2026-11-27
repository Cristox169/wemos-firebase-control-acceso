# Guía rápida de demostración

## Antes de comenzar

- Android Studio con el proyecto abierto y Gradle sincronizado.
- Emulador o teléfono Android 7.0+.
- Opcional: Node.js para el simulador TCP.
- Opcional: proyecto Firebase propio para la sincronización externa.

## 1. Abrir la app

1. Ejecute la configuración `app`.
2. Inicie sesión:
   - Usuario: `admin`
   - Contraseña: `Admin123!`
3. Si falla 3 veces, espere 30 segundos.

## 2. Demostración sin hardware (30 segundos)

1. Pulse **DEMO**.
2. Observe en **PANEL** cómo cambian distancia, luz, servo y LEDs cada 2 s.
3. Vaya a **CONTROL** y pulse **ABRIR**: el modo pasa a `OPEN`, servo 90° y LED
   verde.
4. Pulse **EMERGENCIA**: se activa el modo de emergencia.
5. Mueva los sliders y pulse **ENVIAR UMBRALES**.
6. Abra **REGISTRO** y luego **AUDITORÍA**: debe decir “Cadena de auditoría:
   ÍNTEGRA”.

## 3. Demostración con simulador TCP

En una terminal:

```bash
node tools/simulador_wemos.js
```

En el emulador:

```bash
adb reverse tcp:8080 tcp:8080
```

En la app:

1. **AJUSTES** → host `127.0.0.1`, puerto `8080`,
   clave `CAMBIA_ESTA_CLAVE_2026` → **GUARDAR CONFIGURACIÓN**.
2. **PANEL** → **CONECTAR**.
3. Espere el estado `CONECTADO` y la telemetría.
4. **CONTROL** → envíe `OPEN` o `EMERG_ON`.
5. Verifique en la terminal `rx type=CMD hmac=OK` y en la app
   `[ACK] #... confirmado`.
6. Abra **REGISTRO** para ver las tramas y la auditoría.

Para probar la reconexión, detenga el simulador con `Ctrl+C`: la app pasa a
`RECONECTANDO`. Vuelva a iniciarlo y espere a que se recupere.

## 4. Demostración con hardware

1. Cargue `firmware/wemos_firebase/wemos_firebase.ino` con su WiFi,
   `FIREBASE_HOST`, `FIREBASE_AUTH` y `DEVICE_KEY`.
2. Abra el monitor serie a 115200 y confirme `READY|WemosControlAcceso|v1.0`
   y `WIFI|CONNECTED`.
3. En la app, Ajustes → IP del Wemos, puerto `8080` y la misma `DEVICE_KEY`.
4. Pulse CONECTAR.
5. Pruebe el pulsador físico de emergencia y observe el evento en el registro.

## 5. Firebase (opcional)

1. Cree un proyecto y una Realtime Database.
2. Copie la URL `https://...firebaseio.com` en Ajustes.
3. Si usa token, péguelo en el campo correspondiente.
4. Aplique `firebase/database.rules.json` en la consola de Firebase.
5. Con la app en primer plano, revise `acceso/telemetria`, `acceso/historial` y
   `acceso/eventos`.

## 6. Problemas frecuentes

| Síntoma | Causa probable | Solución |
|---|---|---|
| “Configure la IP del Wemos” | Host vacío | Ajustes → guardar host |
| `RECONECTANDO` permanente | IP/puerto incorrectos o Wemos apagado | Verificar red y puerto 8080 |
| `HMAC inválido` | `DEVICE_KEY` distinta | Igualar la clave en app y firmware |
| No hay telemetría | El Wemos no tiene cliente conectado | Esperar 2 s o reconectar |
| Firebase no sincroniza | URL vacía, sin HTTPS o sin red | Revisar Ajustes y conexión |
| Login bloqueado | 3 fallos | Esperar 30 s |
| El servo no se mueve | Alimentación insuficiente | Fuente externa y tierra común |

## 7. Dónde está la evidencia

- Capturas: `docs/capturas/`.
- Cumplimiento de los 14 indicadores: `docs/CUMPLIMIENTO_ESCALA_U3.md`.
- Pruebas: `docs/PRUEBAS.md`.
- Código fuente y ZIP: repositorio y `dist/WemosFirebase.zip`.