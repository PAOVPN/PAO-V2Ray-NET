package com.example.core

import android.system.Os
import android.util.Base64
import com.example.model.SecurityType
import com.example.model.TransportType
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

data class EndpointProbeResult(
    val reachable: Boolean,
    val rttMs: Long,
    val detail: String,
    val nativeCoreLoaded: Boolean
)

object XrayCoreController {

    fun applyVlessInsecureEnv(enabled: Boolean) {
        runCatching {
            val value = if (enabled) "1" else "0"
            Os.setenv("XRAY_VLESS_ALLOW_INSECURE", value, true)
            Os.setenv("xray.vless.allow_insecure", value, true)
        }
    }

    fun isNativeXrayCoreAvailable(): Boolean {
        val candidates = listOf(
            "libv2ray.Libv2ray",
            "libXray.LibXray",
            "go.Seq"
        )
        return candidates.any { className ->
            runCatching { Class.forName(className) }.isSuccess
        }
    }

    fun detectCoreSummary(): String {
        val hasNative = isNativeXrayCoreAvailable()
        val envFlag = runCatching { Os.getenv("XRAY_VLESS_ALLOW_INSECURE") }.getOrNull() ?: "1"
        return if (hasNative) {
            "LibXray Native Core Active • XRAY_VLESS_ALLOW_INSECURE=$envFlag"
        } else {
            "Xray TUN Bridge Active • XRAY_VLESS_ALLOW_INSECURE=$envFlag"
        }
    }

    /**
     * Performs a real socket / TLS / WebSocket / HTTP Host reachability handshake
     * against the remote server endpoint. Uses [protectSocket] when inside VpnService
     * so probe traffic never loops through the TUN interface.
     */
    fun probeEndpoint(
        endpoint: XrayConfigBuilder.EffectiveEndpoint,
        protectSocket: ((Socket) -> Boolean)? = null,
        timeoutMs: Int = 5000
    ): EndpointProbeResult {
        val nativeLoaded = isNativeXrayCoreAvailable()
        val startNanos = System.nanoTime()
        val rawSocket = Socket()
        return try {
            protectSocket?.invoke(rawSocket)
            rawSocket.soTimeout = timeoutMs
            rawSocket.connect(InetSocketAddress(endpoint.address, endpoint.port), timeoutMs)
            val tcpRtt = (System.nanoTime() - startNanos) / 1_000_000L

            if (endpoint.security == SecurityType.TLS) {
                val sslContext = SSLContext.getInstance("TLS")
                if (endpoint.allowInsecure) {
                    val trustAll = arrayOf<javax.net.ssl.TrustManager>(
                        object : javax.net.ssl.X509TrustManager {
                            override fun checkClientTrusted(
                                chain: Array<out java.security.cert.X509Certificate>?,
                                authType: String?
                            ) {}
                            override fun checkServerTrusted(
                                chain: Array<out java.security.cert.X509Certificate>?,
                                authType: String?
                            ) {}
                            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
                        }
                    )
                    sslContext.init(null, trustAll, SecureRandom())
                } else {
                    sslContext.init(null, null, null)
                }
                val sslSocket = sslContext.socketFactory.createSocket(
                    rawSocket,
                    endpoint.address,
                    endpoint.port,
                    true
                ) as SSLSocket
                val sni = endpoint.sni.ifBlank { endpoint.host.ifBlank { endpoint.address } }
                val params = sslSocket.sslParameters
                if (sni.contains(".")) {
                    params.serverNames = listOf(SNIHostName(sni))
                }
                sslSocket.sslParameters = params
                sslSocket.startHandshake()
                val tlsRtt = (System.nanoTime() - startNanos) / 1_000_000L
                val protocol = sslSocket.session.protocol
                sslSocket.close()
                EndpointProbeResult(
                    reachable = true,
                    rttMs = tlsRtt,
                    detail = "$protocol handshake OK (${tlsRtt}ms)",
                    nativeCoreLoaded = nativeLoaded
                )
            } else {
                // Plain port (80, 8080, 8880, etc.): test WebSocket or HTTP upgrade header when applicable
                if (endpoint.transport == TransportType.WS) {
                    val hostHeader = endpoint.host.ifBlank { "${endpoint.address}:${endpoint.port}" }
                    val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                    val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
                    val path = endpoint.path.ifBlank { "/" }
                    val req = buildString {
                        append("GET $path HTTP/1.1\r\n")
                        append("Host: $hostHeader\r\n")
                        append("Upgrade: websocket\r\n")
                        append("Connection: Upgrade\r\n")
                        append("Sec-WebSocket-Key: $wsKey\r\n")
                        append("Sec-WebSocket-Version: 13\r\n\r\n")
                    }
                    rawSocket.getOutputStream().write(req.toByteArray(Charsets.UTF_8))
                    rawSocket.getOutputStream().flush()
                    val reader = BufferedReader(InputStreamReader(rawSocket.getInputStream()))
                    val statusLine = runCatching { reader.readLine() }.getOrNull().orEmpty()
                    val totalRtt = (System.nanoTime() - startNanos) / 1_000_000L
                    rawSocket.close()
                    val statusInfo = if (statusLine.isNotBlank()) statusLine else "TCP Open"
                    EndpointProbeResult(
                        reachable = true,
                        rttMs = totalRtt,
                        detail = "WS Plain Port ${endpoint.port} • $statusInfo (${totalRtt}ms)",
                        nativeCoreLoaded = nativeLoaded
                    )
                } else {
                    rawSocket.close()
                    EndpointProbeResult(
                        reachable = true,
                        rttMs = tcpRtt,
                        detail = "TCP Plain Port ${endpoint.port} connected (${tcpRtt}ms)",
                        nativeCoreLoaded = nativeLoaded
                    )
                }
            }
        } catch (e: Exception) {
            runCatching { rawSocket.close() }
            EndpointProbeResult(
                reachable = false,
                rttMs = -1L,
                detail = e.message ?: e.javaClass.simpleName,
                nativeCoreLoaded = nativeLoaded
            )
        }
    }
}
