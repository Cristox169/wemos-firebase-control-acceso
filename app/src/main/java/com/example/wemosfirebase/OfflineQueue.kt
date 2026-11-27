package com.example.wemosfirebase

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cola persistente (SharedPreferences) para comandos y eventos cuando no hay
 * conexión. Se sincroniza al reconectar y sobrevive al cierre de la app.
 */
class OfflineQueue(context: Context, nombre: String, private val limite: Int = 200) {

    private val prefs = context.getSharedPreferences("ot_queue_$nombre", Context.MODE_PRIVATE)

    data class Item(val type: String, val payload: String, val createdAt: Long)

    @Synchronized
    fun enqueue(type: String, payload: String) {
        val items = leer()
        items.add(Item(type, payload, System.currentTimeMillis()))
        while (items.size > limite) items.removeAt(0)
        escribir(items)
    }

    @Synchronized
    fun snapshot(): List<Item> = leer().toList()

    @Synchronized
    fun removeFirst() {
        val items = leer()
        if (items.isNotEmpty()) {
            items.removeAt(0)
            escribir(items)
        }
    }

    @Synchronized
    fun clear() = prefs.edit().remove("items").apply()

    @Synchronized
    fun size(): Int = leer().size

    private fun leer(): MutableList<Item> {
        val raw = prefs.getString("items", null) ?: return mutableListOf()
        return try {
            val array = JSONArray(raw)
            MutableList(array.length()) { i ->
                val obj = array.getJSONObject(i)
                Item(
                    obj.optString("type"),
                    obj.optString("payload"),
                    obj.optLong("createdAt")
                )
            }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun escribir(items: List<Item>) {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject()
                    .put("type", it.type)
                    .put("payload", it.payload)
                    .put("createdAt", it.createdAt)
            )
        }
        prefs.edit().putString("items", array.toString()).apply()
    }
}
