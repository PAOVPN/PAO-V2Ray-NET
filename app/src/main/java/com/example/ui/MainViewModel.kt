package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ConfigCrypto
import com.example.core.SecurityGuard
import com.example.core.V2RayUriParser
import com.example.core.XrayConfigBuilder
import com.example.core.XrayCoreController
import com.example.data.VpnRepository
import com.example.model.AppSettings
import com.example.model.DefaultPayloads
import com.example.model.LockOptions
import com.example.model.LogEntry
import com.example.model.LogLevel
import com.example.model.PayloadPackage
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import com.example.model.VpnState
import com.example.model.VpnStats
import com.example.vpn.PaoVpnService
import com.example.vpn.VpnStateHolder
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val servers: List<ServerProfile> = emptyList(),
    val packages: List<PayloadPackage> = DefaultPayloads.presets,
    val selectedServer: ServerProfile? = null,
    val selectedPayload: PayloadPackage = DefaultPayloads.presets.first(),
    val vpnState: VpnState = VpnState.DISCONNECTED,
    val stats: VpnStats = VpnStats(),
    val logs: List<LogEntry> = emptyList(),
    val activeXrayJson: String? = null,
    val isSyncing: Boolean = false,
    val coreSummary: String = XrayCoreController.detectCoreSummary()
)

sealed interface UiEvent {
    data class ShowMessage(val message: String, val isError: Boolean = false) : UiEvent
    data class RequestVpnPermission(val intent: Intent) : UiEvent
    data class ShowSecurityAlert(val sniffers: List<SecurityGuard.SnifferEntry>) : UiEvent
    data object OpenImportSheet : UiEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = VpnRepository(application.applicationContext)

    private val serversFlow = MutableStateFlow<List<ServerProfile>>(emptyList())
    private val packagesFlow = MutableStateFlow(DefaultPayloads.presets)
    private val isSyncingFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<UiEvent>()
    val events = _events.asSharedFlow()

