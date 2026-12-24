package com.example.proxy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BridgeStatus {
    DISCONNECTED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR
}

enum class LogLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR
}

data class TunnelLogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val message: String
)

data class ProxyProbeResult(
    val isTesting: Boolean = false,
    val success: Boolean? = null,
    val message: String? = null,
    val rttMs: Int? = null,
    val exitIp: String? = null
)

data class BridgeRuntimeState(
    val status: BridgeStatus = BridgeStatus.DISCONNECTED,
    val activeProfileName: String? = null,
    val activeProtocolBadge: String? = null,
    val activeProfileId: Long? = null,
    val bindAddress: String = "127.0.0.1",
    val socksPort: Int = 10808,
    val httpPort: Int = 10809,
    val allowLan: Boolean = false,
    val isVpnMode: Boolean = false,
    val startedAtMillis: Long? = null,
    val bytesUp: Long = 0L,
    val bytesDown: Long = 0L,
    val activeConnections: Int = 0,
    val totalConnections: Long = 0L,
    val errorMessage: String? = null,
    val logs: List<TunnelLogEntry> = emptyList()
)

object BridgeStateHolder {
    private const val MAX_LOGS = 120
    private var nextLogId = 1L
    private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _state = MutableStateFlow(BridgeRuntimeState())
    val state: StateFlow<BridgeRuntimeState> = _state.asStateFlow()

    fun setStarting(
        profileId: Long,
        profileName: String,
        protocolBadge: String,
        bindAddress: String,
        socksPort: Int,
        httpPort: Int,
        allowLan: Boolean,
        isVpnMode: Boolean = false
    ) {
        _state.update {
            it.copy(
                status = BridgeStatus.STARTING,
                activeProfileId = profileId,
                activeProfileName = profileName,
                activeProtocolBadge = protocolBadge,
                bindAddress = bindAddress,
                socksPort = socksPort,
                httpPort = httpPort,
                allowLan = allowLan,
                isVpnMode = isVpnMode,
                bytesUp = 0L,
                bytesDown = 0L,
                activeConnections = 0,
                totalConnections = 0L,
                errorMessage = null
            )
        }
    }

    fun setRunning() {
        _state.update {
            it.copy(
                status = BridgeStatus.RUNNING,
                startedAtMillis = System.currentTimeMillis(),
                errorMessage = null
            )
        }
    }

    fun setStopping() {
        _state.update { it.copy(status = BridgeStatus.STOPPING) }
    }

    fun setDisconnected() {
        _state.update {
            it.copy(
                status = BridgeStatus.DISCONNECTED,
                startedAtMillis = null,
                activeConnections = 0
            )
        }
    }

    fun setError(message: String) {
        _state.update {
            it.copy(
                status = BridgeStatus.ERROR,
                startedAtMillis = null,
                activeConnections = 0,
                errorMessage = message
            )
        }
        log(LogLevel.ERROR, message)
    }

    fun addTraffic(upDelta: Long, downDelta: Long) {
        if (upDelta == 0L && downDelta == 0L) return
        _state.update {
            it.copy(
                bytesUp = it.bytesUp + upDelta,
                bytesDown = it.bytesDown + downDelta
            )
        }
    }

    fun onConnectionOpened() {
        _state.update {
            it.copy(
                activeConnections = it.activeConnections + 1,
                totalConnections = it.totalConnections + 1
            )
        }
    }

    fun onConnectionClosed() {
        _state.update {
            it.copy(activeConnections = (it.activeConnections - 1).coerceAtLeast(0))
        }
    }

    fun log(level: LogLevel, message: String) {
        val entry = TunnelLogEntry(
            id = synchronized(this) { nextLogId++ },
            timestamp = synchronized(timeFormatter) { timeFormatter.format(Date()) },
            level = level,
            message = message
        )
        _state.update { current ->
            val updated = (current.logs + entry).takeLast(MAX_LOGS)
            current.copy(logs = updated)
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }
}
