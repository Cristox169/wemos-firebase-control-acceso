package com.example.wemosfirebase

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Almacenamiento temporal en el teléfono: hasta 2000 muestras en NDJSON.
 * Cubre el requisito de conservar datos cuando no hay enlace ni internet.
 */
class TelemetryStore(context: Context) {

    companion object {
        const val MAX_MUESTRAS = 2000
        private const val PREFS = "telemetria_store"
        private const val KEY_TOTAL = "total"
        private const val FILE_NAME = "telemetria.ndjson"
    }

    private val file = File(context.filesDir, FILE_NAME)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var total = prefs.getInt(KEY_TOTAL, 0)

    @Synchronized
    fun append(telemetria: Telemetry) {
        val json = JSONObject()
            .put("seq", telemetria.seq)
            .put("dist", telemetria.distanceCm)
            .put("luz", telemetria.light)
            .put("servo", telemetria.servoDeg)
            .put("verde", telemetria.greenOn)
            .put("rojo", telemetria.redOn)
            .put("emerg", telemetria.emergency)
            .put("modo", telemetria.mode)
            .put("ts", if (telemetria.timestamp > 0) telemetria.timestamp else System.currentTimeMillis() / 1000)
        try {
            file.appendText(json.toString() + "\n")
            total++
            if (total > MAX_MUESTRAS) recortar()
            prefs.edit().putInt(KEY_TOTAL, total).apply()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun count(): Int {
        if (total == 0 && file.exists() && file.length() > 0) {
            total = file.useLines { it.count() }
            prefs.edit().putInt(KEY_TOTAL, total).apply()
        }
        return total
    }

    @Synchronized
    fun clear() {
        file.delete()
        total = 0
        prefs.edit().putInt(KEY_TOTAL, 0).apply()
    }

    private fun recortar() {
        val lineas = file.readLines()
        val conservar = lineas.takeLast(MAX_MUESTRAS)
        file.writeText(conservar.joinToString("\n", postfix = "\n"))
        total = conservar.size
    }
}