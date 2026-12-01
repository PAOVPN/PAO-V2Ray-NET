package com.example.model

import java.util.UUID

enum class V2RayProtocol(val label: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    SHADOWSOCKS("Shadowsocks"),
    SSH_PROXY("SSH + Proxy"),
    SSH_WS("SSH + WS/WSS"),
    SSH_DIRECT("Direct SSH"),
    SSH_SLOWDNS("SlowDNS (DNSTT)");

    val isSshMode: Boolean
        get() = this == SSH_PROXY || this == SSH_WS || this == SSH_DIRECT || this == SSH_SLOWDNS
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
    val sshUsername: String = "",
    val remoteProxyHost: String = "",
    val remoteProxyPort: Int = 8080,
    val customPayload: String = "",
    val dnsServer: String = "",
    val dnsttNameserver: String = "",
    val dnsttPublicKey: String = "",
    val isLocked: Boolean = false,
    val lockOptions: LockOptions = LockOptions(),
    val sourceTag: String = "Manual",
    val networkLabel: String = ""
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
    val marqueeNotice: String = "PAO V2Ray NET • Ad-Free & Unlimited • Supports VLESS, VMess, Shadowsocks & SSH Payload Tunnel",
    val githubSyncUrl: String = "https://raw.githubusercontent.com/PAOVPN/PAO-V2Ray-NET/main/PAO-V2ray.json",
    val telegramUrl: String = "https://t.me/HiInternets",
    val allowVlessInsecure: Boolean = true,
    val autoSyncOnLaunch: Boolean = false,
    val localSocksPort: Int = 10808,
    val localHttpPort: Int = 10809,
    val udpgwPort: Int = 7300,
    val httpProtocolVersion: String = "HTTP/1.1",
    val customUserAgent: String = DEFAULT_USER_AGENT
) {
    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    }
}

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
            subtitle = "Use server default settings"
        ),
        PayloadPackage(
            id = "mm_sim_bypass",
            name = "🇲🇲 MPT / ATOM / Ooredoo / Mytel (Myanmar Sim Bypass)",
            operatorTag = "MM",
            subtitle = "Myanmar Sim Bypass • Port 80 WS / HTTP",
            portOverride = 80,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            headerTypeOverride = "http",
            allowInsecureOverride = true
        ),
        PayloadPackage(
            id = "th_ais_80",
            name = "🇹🇭 AIS Free / Social Package (Port 80 • WebSocket)",
            operatorTag = "AIS",
            subtitle = "Port 80 • WebSocket Plain",
            portOverride = 80,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            allowInsecureOverride = true
        ),
        PayloadPackage(
            id = "th_dtac_8080",
            name = "🇹🇭 Dtac Gaming / Viber Package (Port 8080 • WS Host)",
            operatorTag = "DTAC",
            subtitle = "Port 8080 • WS Host",
            portOverride = 8080,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            headerTypeOverride = "http",
            allowInsecureOverride = true
        ),
        PayloadPackage(
            id = "th_true_443",
            name = "🇹🇭 TrueID / TrueMove Package (Port 443 • TLS / SNI)",
            operatorTag = "TRUE",
            subtitle = "Port 443 • TLS / SNI",
            portOverride = 443,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.TLS
        ),
        PayloadPackage(
            id = "all_sim_8880",
            name = "🌐 All Sim & WiFi Bypass (Port 8880)",
            operatorTag = "8880",
            subtitle = "Port 8880 • Plain VLESS/VMess (XRAY_VLESS_ALLOW_INSECURE=1)",
            portOverride = 8880,
            transportOverride = TransportType.WS,
            securityOverride = SecurityType.NONE,
            allowInsecureOverride = true
        )
    )
}
