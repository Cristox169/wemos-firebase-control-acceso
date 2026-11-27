package com.example.wemosfirebase

import android.os.Handler
import android.os.Looper
import kotlin.random.Random

/**
 * Simulador local del Wemos para probar la app sin hardware.
 * Genera telemetría cada 2 s y responde a los mismos comandos del firmware.
 */
class DemoEngine(
    private val onTelemetry: (Telemetry) -> Unit,
    private val onLog: (String) -> Unit
) {

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var seq = 0L
    private var distance = 45
    private var light = 520
    private var servo = 0
    private var green = false
    private var red = true
    private var emergency = false
    private var mode = "AUTO"
    private var thresholdDistance = 20
    private var thresholdLight = 400

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            simular()
            handler.postDelayed(this, 2_000L)
        }
    }

    fun start() {
        if (running) return
        running = true
        onLog("[DEMO] Simulador Wemos iniciado")
        handler.post(tick)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        onLog("[DEMO] Simulador detenido")
    }

    fun isRunning() = running

    fun sendCommand(cmd: String): Boolean {
        val limpio = cmd.trim().uppercase()
        when {
            limpio == "OPEN" -> {
                mode = "MANUAL"
                servo = 90
                green = true
                red = false
            }

            limpio == "CLOSE" -> {
                mode = "MANUAL"
                servo = 0
                green = false
                red = true
            }

            limpio == "AUTO" -> {
                emergency = false
                mode = "AUTO"
            }

            limpio == "EMERG_ON" -> {
                emergency = true
                mode = "EMERGENCIA"
                servo = 90
                green = false
                red = true
            }

            limpio == "EMERG_OFF" -> {
                emergency = false
                mode = "AUTO"
            }

            limpio.startsWith("TH") -> {
                val partes = limpio.split(" ").filter { it.isNotBlank() }
                val dist = partes.getOrNull(1)?.toIntOrNull() ?: thresholdDistance
                val luz = partes.getOrNull(2)?.toIntOrNull() ?: thresholdLight
                thresholdDistance = dist.coerceIn(2, 400)
                thresholdLight = luz.coerceIn(0, 1023)
            }

            else -> {
                onLog("[DEMO] Comando no reconocido: $cmd")
                return false
            }
        }
        onLog("[DEMO] ACK $limpio")
        emitir()
        return true
    }

    fun sendThresholds(distanceCm: Int, lightValue: Int): Boolean {
        thresholdDistance = distanceCm.coerceIn(2, 400)
        thresholdLight = lightValue.coerceIn(0, 1023)
        onLog("[DEMO] Umbrales: ${thresholdDistance} cm / luz $thresholdLight")
        emitir()
        return true
    }

    private fun simular() {
        light = (light + Random.nextInt(-25, 26)).coerceIn(0, 1023)
        if (mode == "AUTO" && !emergency) {
            distance = (distance + Random.nextInt(-9, 10)).coerceIn(4, 150)
            val abrir = distance <= thresholdDistance || light <= thresholdLight
            servo = if (abrir) 90 else 0
            green = abrir
            red = !abrir
        }
        emitir()
    }

    private fun emitir() {
        seq++
        onTelemetry(
            Telemetry(
                seq = seq,
                distanceCm = distance,
                light = light,
                servoDeg = servo,
                greenOn = green,
                redOn = red,
                emergency = emergency,
                mode = mode,
                timestamp = System.currentTimeMillis() / 1000
            )
        )
    }
}