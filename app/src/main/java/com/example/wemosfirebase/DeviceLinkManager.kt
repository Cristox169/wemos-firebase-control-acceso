package com.example.wemosfirebase

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * Enlace TCP real con el Wemos D1 mini.
 *
 * Trama: seq|TIPO|payload|ts|hmac16  (HMAC-SHA256 con clave compartida)
 * - Heartbeat PING/PONG cada 10 s; sin PONG por 30 s se reconecta.
 * - Backoff exponencial 1 s -> 30 s.
 * - Comandos sin conexión quedan en cola persistente y se reenvían al volver.
 */
class DeviceLinkManager(
    private val context: Context,
    private val onState: (LinkState, String) -> Unit,
    private val onTelemetry: (Telemetry) -> Unit,
    private val onMetrics: (LinkMetrics) -> Unit,
    private val onLog: (String) -> Unit
) {

    companion object {
        private const val HEARTBEAT_MS = 10_000L
        private const val TIMEOUT_MS = 30_000L
        private const val BACKOFF_MAX_MS = 30_000L
    }

    private val queue = OfflineQueue(context, "tcp_cmds")
    private val pending = ConcurrentHashMap<Long, Long>()

    @Volatile private var running = false
    @Volatile private var foreground = true
    @Volatile private var connected = false
    @Volatile private var lastPong = 0L
    @Volatile private var sequence = 0L
    @Volatile private var sentCount = 0
    @Volatile private var ackCount = 0
    @Volatile private var lastLatency = 0L

    private var worker: Thread? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null

    fun start() {
        if (running) return
        running = true
        onState(LinkState.CONNECTING, "Iniciando enlace TCP")
        worker = Thread({ runLoop() }, "wemos-tcp-link").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        foreground = true
        closeSocket()
        worker?.interrupt()
        worker = null
        onState(LinkState.DISCONNECTED, "Enlace detenido por el operador")
    }

    fun setForeground(value: Boolean) {
        foreground = value
    }

    fun isConnected() = connected

    fun queueSize() = queue.size()

    fun clearQueue() {
        queue.clear()
        onLog("[COLA] Cola TCP borrada")
    }

    fun sendCommand(cmd: String): Boolean {
        val payload = JSONObject().put("cmd", cmd).toString()
        queue.enqueue("CMD", payload)
        if (connected) {
            onLog("[COLA] '$cmd' en cola de envío")
            return true
        }
        onLog("[COLA] '$cmd' almacenado sin conexión (${queue.size()} pendientes)")
        return false
    }

    fun sendThresholds(distance: Int, light: Int): Boolean {
        val payload = JSONObject()
            .put("cmd", "TH")
            .put("dist", distance)
            .put("luz", light)
            .toString()
        queue.enqueue("CMD", payload)
        if (connected) {
            onLog("[COLA] Umbrales en cola de envío")
            return true
        }
        return false
    }

    private fun runLoop() {
        var backoff = 1_000L
        while (running) {
            if (!foreground) {
                sleepChecked(400)
                continue
            }
            val cfg = ConnectionConfig.load(context)
            if (cfg.host.isBlank()) {
                onState(LinkState.DISABLED, "Configure la IP del Wemos en Ajustes")
                sleepChecked(1_500)
                continue
            }
            try {
                onState(LinkState.CONNECTING, "${cfg.host}:${cfg.port}")
                val socket = Socket()
                socket.connect(InetSocketAddress(cfg.host, cfg.port), 4_000)
                socket.soTimeout = 1_000
                socket.tcpNoDelay = true
                this.socket = socket
                writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                connected = true
                lastPong = SystemClock.elapsedRealtime()
                backoff = 1_000L
                onState(LinkState.CONNECTED, "TCP/HMAC activo ${cfg.host}:${cfg.port}")
                onLog("[TCP] Conectado a ${cfg.host}:${cfg.port}")
                flushQueue(cfg)

                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                var lastHeartbeat = 0L
                while (running) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastHeartbeat >= HEARTBEAT_MS) {
                        write(cfg, "PING", "{}")
                        lastHeartbeat = now
                    }
                    if (now - lastPong > TIMEOUT_MS) throw IOException("Sin PONG del dispositivo")

                    val line = try {
                        reader.readLine()
                    } catch (_: SocketTimeoutException) {
                        null
                    }
                    if (line != null) handleLine(cfg, line)
                    if (queue.size() > 0) flushQueue(cfg)
                    publishMetrics()
                }
            } catch (e: Exception) {
                connected = false
                closeSocket()
                if (!running) break
                onState(LinkState.RECONNECTING, "Reintento en ${backoff / 1000}s")
                onLog("[TCP] ${e.message ?: "conexión perdida"}; reintento en ${backoff / 1000}s")
                sleepChecked(backoff)
                backoff = (backoff * 2).coerceAtMost(BACKOFF_MAX_MS)
            }
        }
        connected = false
        closeSocket()
        onState(LinkState.DISCONNECTED, "Enlace detenido")
    }

    private fun flushQueue(cfg: ConnectionConfig.Values) {
        while (running && connected && queue.size() > 0) {
            val first = queue.snapshot().firstOrNull() ?: return
            if (!write(cfg, first.type, first.payload)) return
            queue.removeFirst()
            onLog("[COLA] Reenviado ${first.type} (${queue.size()} pendientes)")
        }
    }

    private fun write(cfg: ConnectionConfig.Values, type: String, payload: String): Boolean {
        synchronized(this) {
            val out = writer ?: return false
            val seq = ++sequence
            val ts = System.currentTimeMillis() / 1000
            val base = "$seq|$type|$payload|$ts"
            val signature = SecureChannel.hmac16(cfg.deviceKey, base)
            return try {
                out.write("$base|$signature\n")
                out.flush()
                sentCount++
                pending[seq] = SystemClock.elapsedRealtime()
                true
            } catch (_: IOException) {
                false
            }
        }
    }

    private fun handleLine(cfg: ConnectionConfig.Values, line: String) {
        val parts = line.split("|", limit = 5)
        if (parts.size != 5) {
            onLog("[TCP] Trama inválida recibida")
            return
        }
        val (seq, type, payload, ts, signature) = parts
        val base = "$seq|$type|$payload|$ts"
        if (!SecureChannel.verify(cfg.deviceKey, base, signature)) {
            onLog("[TCP] HMAC inválido en trama #$seq")
            return
        }
        when (type) {
            "TELEMETRIA" -> parseTelemetry(payload)?.let(onTelemetry)
            "ACK" -> {
                val sentAt = pending.remove(seq.toLongOrNull())
                if (sentAt != null) {
                    ackCount++
                    lastLatency = SystemClock.elapsedRealtime() - sentAt
                }
                val ok = payload.contains("\"ok\":true")
                onLog("[ACK] #$seq ${if (ok) "confirmado" else "rechazado"}")
            }
            "PONG" -> {
                lastPong = SystemClock.elapsedRealtime()
                val sentAt = pending.remove(seq.toLongOrNull())
                if (sentAt != null) {
                    ackCount++
                    lastLatency = SystemClock.elapsedRealtime() - sentAt
                }
            }
            "EVENT" -> onLog("[EVENTO] $payload")
            else -> onLog("[TCP] $type recibido")
        }
    }

    private fun parseTelemetry(payload: String): Telemetry? = try {
        val json = JSONObject(payload)
        Telemetry(
            seq = json.optLong("seq"),
            distanceCm = json.optInt("dist", 999),
            light = json.optInt("luz"),
            servoDeg = json.optInt("servo"),
            greenOn = json.optBoolean("verde"),
            redOn = json.optBoolean("rojo"),
            emergency = json.optBoolean("emerg"),
            mode = json.optString("modo", "AUTO"),
            timestamp = json.optLong("ts")
        )
    } catch (_: Exception) {
        null
    }

    private fun publishMetrics() {
        val loss = if (sentCount > 0) (sentCount - ackCount).coerceAtLeast(0) * 100f / sentCount else 0f
        onMetrics(
            LinkMetrics(
                latencyMs = lastLatency,
                packetsSent = sentCount,
                packetsReceived = ackCount,
                packetLossPercent = loss,
                queueSize = queue.size()
            )
        )
    }

    private fun closeSocket() {
        synchronized(this) {
            try {
                writer?.close()
            } catch (_: IOException) {
            }
            try {
                socket?.close()
            } catch (_: IOException) {
            }
            writer = null
            socket = null
            connected = false
        }
    }

    private fun sleepChecked(ms: Long) {
        var restante = ms
        while (running && restante > 0) {
            try {
                Thread.sleep(minOf(restante, 200L))
            } catch (_: InterruptedException) {
                return
            }
            restante -= 200
        }
    }
}
