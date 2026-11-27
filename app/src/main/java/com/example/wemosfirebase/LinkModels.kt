package com.example.wemosfirebase

data class Telemetry(
    val seq: Long,
    val distanceCm: Int,
    val light: Int,
    val servoDeg: Int,
    val greenOn: Boolean,
    val redOn: Boolean,
    val emergency: Boolean,
    val mode: String,
    val timestamp: Long
)

data class LinkMetrics(
    val latencyMs: Long,
    val packetsSent: Int,
    val packetsReceived: Int,
    val packetLossPercent: Float,
    val queueSize: Int
)

enum class LinkState {
    DISABLED,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}
