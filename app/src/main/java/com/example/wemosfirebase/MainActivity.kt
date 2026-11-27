package com.example.wemosfirebase

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.wemosfirebase.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_USER = "extra_user"
        private const val MAX_LOG_CHARS = 20_000
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: TelemetryStore
    private var link: DeviceLinkManager? = null
    private var firebase: FirebaseSyncManager? = null
    private var demo: DemoEngine? = null
    private var linkToken = 0
    private var modoDemo = false
    private var demoPausado = false
    private lateinit var usuario: String

    private val frameLog = StringBuilder()
    private val lastFrames = ArrayDeque<String>()
    private val hora = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecurityManager.init(applicationContext)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        usuario = intent.getStringExtra(EXTRA_USER)?.trim().takeUnless { it.isNullOrBlank() } ?: "admin"
        store = TelemetryStore(this)

        configurarTabs()
        configurarBotones()
        configurarSliders()
        cargarConfiguracion()
        actualizarAuditoria()
        actualizarAlmacenamiento()

        setStatus("DESCONECTADO", R.color.status_idle)
        binding.tvConnState.text = "Esperando conexión"
        binding.tvStorage.text = "Muestras locales: ${store.count()} / ${TelemetryStore.MAX_MUESTRAS}"

        SecurityManager.eventSink = { user, tipo, detalle, ok ->
            firebase?.logEvent(tipo, "$user · $detalle", ok)
        }

        val cfg = ConnectionConfig.load(this)
        if (cfg.firebaseUrl.isNotBlank()) iniciarFirebase()
    }

    override fun onResume() {
        super.onResume()
        binding.tvPauseNotice.visibility = View.GONE
        link?.setForeground(true)
        firebase?.setForeground(true)
        if (demoPausado) {
            demoPausado = false
            demo?.start()
        }
    }

    override fun onPause() {
        super.onPause()
        binding.tvPauseNotice.visibility = View.VISIBLE
        link?.setForeground(false)
        firebase?.setForeground(false)
        demoPausado = demo?.isRunning() == true
        demo?.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        linkToken++
        link?.stop()
        link = null
        demo?.stop()
        demo = null
        firebase?.stop()
        firebase = null
        SecurityManager.eventSink = null
    }

    private fun configurarTabs() {
        binding.tabPanel.setOnClickListener { seleccionarTab(0) }
        binding.tabControl.setOnClickListener { seleccionarTab(1) }
        binding.tabLogs.setOnClickListener { seleccionarTab(2) }
        binding.tabSettings.setOnClickListener { seleccionarTab(3) }
        seleccionarTab(0)
    }

    private fun seleccionarTab(indice: Int) {
        binding.scrollPanel.visibility = if (indice == 0) View.VISIBLE else View.GONE
        binding.scrollControl.visibility = if (indice == 1) View.VISIBLE else View.GONE
        binding.scrollLogs.visibility = if (indice == 2) View.VISIBLE else View.GONE
        binding.scrollSettings.visibility = if (indice == 3) View.VISIBLE else View.GONE
        estiloTab(binding.tabPanel, indice == 0)
        estiloTab(binding.tabControl, indice == 1)
        estiloTab(binding.tabLogs, indice == 2)
        estiloTab(binding.tabSettings, indice == 3)
    }

    private fun estiloTab(tab: TextView, activo: Boolean) {
        tab.setBackgroundResource(if (activo) R.drawable.bg_tab_selected else R.drawable.bg_tab_unselected)
        tab.setTextColor(
            ContextCompat.getColor(this, if (activo) R.color.tab_selected_text else R.color.tab_text)
        )
    }

    private fun configurarSliders() {
        binding.sliderDistance.addOnChangeListener { _, value, _ ->
            binding.tvDistanceLabel.text = "${value.toInt()} cm"
        }
        binding.sliderLight.addOnChangeListener { _, value, _ ->
            binding.tvLightLabel.text = value.toInt().toString()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun configurarBotones() {
        binding.btnConnect.setOnClickListener { conectarReal() }

        binding.btnDemo.setOnClickListener { iniciarDemo() }

        binding.btnStop.setOnClickListener {
            detenerTodo()
            Toast.makeText(this, "Enlaces detenidos", Toast.LENGTH_SHORT).show()
        }

        binding.btnOpen.setOnClickListener { enviarComando("OPEN") }
        binding.btnClose.setOnClickListener { enviarComando("CLOSE") }
        binding.btnAuto.setOnClickListener { enviarComando("AUTO") }
        binding.btnEmergOn.setOnClickListener { enviarComando("EMERG_ON") }
        binding.btnEmergOff.setOnClickListener { enviarComando("EMERG_OFF") }

        binding.btnSendCommand.setOnClickListener {
            val texto = binding.etCommand.text?.toString().orEmpty().trim()
            if (texto.isBlank()) {
                toast("Escriba un comando")
                return@setOnClickListener
            }
            enviarComando(texto)
        }

        binding.btnSendThresholds.setOnClickListener {
            val distancia = binding.sliderDistance.value.toInt()
            val luz = binding.sliderLight.value.toInt()
            val enviado = when {
                demo?.isRunning() == true -> demo?.sendThresholds(distancia, luz) ?: false
                link != null -> link?.sendThresholds(distancia, luz) ?: false
                firebase != null -> firebase?.sendCommand("TH", distancia, luz) ?: false
                else -> {
                    toast("Active CONECTAR o DEMO primero")
                    false
                }
            }
            binding.tvControlStatus.text =
                if (enviado) "Umbrales enviados: $distancia cm / luz $luz"
                else "Sin enlace activo; no se pudo enviar"
            SecurityManager.logEvent(
                usuario,
                "THRESHOLDS",
                "Umbral solicitado: $distancia cm / luz $luz (enviado=$enviado)",
                enviado
            )
            actualizarAuditoria()
        }

        binding.btnAudit.setOnClickListener { mostrarAuditoria() }

        binding.btnClearLog.setOnClickListener {
            frameLog.setLength(0)
            lastFrames.clear()
            binding.tvFrameLog.text = "Sin actividad todavía."
            binding.tvLastFrames.text = "Sin tramas todavía."
        }

        binding.btnSaveConfig.setOnClickListener {
            if (!guardarConfiguracion(true)) return@setOnClickListener
            val teniaEnlace = link != null
            if (firebase != null) {
                firebase?.stop()
                firebase = null
            }
            if (ConnectionConfig.load(this).firebaseUrl.isNotBlank()) iniciarFirebase()
            if (teniaEnlace) {
                detenerEnlaceReal()
                conectarReal(silencioso = true)
            }
        }

        binding.btnClearQueues.setOnClickListener { confirmarBorrarColas() }
    }

    private fun cargarConfiguracion() {
        val cfg = ConnectionConfig.load(this)
        binding.etHost.setText(cfg.host)
        binding.etPort.setText(cfg.port.toString())
        binding.etDeviceKey.setText(cfg.deviceKey)
        binding.etFirebaseUrl.setText(cfg.firebaseUrl)
        binding.etFirebaseToken.setText(cfg.firebaseToken)
        if (cfg.deviceKey == ConnectionConfig.DEFAULT_DEVICE_KEY) {
            binding.tvSettingsStatus.text =
                "Aviso: se está usando la DEVICE_KEY de ejemplo. Cámbiela en la app y en el firmware."
        }
    }

    private fun guardarConfiguracion(mostrar: Boolean): Boolean {
        val host = binding.etHost.text?.toString().orEmpty().trim()
        if (host.isBlank()) {
            binding.tvSettingsStatus.setTextColor(ContextCompat.getColor(this, R.color.error))
            binding.tvSettingsStatus.text = "Indique la IP o el nombre del Wemos."
            if (mostrar) seleccionarTab(3)
            return false
        }
        val puerto = binding.etPort.text?.toString().orEmpty().toIntOrNull()
            ?: ConnectionConfig.DEFAULT_PORT
        val key = binding.etDeviceKey.text?.toString().orEmpty().trim()
        val fbUrl = binding.etFirebaseUrl.text?.toString().orEmpty().trim()
        val fbToken = binding.etFirebaseToken.text?.toString().orEmpty().trim()

        if (fbUrl.isNotBlank() && !fbUrl.startsWith("https://", ignoreCase = true)) {
            binding.tvSettingsStatus.setTextColor(ContextCompat.getColor(this, R.color.error))
            binding.tvSettingsStatus.text =
                "La URL de Firebase debe comenzar con https:// (no se permite texto plano)."
            if (mostrar) seleccionarTab(3)
            return false
        }

        ConnectionConfig.save(this, host, puerto, key, fbUrl, fbToken)
        binding.tvSettingsStatus.setTextColor(ContextCompat.getColor(this, R.color.success))
        binding.tvSettingsStatus.text =
            "Configuración guardada. Wemos $host:${puerto.coerceIn(1, 65535)}" +
                if (key.isBlank() || key == ConnectionConfig.DEFAULT_DEVICE_KEY)
                    " · DEVICE_KEY de ejemplo (cámbiela)." else " · clave personalizada."
        if (mostrar) toast("Configuración guardada")
        SecurityManager.logEvent(usuario, "CONFIG_SAVED", "Enlace Wemos actualizado (sin mostrar claves)", true)
        actualizarAuditoria()
        return true
    }

    private fun conectarReal(silencioso: Boolean = false) {
        if (!guardarConfiguracion(false)) {
            seleccionarTab(3)
            return
        }
        detenerDemo()
        modoDemo = false
        detenerEnlaceReal()

        val token = ++linkToken
        val manager = DeviceLinkManager(
            context = this,
            onState = estado@{ estado, mensaje ->
                if (token != linkToken) return@estado
                runOnUiThread {
                    if (isFinishing || isDestroyed || modoDemo) return@runOnUiThread
                    aplicarEstado(estado, mensaje)
                }
            },
            onTelemetry = { telemetria -> procesarTelemetria(telemetria) },
            onMetrics = { metricas ->
                runOnUiThread {
                    if (token == linkToken && !modoDemo) renderMetricas(metricas)
                }
            },
            onLog = { linea -> appendLog(linea) }
        )
        link = manager
        manager.start()
        binding.tvConnState.text = "Conectando…"
        binding.tvLinkDetail.text = "Enlace TCP/HMAC al Wemos (${ConnectionConfig.load(this).host})"
        setStatus("CONECTANDO", R.color.status_connecting)
        SecurityManager.logEvent(usuario, "LINK_START", "Intento de enlace TCP al Wemos", true)
        actualizarAuditoria()
        if (!silencioso) toast("Conectando al Wemos…")
        if (ConnectionConfig.load(this).firebaseUrl.isNotBlank()) iniciarFirebase()
    }

    private fun iniciarDemo() {
        detenerEnlaceReal()
        detenerDemo()
        modoDemo = true
        demoPausado = false
        val motor = DemoEngine(
            onTelemetry = { telemetria -> procesarTelemetria(telemetria) },
            onLog = { linea -> appendLog(linea) }
        )
        demo = motor
        motor.start()
        setStatus("DEMO", R.color.status_demo)
        binding.tvConnState.text = "Simulador local (sin hardware)"
        binding.tvLinkDetail.text = "Datos simulados cada 2 s · comandos y ACK locales"
        binding.tvControlStatus.text = "Modo demo activo"
        SecurityManager.logEvent(usuario, "DEMO_START", "Simulador local iniciado", true)
        actualizarAuditoria()
    }

    private fun detenerDemo() {
        demo?.stop()
        demo = null
        demoPausado = false
    }

    private fun detenerEnlaceReal() {
        linkToken++
        link?.stop()
        link = null
    }

    private fun detenerTodo() {
        detenerDemo()
        detenerEnlaceReal()
        firebase?.stop()
        firebase = null
        modoDemo = false
        setStatus("DESCONECTADO", R.color.status_idle)
        binding.tvConnState.text = "Enlaces detenidos"
        binding.tvLinkDetail.text = "Use CONECTAR para el Wemos o DEMO para simular."
        binding.tvControlStatus.text = "Sin enlace activo"
        SecurityManager.logEvent(usuario, "LINK_STOP", "Enlaces detenidos por el operador", true)
        actualizarAuditoria()
    }

    private fun iniciarFirebase() {
        if (firebase != null) return
        val cfg = ConnectionConfig.load(this)
        if (cfg.firebaseUrl.isBlank()) {
            appendLog("[FIREBASE] Sin URL configurada; sincronización desactivada")
            return
        }
        val manager = FirebaseSyncManager(
            context = this,
            onTelemetry = { telemetria ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) renderTelemetria(telemetria)
                }
            },
            onState = { estado, mensaje ->
                appendLog("[FIREBASE] ${estado.name} · $mensaje")
            },
            onLog = { linea -> appendLog(linea) }
        )
        firebase = manager
        manager.start()
        SecurityManager.eventSink = { user, tipo, detalle, ok ->
            manager.logEvent(tipo, "$user · $detalle", ok)
        }
    }

    private fun procesarTelemetria(telemetria: Telemetry) {
        store.append(telemetria)
        firebase?.sendTelemetry(telemetria)
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            renderTelemetria(telemetria)
            actualizarAlmacenamiento()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun renderTelemetria(telemetria: Telemetry) {
        binding.tvDistance.text = "${telemetria.distanceCm} cm"
        binding.tvLight.text = telemetria.light.toString()
        binding.tvServo.text = "${telemetria.servoDeg}°"
        binding.tvMode.text = telemetria.mode
        binding.tvLeds.text = when {
            telemetria.greenOn && telemetria.redOn -> "AMBOS"
            telemetria.greenOn -> "VERDE"
            telemetria.redOn -> "ROJO"
            else -> "APAGADOS"
        }
        binding.tvControlMode.text = if (telemetria.emergency) {
            "Modo actual: ${telemetria.mode} · EMERGENCIA ACTIVA"
        } else {
            "Modo actual: ${telemetria.mode}"
        }
        actualizarCola()
    }

    private fun renderMetricas(metricas: LinkMetrics) {
        binding.tvLatency.text = if (metricas.latencyMs > 0) "Latencia: ${metricas.latencyMs} ms" else "Latencia: —"
        binding.tvPackets.text = "Tx/Rx: ${metricas.packetsSent}/${metricas.packetsReceived}"
        binding.tvLoss.text = String.format(
            Locale.getDefault(),
            "Pérdida: %.1f %%",
            metricas.packetLossPercent
        )
        actualizarCola()
    }

    @SuppressLint("SetTextI18n")
    private fun actualizarCola() {
        val pendientes = (link?.queueSize() ?: 0) + (firebase?.queueSize() ?: 0)
        binding.tvQueue.text = pendientes.toString()
    }

    @SuppressLint("SetTextI18n")
    private fun actualizarAlmacenamiento() {
        binding.tvStorage.text = "Muestras locales: ${store.count()} / ${TelemetryStore.MAX_MUESTRAS}"
    }

    private fun aplicarEstado(estado: LinkState, mensaje: String) {
        when (estado) {
            LinkState.CONNECTING -> setStatus("CONECTANDO", R.color.status_connecting)
            LinkState.RECONNECTING -> setStatus("RECONECTANDO", R.color.status_connecting)
            LinkState.CONNECTED -> setStatus(if (modoDemo) "DEMO" else "CONECTADO", R.color.status_connected)
            LinkState.DISABLED, LinkState.DISCONNECTED -> setStatus("DESCONECTADO", R.color.status_idle)
            LinkState.ERROR -> setStatus("ERROR", R.color.status_error)
        }
        binding.tvConnState.text = mensaje
        binding.tvLinkDetail.text = mensaje
    }

    private fun setStatus(texto: String, colorRes: Int) {
        binding.tvStatus.text = texto
        binding.tvStatus.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, colorRes))
    }

    private fun enviarComando(comando: String) {
        val limpio = comando.trim().uppercase(Locale.getDefault())
        if (limpio.startsWith("TH ")) {
            val partes = limpio.split(" ").filter { it.isNotBlank() }
            val distancia = partes.getOrNull(1)?.toIntOrNull()
            val luz = partes.getOrNull(2)?.toIntOrNull()
            if (distancia == null || luz == null) {
                binding.tvControlStatus.text = "Formato de umbrales: TH <distancia> <luz>"
                return
            }
            binding.sliderDistance.value = distancia.coerceIn(2, 100).toFloat()
            binding.sliderLight.value = luz.coerceIn(0, 1023).toFloat()
            binding.btnSendThresholds.performClick()
            return
        }

        val ok = when {
            demo?.isRunning() == true -> demo?.sendCommand(limpio) ?: false
            link != null -> link?.sendCommand(limpio) ?: false
            firebase != null -> firebase?.sendCommand(limpio) ?: false
            else -> {
                binding.tvControlStatus.text = "Sin enlace: use CONECTAR o DEMO"
                toast("Sin enlace activo")
                return
            }
        }

        binding.tvControlStatus.text = when {
            demo?.isRunning() == true -> "Demo: comando $limpio procesado"
            link == null && firebase != null -> "Comando $limpio enviado a Firebase"
            ok -> "Comando $limpio en cola / enviado"
            else -> "Comando $limpio guardado en cola (sin conexión)"
        }
        SecurityManager.logEvent(usuario, "CMD", "Comando $limpio solicitado (enlace=${if (modoDemo) "DEMO" else "TCP"})", true)
        actualizarAuditoria()
    }

    private fun confirmarBorrarColas() {
        AlertDialog.Builder(this)
            .setTitle("Borrar colas pendientes")
            .setMessage("Se eliminarán comandos, eventos e historial pendientes de sincronizar. Las muestras locales no se borran.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Borrar") { _, _ ->
                link?.clearQueue()
                firebase?.clearQueues()
                actualizarCola()
                binding.tvSettingsStatus.setTextColor(ContextCompat.getColor(this, R.color.success))
                binding.tvSettingsStatus.text = "Colas pendientes eliminadas."
                SecurityManager.logEvent(usuario, "QUEUE_CLEAR", "Colas locales borradas", true)
                actualizarAuditoria()
            }
            .show()
    }

    @SuppressLint("SetTextI18n")
    private fun mostrarAuditoria() {
        val integra = SecurityManager.verifyChain()
        val logs = SecurityManager.getAuditLogs()
        binding.tvAuditStatus.setTextColor(
            ContextCompat.getColor(this, if (integra) R.color.success else R.color.error)
        )
        binding.tvAuditStatus.text = if (integra) {
            "Cadena de auditoría: ÍNTEGRA (${logs.size} eventos)"
        } else {
            "Cadena de auditoría: ALTERADA"
        }

        val sb = StringBuilder()
        sb.append(if (integra) "Cadena de auditoría: ÍNTEGRA" else "Cadena de auditoría: ALTERADA")
        sb.append("\n\n")
        if (logs.isEmpty()) {
            sb.append("Sin eventos registrados.")
        } else {
            logs.take(30).forEach {
                sb.append(it.timestamp).append(" · ").append(it.eventType).append('\n')
                sb.append(it.user).append(" · ").append(it.detail).append('\n')
                sb.append("hash=").append(it.hash.take(16)).append("… prev=")
                    .append(it.prevHash.take(8)).append("…\n\n")
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Auditoría de seguridad")
            .setMessage(sb.toString().trim())
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun actualizarAuditoria() {
        val logs = SecurityManager.getAuditLogs()
        binding.tvAuditPreview.text = if (logs.isEmpty()) {
            "Sin eventos."
        } else {
            logs.take(4).joinToString("\n") {
                "${it.timestamp}  ${it.eventType}\n${it.user} · ${it.detail}"
            }
        }
    }

    private fun appendLog(linea: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            val entrada = "${hora.format(Date())}  $linea"
            frameLog.append(entrada).append('\n')
            if (frameLog.length > MAX_LOG_CHARS) {
                frameLog.delete(0, frameLog.length - MAX_LOG_CHARS)
            }
            binding.tvFrameLog.text = frameLog
            lastFrames.addLast(entrada)
            while (lastFrames.size > 4) lastFrames.removeFirst()
            binding.tvLastFrames.text = lastFrames.joinToString("\n")
        }
    }

    private fun toast(mensaje: String) {
        Toast.makeText(this, mensaje, Toast.LENGTH_SHORT).show()
    }
}