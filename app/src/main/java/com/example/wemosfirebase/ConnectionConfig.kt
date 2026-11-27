package com.example.wemosfirebase

import android.content.Context

/**
 * Configuración del enlace, guardada en SharedPreferences privadas.
 * La DEVICE_KEY nunca se muestra en la telemetría ni se envía a Firebase.
 */
object ConnectionConfig {

    private const val PREFS = "wemos_connection_prefs"
    private const val KEY_HOST = "wemos_host"
    private const val KEY_PORT = "wemos_port"
    private const val KEY_DEVICE_KEY = "device_key"
    private const val KEY_FIREBASE_URL = "firebase_url"
    private const val KEY_FIREBASE_TOKEN = "firebase_token"
    private const val KEY_COMMAND_SEQ = "command_seq"

    const val DEFAULT_HOST = "192.168.1.50"
    const val DEFAULT_PORT = 8080
    const val DEFAULT_DEVICE_KEY = "CAMBIA_ESTA_CLAVE_2026"

    data class Values(
        val host: String,
        val port: Int,
        val deviceKey: String,
        val firebaseUrl: String,
        val firebaseToken: String
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): Values {
        val p = prefs(context)
        val host = p.getString(KEY_HOST, DEFAULT_HOST)?.trim().orEmpty()
        val port = p.getInt(KEY_PORT, DEFAULT_PORT).let { if (it in 1..65535) it else DEFAULT_PORT }
        val key = p.getString(KEY_DEVICE_KEY, DEFAULT_DEVICE_KEY)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_DEVICE_KEY
        return Values(
            host = host,
            port = port,
            deviceKey = key,
            firebaseUrl = p.getString(KEY_FIREBASE_URL, "")?.trim().orEmpty(),
            firebaseToken = p.getString(KEY_FIREBASE_TOKEN, "")?.trim().orEmpty()
        )
    }

    fun save(
        context: Context,
        host: String,
        port: Int,
        deviceKey: String,
        firebaseUrl: String,
        firebaseToken: String
    ) {
        prefs(context).edit()
            .putString(KEY_HOST, host.trim())
            .putInt(KEY_PORT, port.coerceIn(1, 65535))
            .putString(KEY_DEVICE_KEY, deviceKey.trim().ifBlank { DEFAULT_DEVICE_KEY })
            .putString(KEY_FIREBASE_URL, firebaseUrl.trim().trimEnd('/'))
            .putString(KEY_FIREBASE_TOKEN, firebaseToken.trim())
            .apply()
    }

    fun nextCommandSeq(context: Context): Long = synchronized(this) {
        val p = prefs(context)
        val next = p.getLong(KEY_COMMAND_SEQ, 0L) + 1
        p.edit().putLong(KEY_COMMAND_SEQ, next).apply()
        next
    }
}