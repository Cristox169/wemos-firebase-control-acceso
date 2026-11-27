# Seguridad del sistema

> Este documento describe **controles implementados y límites reales**. No es
> una declaración de conformidad ni una certificación ISO. El proyecto aplica
> prácticas alineadas con ISO/IEC 27001 (control de acceso, integridad,
> registro de eventos y gestión de credenciales), sin auditoría externa.

## 1. Modelo de amenazas (alcance de laboratorio)

| Amenaza | Control | Límite |
|---|---|---|
| Alguien modifica una trama en la red | HMAC-SHA256 por trama; se rechaza si no coincide | No impide observar el tráfico (no hay cifrado en TCP). |
| Alguien reproduce una trama válida | El firmware procesa comandos idempotentes y la app reinicia secuencias | No hay ventana anti-replay por tiempo; ver §5. |
| Acceso físico a la app | Login local + PBKDF2 + bloqueo | La sesión no expira por inactividad. |
| Robo del teléfono con la app abierta | `allowBackup=false`, sin credenciales en claro | No hay biometría ni cifrado de base de datos. |
| Alteración del registro de auditoría | Cadena de hashes SHA-256 anclada en `GENESIS` | Si el atacante controla el dispositivo, puede reescribir el archivo completo. |
| Escucha del tráfico Firebase | HTTPS obligatorio | El *database secret* da acceso total si se filtra. |
| Suplantación del Wemos | La app valida el HMAC con la clave compartida | La clave se guarda en `SharedPreferences` privadas, no en el Keystore. |
| Fuerza bruta al login | 3 intentos → 30 s de bloqueo | El bloqueo es local y se puede evadir reinstalando o borrando datos. |

## 2. Autenticación local

- Usuario inicial `admin` (también acepta `administrador`).
- Contraseña inicial `Admin123!`, definida en `SecurityManager.DEFAULT_PASSWORD`.
- Se almacena **solo** el derivado PBKDF2-HMAC-SHA1:
  - sal aleatoria de 16 bytes (`SecureRandom`);
  - 120 000 iteraciones;
  - salida de 256 bits codificada en Base64.
- La comparación usa `SecureChannel.constantTimeEquals` para no filtrar
  diferencias por tiempo.
- Tras 3 fallos consecutivos se guarda una marca de bloqueo de 30 000 ms; los
  intentos se rechazan hasta que expira.
- `allowBackup=false` y `fullBackupContent=false` evitan copias automáticas de
  las preferencias.
- Para una entrega real, cambie `DEFAULT_PASSWORD` y reinstale. **No existe
  pantalla de cambio de contraseña**; es una limitación declarada.

## 3. Enlace TCP

Cada trama:

```
seq|TIPO|payload|ts|hmac16
hmac16 = primeros 16 hex de HMAC-SHA256(DEVICE_KEY, "seq|TIPO|payload|ts")
```

- La clave `DEVICE_KEY` debe coincidir en app y firmware; se configura en
  Ajustes y en el sketch.
- El receptor recalcula y compara en tiempo constante.
- Una trama alterada se descarta. El Wemos responde
  `ACK {"ok":false,"error":"HMAC"}` y registra `TRAMA_RECHAZADA`.
- **HMAC no cifra.** Un observador de la red puede leer distancia, luz, estados
  y comandos. Para confidencialidad se requiere TLS, VPN o segmentación de red.
- El firmware usa `WiFiClientSecure.setInsecure()` para la demo de Firebase.
  En producción se debe validar la huella SHA-256 o la CA del servidor.

## 4. Firebase

- Solo se aceptan URL que comiencen con `https://`.
- La app usa `HttpsURLConnection` con validación TLS por defecto.
- El token de base es opcional; si se usa, viaja en el query string
  (`?auth=`) y se guarda en preferencias privadas.
- Las reglas de `firebase/database.rules.json` niegan todo por defecto y
  exigen `auth != null` bajo `/acceso`.
- **Advertencia:** el *database secret* de Firebase omite las reglas y otorga
  acceso administrativo. Es solo para laboratorio. En producción:
  1. habilite Firebase Authentication;
  2. emita tokens de usuario;
  3. restrinja las reglas por `auth.uid`;
  4. rote cualquier secreto que haya estado en un repositorio.

## 5. Integridad y replay

- El HMAC protege contra modificaciones accidentales o maliciosas y autentica
  al emisor que conoce la clave.
- No hay nonce ni ventana temporal: una trama capturada podría reenviarse y el
  firmware la ejecutaría si el HMAC sigue siendo válido. Los comandos son
  idempotentes (`OPEN` dos veces deja la barrera abierta), lo que reduce el
  impacto, pero **no elimina** el riesgo.
- Mejora recomendada para producción: validar que `ts` esté dentro de ±30 s y
  recordar los últimos `seq` aceptados por emisor.

## 6. Auditoría

- Eventos: login, fallos, bloqueo, comandos, umbrales, cambios de enlace,
  tramas rechazadas, borrado de colas y eventos del Wemos.
- Cada entrada guarda: fecha, usuario, tipo, detalle, resultado, `prevHash` y
  `hash`.
- `hash = SHA-256(prevHash|timestamp|user|tipo|detalle|exito)`.
- La cadena se guarda en `SharedPreferences` (`audit_log_v2`), máximo 200
  entradas (las más recientes primero).
- `verifyChain()` recalcula toda la cadena y comprueba los enlaces; el diálogo
  muestra “ÍNTEGRA” o “ALTERADA”.
- Los eventos también se envían a Firebase cuando hay conexión, para conservar
  una copia externa.

## 7. Datos personales

- El enlace IoT transporta únicamente variables del proceso: distancia, luz,
  servo, LEDs, modo, emergencia y marcas de tiempo.
- No se envían nombres, RUT, coordenadas ni credenciales.
- La auditoría usa el identificador de operador (`admin`) y un detalle acotado;
  no registra contraseñas.
- La app no solicita permisos de ubicación, cámara ni contactos.
- Firebase es un servicio externo: si se usa, los datos de proceso salen del
  dispositivo. Evalúe la retención y el país del proyecto antes de un uso real.

## 8. Lista de verificación antes de producción

- [ ] Cambiar `DEFAULT_PASSWORD` y `DEVICE_KEY` (no reutilizar las de la demo).
- [ ] Rotar el *database secret* y migrar a Firebase Authentication.
- [ ] Aplicar reglas por usuario y probar lecturas/escrituras denegadas.
- [ ] Sustituir `setInsecure()` por validación de certificado.
- [ ] Usar TLS o una red aislada para el enlace TCP.
- [ ] Añadir expiración de sesión y, si aplica, biometría.
- [ ] Revisar la retención de historial y eventos.
- [ ] Ejecutar una revisión de seguridad independiente.

## 9. Declaración

El sistema **no cuenta con certificación ISO 27001 ni de ninguna otra norma**.
Las medidas anteriores son buenas prácticas de ingeniería para un prototipo
académico y deben completarse con un análisis de riesgos formal antes de
operar en un entorno real.