package com.example.model

import java.util.UUID

enum class V2RayProtocol(val label: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    SHADOWSOCKS("Shadowsocks")
}

enum class TransportType(val wireValue: String, val label: String) {
    WS("ws", "WebSocket"),
    GRPC("grpc", "gRPC"),
    TCP("tcp", "TCP"),
    HTTP("http", "HTTP/2")
}

enum class SecurityType(val wireValue: String, val label: String) {
    NONE("none", "None (Plain)"),
    TLS("tls", "TLS"),
    REALITY("reality", "Reality")
}

enum class VpnState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

enum class LogLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR
}

data class LockOptions(
    val hideIp: Boolean = true,
    val hideUuid: Boolean = true,
    val hideHost: Boolean = true,
    val lockEdit: Boolean = true
)

data class ServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val countryCode: String = "GL",
    val protocol: V2RayProtocol,
    val address: String,
    val port: Int,
    val uuidOrPassword: String,
    val alterId: Int = 0,
    val encryption: String = "none",
    val ssMethod: String = "aes-256-gcm",
    val security: SecurityType = SecurityType.NONE,
    val transport: TransportType = TransportType.WS,
    val sni: String = "",
    val host: String = "",
    val path: String = "/",
    val serviceName: String = "",
    val headerType: String = "none",
    val allowInsecure: Boolean = true,
    val isLocked: Boolean = false,
    val lockOptions: LockOptions = LockOptions(),
    val sourceTag: String = "Manual"
)

data class PayloadPackage(
    val id: String,
    val name: String,
    val operatorTag: String,
    val subtitle: String,
    val portOverride: Int? = null,
    val transportOverride: TransportType? = null,
    val securityOverride: SecurityType? = null,
    val customHost: String? = null,
    val customPath: String? = null,
    val customSni: String? = null,
    val headerTypeOverride: String? = null,
    val allowInsecureOverride: Boolean? = null
)

data class VpnStats(
    val downloadBytes: Long = 0L,
    val uploadBytes: Long = 0L,
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val connectedDurationSec: Long = 0L,
    val latencyMs: Long? = null
)

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val message: String
)

data class AppSettings(
    val configVersion: String = "1.0.0",
    val marqueeNotice: String = "PAO V2Ray NET • Ad-Free & Unlimited • Supports VLESS, VMess, Shadowsocks on Ports 80, 8080, 8880 & 443",
    val githubSyncUrl: String = "",
    val telegramUrl: String = "https://t.me/",
    val allowVlessInsecure: Boolean = true,
    val autoSyncOnLaunch: Boolean = false
)

data class OnlineUpdatePayload(
    val version: String,
    val notice: String,
    val telegramUrl: String?,
    val servers: List<ServerProfile>,
    val packages: List<PayloadPackage>
)

object DefaultPayloads {
    val presets: List<PayloadPackage> = listOf(
        PayloadPackage(
            id = "auto_default",
            name = "Auto • Config Default",
            operatorTag = "AUTO",
            subtitle = "Use original server port, transport & SNI/Host"
        ),
        PayloadPackage(
            id = "ws_port_80",
            name = "Port 80 • WebSocket Plain",
            operatorTag = "WS80",
            subtitle = "Non-TLS VLESS/VMess bypass via Port 80 WS",
            portOverride = 80,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            allowInsecureOverride = true
        ),
        PayloadPackage(
            id = "ws_port_8080",
            name = "Port 8080 • WS HTTP Host",
            operatorTag = "8080",
            subtitle = "Proxy WS tunnel on Port 8080 with custom Host",
            portOverride = 8080,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            headerTypeOverride = "http",
            allowInsecureOverride = true
        ),
        PayloadPackage(
            id = "ws_port_8880",
            name = "Port 8880 • Plain VLESS/VMess",
            operatorTag = "8880",
            subtitle = "Non-TLS Port 8880 (XRAY_VLESS_ALLOW_INSECURE=1)",
            portOverride = 8880,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            allowInsecureOverride = true
        ),
        PayloadPackage(
            id = "tls_port_443",
            name = "Port 443 • TLS WebSocket",
            operatorTag = "TLS",
            subtitle = "Encrypted TLS 1.3 + WebSocket on Port 443",
            portOverride = 443,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.TLS
        ),
        PayloadPackage(
            id = "grpc_port_443",
            name = "Port 443 • gRPC TLS",
            operatorTag = "gRPC",
            subtitle = "HTTP/2 multiplexed gRPC stream on Port 443",
            portOverride = 443,
            transportOverride = TransportType.GRPC,
            securityOverride = SecurityType.TLS
        ),
        PayloadPackage(
            id = "tcp_http_80",
            name = "TCP + HTTP Header (Port 80)",
            operatorTag = "HTTP",
            subtitle = "Custom HTTP Host header obfuscation on Port 80",
            portOverride = 80,
            transportOverride = TransportType.TCP,
            securityOverride = SecurityType.NONE,
            headerTypeOverride = "http",
            allowInsecureOverride = true
        )
    )
}
