package com.example.wemosfirebase

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Seguridad OT/IoT:
 * 1. Credenciales con PBKDF2 (sal aleatoria + 120.000 iteraciones); nunca texto plano.
 * 2. Bloqueo temporal tras 3 intentos fallidos.
 * 3. Auditoría persistente con cadena de hashes (integridad verificable).
 * Las tramas del enlace usan HMAC-SHA256 en SecureChannel.
 */
object SecurityManager {

    private const val PREFS_NAME = "ot_security_prefs"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_TIMESTAMP = "lockout_timestamp"
    private const val KEY_SALT = "pwd_salt"
    private const val KEY_HASH = "pwd_hash"
    private const val KEY_AUDIT = "audit_log_v2"

    private const val MAX_FAILED_ATTEMPTS = 3
    private const val LOCKOUT_DURATION_MS = 30_000L
    private const val PBKDF2_ITERATIONS = 120_000
    private const val AUDIT_LIMIT = 200
    private const val GENESIS = "GENESIS"

    private const val VALID_USER = "admin"
    private const val DEFAULT_PASSWORD = "Admin123!"

    data class AuditEntry(
        val timestamp: String,
        val user: String,
        val eventType: String,
        val detail: String,
        val isSuccess: Boolean,
        val prevHash: String = "",
        val hash: String = ""
    )

    private val auditLogs = mutableListOf<AuditEntry>()
    private var appContext: Context? = null
    private var auditLoaded = false
    private val random = SecureRandom()

    /** Permite reenviar cada evento a Firebase sin acoplar la seguridad a la red. */
    var eventSink: ((String, String, String, Boolean) -> Unit)? = null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        cargarAuditoria()
    }

    private fun getPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun asegurarCuenta(prefs: SharedPreferences) {
        if (prefs.contains(KEY_HASH)) return
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = derivar(DEFAULT_PASSWORD, salt)
        prefs.edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_HASH, hash)
            .apply()
    }

    private fun derivar(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        return Base64.encodeToString(factory.generateSecret(spec).encoded, Base64.NO_WRAP)
    }

    fun sha256(input: String): String = SecureChannel.sha256Hex(input)

    fun authenticate(context: Context, user: String, passwordRaw: String): AuthResult {
        val prefs = getPrefs(context)
        asegurarCuenta(prefs)
        val currentTime = System.currentTimeMillis()
        val lockoutTime = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)

        if (currentTime < lockoutTime) {
            val remainingSec = (lockoutTime - currentTime) / 1000
            val msg = "Cuenta bloqueada temporalmente. Espere $remainingSec segundos."
            logEvent(user, "LOGIN_LOCKOUT", msg, false)
            return AuthResult.LockedOut(remainingSec)
        }

        val cleanUser = user.trim().lowercase()
        val cleanPassword = passwordRaw.trim()
        val isUserValid = cleanUser == VALID_USER || cleanUser == "administrador"

        val saltB64 = prefs.getString(KEY_SALT, null)
        val hashGuardado = prefs.getString(KEY_HASH, null)
        val isPasswordValid = try {
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            SecureChannel.constantTimeEquals(derivar(cleanPassword, salt), hashGuardado ?: "")
        } catch (_: Exception) {
            false
        }

        if (isUserValid && isPasswordValid) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_TIMESTAMP, 0L)
                .apply()
            logEvent(user, "LOGIN_SUCCESS", "Acceso concedido a operador autorizado", true)
            return AuthResult.Success
        }

        val currentFailed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        if (currentFailed >= MAX_FAILED_ATTEMPTS) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, currentFailed)
                .putLong(KEY_LOCKOUT_TIMESTAMP, currentTime + LOCKOUT_DURATION_MS)
                .apply()
            logEvent(user, "LOGIN_LOCKOUT_TRIGGERED", "3 intentos fallidos consecutivos. Bloqueo activado.", false)
            return AuthResult.LockedOut(30)
        }

        prefs.edit().putInt(KEY_FAILED_ATTEMPTS, currentFailed).apply()
        logEvent(user, "LOGIN_FAILURE", "Credenciales incorrectas (Intento $currentFailed de $MAX_FAILED_ATTEMPTS)", false)
        return AuthResult.InvalidCredentials(MAX_FAILED_ATTEMPTS - currentFailed)
    }

    fun logEvent(user: String, eventType: String, detail: String, isSuccess: Boolean) {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val timestamp = sdf.format(Date())
        val userFinal = if (user.isBlank()) "ANONYMOUS" else user
        synchronized(auditLogs) {
            cargarAuditoria()
            val prev = auditLogs.firstOrNull()?.hash ?: GENESIS
            val entry = AuditEntry(
                timestamp = timestamp,
                user = userFinal,
                eventType = eventType,
                detail = detail,
                isSuccess = isSuccess,
                prevHash = prev,
                hash = calcularHash(prev, timestamp, userFinal, eventType, detail, isSuccess)
            )
            auditLogs.add(0, entry)
            while (auditLogs.size > AUDIT_LIMIT) auditLogs.removeAt(auditLogs.size - 1)
            persistirAuditoria()
        }
        eventSink?.invoke(userFinal, eventType, detail, isSuccess)
    }

    fun getAuditLogs(): List<AuditEntry> {
        synchronized(auditLogs) {
            cargarAuditoria()
            return auditLogs.toList()
        }
    }

    /** Verifica la cadena de hashes de toda la auditoría (integridad local). */
    fun verifyChain(): Boolean {
        synchronized(auditLogs) {
            cargarAuditoria()
            for (i in auditLogs.indices) {
                val actual = auditLogs[i]
                val esperado = calcularHash(
                    actual.prevHash,
                    actual.timestamp,
                    actual.user,
                    actual.eventType,
                    actual.detail,
                    actual.isSuccess
                )
                if (actual.hash != esperado) return false
                if (i < auditLogs.size - 1 && actual.prevHash != auditLogs[i + 1].hash) return false
            }
            return true
        }
    }

    private fun calcularHash(prev: String, ts: String, user: String, tipo: String, detalle: String, exito: Boolean): String =
        SecureChannel.sha256Hex("$prev|$ts|$user|$tipo|$detalle|$exito")

    private fun persistirAuditoria() {
        val context = appContext ?: return
        val array = JSONArray()
        auditLogs.forEach {
            array.put(
                JSONObject()
                    .put("ts", it.timestamp)
                    .put("user", it.user)
                    .put("type", it.eventType)
                    .put("detail", it.detail)
                    .put("ok", it.isSuccess)
                    .put("prev", it.prevHash)
                    .put("hash", it.hash)
            )
        }
        getPrefs(context).edit().putString(KEY_AUDIT, array.toString()).apply()
    }

    private fun cargarAuditoria() {
        val context = appContext ?: return
        if (auditLoaded) return
        auditLoaded = true
        val raw = getPrefs(context).getString(KEY_AUDIT, null) ?: return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                auditLogs.add(
                    AuditEntry(
                        timestamp = o.optString("ts"),
                        user = o.optString("user"),
                        eventType = o.optString("type"),
                        detail = o.optString("detail"),
                        isSuccess = o.optBoolean("ok"),
                        prevHash = o.optString("prev"),
                        hash = o.optString("hash")
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    sealed class AuthResult {
        object Success : AuthResult()
        data class InvalidCredentials(val remainingAttempts: Int) : AuthResult()
        data class LockedOut(val remainingSeconds: Long) : AuthResult()
    }
}
