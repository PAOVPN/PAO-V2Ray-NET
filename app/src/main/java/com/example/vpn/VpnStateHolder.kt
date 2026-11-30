package com.example.vpn

import com.example.core.ConfigCrypto
import com.example.model.AppSettings
import com.example.model.LogEntry
import com.example.model.LogLevel
import com.example.model.PayloadPackage
import com.example.model.ServerProfile
import com.example.model.VpnState
import com.example.model.VpnStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object VpnStateHolder {

    private val _vpnState = MutableStateFlow(VpnState.DISCONNECTED)
    val vpnState: StateFlow<VpnState> = _vpnState.asStateFlow()

    private val _stats = MutableStateFlow(VpnStats())
    val stats: StateFlow<VpnStats> = _stats.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _activeMaskedConfigJson = MutableStateFlow<String?>(null)
    val activeMaskedConfigJson: StateFlow<String?> = _activeMaskedConfigJson.asStateFlow()

    @Volatile
    var pendingServer: ServerProfile? = null

    @Volatile
    var pendingPayload: PayloadPackage? = null

    @Volatile
    var pendingAllowVlessInsecure: Boolean = true

    @Volatile
    var pendingSettings: AppSettings = AppSettings()

    private val logIdSeq = AtomicLong(1L)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun setState(state: VpnState) {
        _vpnState.value = state
    }

    fun updateStats(stats: VpnStats) {
        _stats.value = stats
    }

    fun setActiveMaskedConfigJson(json: String?) {
        _activeMaskedConfigJson.value = json
    }

    fun appendLog(level: LogLevel, message: String, server: ServerProfile? = pendingServer) {
        val maskedMessage = ConfigCrypto.sanitizeLog(message, server)
        val entry = LogEntry(
            id = logIdSeq.getAndIncrement(),
            timestamp = timeFormat.format(Date()),
            level = level,
            message = maskedMessage
        )
        val current = _logs.value
        _logs.value = (current + entry).takeLast(120)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