    val uiState: StateFlow<MainUiState> = combine(
        repository.settingsFlow,
        serversFlow,
        packagesFlow,
        repository.selectedServerIdFlow,
        repository.selectedPayloadIdFlow,
        VpnStateHolder.vpnState,
        VpnStateHolder.stats,
        VpnStateHolder.logs,
        VpnStateHolder.activeMaskedConfigJson,
        isSyncingFlow
    ) { values ->
        val settings = values[0] as AppSettings
        @Suppress("UNCHECKED_CAST")
        val servers = values[1] as List<ServerProfile>
        @Suppress("UNCHECKED_CAST")
        val packages = values[2] as List<PayloadPackage>
        val selectedServerId = values[3] as String?
        val selectedPayloadId = values[4] as String
        val vpnState = values[5] as VpnState
        val stats = values[6] as VpnStats
        @Suppress("UNCHECKED_CAST")
        val logs = values[7] as List<LogEntry>
        val activeJson = values[8] as String?
        val syncing = values[9] as Boolean

        val selectedServer = servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()
        val selectedPayload = packages.firstOrNull { it.id == selectedPayloadId } ?: packages.first()

        MainUiState(
            settings = settings,
            servers = servers,
            packages = packages,
            selectedServer = selectedServer,
            selectedPayload = selectedPayload,
            vpnState = vpnState,
            stats = stats,
            logs = logs,
            activeXrayJson = activeJson,
            isSyncing = syncing,
            coreSummary = XrayCoreController.detectCoreSummary()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    init {
        XrayCoreController.applyVlessInsecureEnv(true)
        viewModelScope.launch {
            val (savedServers, savedPackages) = repository.loadEncryptedBundle()
            serversFlow.value = savedServers
            packagesFlow.value = savedPackages
            VpnStateHolder.appendLog(
                LogLevel.INFO,
                "Disconnected • Ready",
                null
            )
            // Check auto-sync if configured
            repository.settingsFlow.collect { settings ->
                XrayCoreController.applyVlessInsecureEnv(settings.allowVlessInsecure)
                if (settings.autoSyncOnLaunch && settings.githubSyncUrl.isNotBlank() && serversFlow.value.isEmpty()) {
                    syncFromGitHubUrl(settings.githubSyncUrl)
                }
                return@collect
            }
        }
    }

    fun selectServer(serverId: String) {
        viewModelScope.launch {
            repository.setSelectedServerId(serverId)
            val srv = serversFlow.value.firstOrNull { it.id == serverId }
            if (srv != null) {
                VpnStateHolder.appendLog(
                    LogLevel.INFO,
                    "Selected node: ${srv.name}",
                    srv
                )
            }
        }
    }

    fun selectPayload(payloadId: String) {
        viewModelScope.launch {
            repository.setSelectedPayloadId(payloadId)
            val pkg = packagesFlow.value.firstOrNull { it.id == payloadId }
            if (pkg != null) {
                VpnStateHolder.appendLog(
                    LogLevel.INFO,
                    "Selected package: ${pkg.name}",
                    uiState.value.selectedServer
                )
            }
        }
    }

    fun onPowerButtonClicked(context: Context) {
        val currentState = uiState.value.vpnState
        if (currentState == VpnState.CONNECTED || currentState == VpnState.CONNECTING) {
            disconnectVpn(context)
            return
        }

        val sniffers = SecurityGuard.detectInstalledSniffers(context)
        if (sniffers.isNotEmpty()) {
            VpnStateHolder.appendLog(
                LogLevel.ERROR,
                "Security Alert: Connection blocked (Packet sniffer detected).",
                null
            )
            viewModelScope.launch {
                _events.emit(UiEvent.ShowSecurityAlert(sniffers))
            }
            return
        }

        val server = uiState.value.selectedServer
        if (server == null) {
            viewModelScope.launch {
                _events.emit(UiEvent.ShowMessage("Import or sync a server config first.", isError = true))
                _events.emit(UiEvent.OpenImportSheet)
            }
            return
        }

        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            viewModelScope.launch {
                _events.emit(UiEvent.RequestVpnPermission(prepareIntent))
            }
        } else {
            startVpnService(context)
        }
    }

    fun startVpnService(context: Context) {
        val sniffers = SecurityGuard.detectInstalledSniffers(context)
        if (sniffers.isNotEmpty()) {
            VpnStateHolder.appendLog(
                LogLevel.ERROR,
                "Security Alert: Connection blocked (Packet sniffer detected).",
                null
            )
            viewModelScope.launch {
                _events.emit(UiEvent.ShowSecurityAlert(sniffers))
            }
            return
        }
        val state = uiState.value
        val server = state.selectedServer ?: return
        VpnStateHolder.pendingServer = server
        VpnStateHolder.pendingPayload = state.selectedPayload
        VpnStateHolder.pendingAllowVlessInsecure = state.settings.allowVlessInsecure
        VpnStateHolder.pendingSettings = state.settings

        val intent = Intent(context, PaoVpnService::class.java).apply {
            action = PaoVpnService.ACTION_CONNECT
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun disconnectVpn(context: Context) {
        val intent = Intent(context, PaoVpnService::class.java).apply {
            action = PaoVpnService.ACTION_DISCONNECT
        }
        context.startService(intent)
    }

    fun importConfigs(rawInput: String, passphrase: String = "") {
        viewModelScope.launch {
            runCatching {
                val parsed = V2RayUriParser.parseBatch(rawInput, passphrase)
                require(parsed.isNotEmpty()) {
                    "Could not parse any vless://, vmess://, ss://, or paovpn:// config."
                }
                val updated = serversFlow.value + parsed
                serversFlow.value = updated
                repository.saveEncryptedBundle(updated, packagesFlow.value)
                repository.setSelectedServerId(parsed.first().id)
                VpnStateHolder.appendLog(
                    LogLevel.SUCCESS,
                    "Imported ${parsed.size} server config(s).",
                    parsed.first()
                )
                _events.emit(UiEvent.ShowMessage("Imported ${parsed.size} server(s) successfully"))
            }.onFailure { err ->
                VpnStateHolder.appendLog(LogLevel.ERROR, "Import failed.", null)
                _events.emit(UiEvent.ShowMessage(err.message ?: "Import failed", isError = true))
            }
        }
    }

    fun addManualServer(
        name: String,
        countryCode: String,
        protocol: V2RayProtocol,
        address: String,
        port: Int,
        uuidOrPassword: String,
        ssMethod: String,
        security: SecurityType,
        transport: TransportType,
        hostHeader: String,
        sni: String,
        path: String,
        serviceName: String,
        headerType: String,
        allowInsecure: Boolean,
        sshUsername: String = "",
        remoteProxy: String = "",
        customPayload: String = "",
        dnsServer: String = "",
        dnsttNameserver: String = "",
        dnsttPublicKey: String = ""
    ) {
        viewModelScope.launch {
            if (address.isBlank()) {
                _events.emit(UiEvent.ShowMessage("Server Host / IP is required.", isError = true))
                return@launch
            }
            if (protocol.isSshMode && (sshUsername.isBlank() || uuidOrPassword.isBlank())) {
                _events.emit(UiEvent.ShowMessage("SSH Username and Password are required.", isError = true))
                return@launch
            }
            if (protocol == V2RayProtocol.SSH_SLOWDNS &&
                (dnsttNameserver.isBlank() || dnsttPublicKey.isBlank())
            ) {
                _events.emit(UiEvent.ShowMessage("SlowDNS Nameserver and Public Key are required.", isError = true))
                return@launch
            }
            if (!protocol.isSshMode && uuidOrPassword.isBlank()) {
                _events.emit(UiEvent.ShowMessage("UUID / Password is required.", isError = true))
                return@launch
            }

            val proxyParts = remoteProxy.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .trim('/')
                .split(":")
            val proxyHost = proxyParts.firstOrNull()?.trim().orEmpty()
            val proxyPort = proxyParts.getOrNull(1)?.trim()?.toIntOrNull() ?: 8080

            val finalName = name.ifBlank { "${protocol.label}-${countryCode.uppercase()}" }
            val profile = ServerProfile(
                name = finalName,
                countryCode = countryCode.uppercase().ifBlank { V2RayUriParser.inferCountryCode(finalName) },
                protocol = protocol,
                address = address.trim(),
                port = port,
                uuidOrPassword = uuidOrPassword.trim(),
                ssMethod = ssMethod.ifBlank { "aes-256-gcm" },
                security = security,
                transport = transport,
                host = hostHeader.trim(),
                sni = sni.trim(),
                path = path.ifBlank { "/" }.trim(),
                serviceName = serviceName.trim(),
                headerType = headerType.ifBlank { "none" },
                allowInsecure = allowInsecure,
                sshUsername = sshUsername.trim(),
                remoteProxyHost = proxyHost,
                remoteProxyPort = proxyPort,
                customPayload = customPayload.trim(),
                dnsServer = dnsServer.trim(),
                dnsttNameserver = dnsttNameserver.trim(),
                dnsttPublicKey = dnsttPublicKey.trim(),
                sourceTag = "Manual"
            )
            val updated = serversFlow.value + profile
            serversFlow.value = updated
            repository.saveEncryptedBundle(updated, packagesFlow.value)
            repository.setSelectedServerId(profile.id)
            VpnStateHolder.appendLog(
                LogLevel.SUCCESS,
                "Added node '${profile.name}'",
                profile
            )
            _events.emit(UiEvent.ShowMessage("Server '${profile.name}' added"))
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            val updated = serversFlow.value.filterNot { it.id == serverId }
            serversFlow.value = updated
            repository.saveEncryptedBundle(updated, packagesFlow.value)
            if (uiState.value.selectedServer?.id == serverId) {
                repository.setSelectedServerId(updated.firstOrNull()?.id)
            }
            _events.emit(UiEvent.ShowMessage("Server removed"))
        }
    }

    fun addCustomPayload(
        name: String,
        operatorTag: String,
        portOverride: Int?,
        transportOverride: TransportType?,
        securityOverride: SecurityType?,
        customHost: String,
        customPath: String,
        customSni: String,
        headerType: String
    ) {
        viewModelScope.launch {
            if (name.isBlank()) {
                _events.emit(UiEvent.ShowMessage("Package name is required.", isError = true))
                return@launch
            }
            val pkg = PayloadPackage(
                id = "custom_${System.currentTimeMillis()}",
                name = name.trim(),
                operatorTag = operatorTag.uppercase().ifBlank { "NET" }.take(6),
                subtitle = buildString {
                    append(transportOverride?.label ?: "Default")
                    portOverride?.let { append(" • Port $it") }
                    if (customHost.isNotBlank()) append(" • Host Override")
                },
                portOverride = portOverride,
                transportOverride = transportOverride,
                securityOverride = securityOverride,
                customHost = customHost.trim().takeIf { it.isNotBlank() },
                customPath = customPath.trim().takeIf { it.isNotBlank() },
                customSni = customSni.trim().takeIf { it.isNotBlank() },
                headerTypeOverride = headerType.takeIf { it.isNotBlank() && it != "none" },
                allowInsecureOverride = true
            )
            val updated = packagesFlow.value + pkg
            packagesFlow.value = updated
            repository.saveEncryptedBundle(serversFlow.value, updated)
            repository.setSelectedPayloadId(pkg.id)
            _events.emit(UiEvent.ShowMessage("Payload '${pkg.name}' saved & selected"))
        }
    }

    fun exportLockedConfig(
        server: ServerProfile,
        passphrase: String,
        lockOptions: LockOptions
    ): String {
        return ConfigCrypto.encryptServer(server, passphrase, lockOptions)
    }

    fun exportConfigString(server: ServerProfile, lockWithAes: Boolean): String {
        return if (lockWithAes || server.isLocked) {
            ConfigCrypto.encryptServer(server, "", server.lockOptions)
        } else {
            V2RayUriParser.exportPlainUri(server)
        }
    }

    fun lockServerInPlace(server: ServerProfile, lockOptions: LockOptions) {
        viewModelScope.launch {
            val updated = serversFlow.value.map {
                if (it.id == server.id) it.copy(isLocked = true, lockOptions = lockOptions) else it
            }
            serversFlow.value = updated
            repository.saveEncryptedBundle(updated, packagesFlow.value)
            _events.emit(UiEvent.ShowMessage("Config locked with AES-256 protection"))
        }
    }

    fun syncFromGitHubUrl(overrideUrl: String? = null, passphrase: String = "") {
        viewModelScope.launch {
            val url = VpnRepository.DEFAULT_GITHUB_SYNC_URL
            isSyncingFlow.value = true
            VpnStateHolder.appendLog(LogLevel.INFO, "Syncing online update from GitHub JSON…", null)
            runCatching {
                val payload = repository.fetchOnlineUpdate(url, passphrase)
                repository.updateSettings { current ->
                    current.copy(
                        configVersion = payload.version,
                        marqueeNotice = payload.notice,
                        githubSyncUrl = url,
                        telegramUrl = payload.telegramUrl ?: current.telegramUrl
                    )
                }

                // Replace previous GitHub-synced servers while keeping manually imported ones
                val manualServers = serversFlow.value.filter { it.sourceTag != "GitHub Sync" && it.sourceTag != "Online Sync" }
                val mergedServers = if (payload.servers.isNotEmpty()) {
                    manualServers + payload.servers
                } else {
                    serversFlow.value
                }

                val mergedPackages = if (payload.packages.isNotEmpty()) {
                    (DefaultPayloads.presets + payload.packages).distinctBy { it.id }
                } else {
                    packagesFlow.value
                }

                serversFlow.value = mergedServers
                packagesFlow.value = mergedPackages
                repository.saveEncryptedBundle(mergedServers, mergedPackages)
                if (uiState.value.selectedServer == null && mergedServers.isNotEmpty()) {
                    repository.setSelectedServerId(mergedServers.first().id)
                }

                VpnStateHolder.appendLog(
                    LogLevel.SUCCESS,
                    "Update complete: Config v${payload.version}",
                    null
                )
                _events.emit(UiEvent.ShowMessage("Updated to Config v${payload.version} (${payload.servers.size} servers)"))
            }.onFailure { err ->
                VpnStateHolder.appendLog(LogLevel.ERROR, "Online sync failed.", null)
                _events.emit(UiEvent.ShowMessage("Sync failed: ${err.message}", isError = true))
            }
            isSyncingFlow.value = false
        }
    }

    fun saveSettings(
        githubUrl: String,
        telegramUrl: String,
        marqueeNotice: String,
        configVersion: String,
        allowVlessInsecure: Boolean,
        autoSyncOnLaunch: Boolean,
        localSocksPort: Int = 10808,
        localHttpPort: Int = 10809,
        udpgwPort: Int = 7300,
        httpProtocolVersion: String = "HTTP/1.1"
    ) {
        viewModelScope.launch {
            XrayCoreController.applyVlessInsecureEnv(allowVlessInsecure)
            repository.updateSettings {
                it.copy(
                    githubSyncUrl = githubUrl.trim(),
                    telegramUrl = telegramUrl.trim().ifBlank { "https://t.me/" },
                    marqueeNotice = marqueeNotice.trim().ifBlank { it.marqueeNotice },
                    configVersion = configVersion.trim().ifBlank { it.configVersion },
                    allowVlessInsecure = allowVlessInsecure,
                    autoSyncOnLaunch = autoSyncOnLaunch,
                    localSocksPort = localSocksPort.coerceIn(1024, 65535),
                    localHttpPort = localHttpPort.coerceIn(1024, 65535),
                    udpgwPort = udpgwPort.coerceIn(1, 65535),
                    httpProtocolVersion = httpProtocolVersion.ifBlank { "HTTP/1.1" }
                )
            }
            _events.emit(UiEvent.ShowMessage("Settings saved"))
        }
    }

    fun getMaskedXrayConfigPreview(): String {
        val state = uiState.value
        val server = state.selectedServer
            ?: return "{\n  \"status\": \"No server selected\"\n}"
        return XrayConfigBuilder.buildJson(
            server = server,
            payload = state.selectedPayload,
            globalAllowVlessInsecure = state.settings.allowVlessInsecure,
            redactSensitive = true
        )
    }

    fun clearLogs() {
        VpnStateHolder.clearLogs()
    }
}
