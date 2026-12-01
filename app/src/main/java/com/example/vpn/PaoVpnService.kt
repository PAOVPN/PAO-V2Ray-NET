package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.core.DnsttController
import com.example.core.PayloadEngine
import com.example.core.SecurityGuard
import com.example.core.SshTunnelEngine
import com.example.core.Tun2SocksBridge
import com.example.core.XrayConfigBuilder
import com.example.core.XrayCoreController
import com.example.model.LogLevel
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.V2RayProtocol
import com.example.model.VpnState
import com.example.model.VpnStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

class PaoVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"
        private const val CHANNEL_ID = "pao_vpn_tunnel_channel"
        private const val NOTIFICATION_ID = 2048
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelFd: ParcelFileDescriptor? = null
    private var tunnelJob: Job? = null
    private var statsJob: Job? = null
    private var nativeCoreInstance: Any? = null
    private var sshEngine: SshTunnelEngine? = null
    private var dnsttController: DnsttController? = null
    private var tun2SocksBridge: Tun2SocksBridge? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopVpnTunnel(userInitiated = true)
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val detectedSniffers = SecurityGuard.detectInstalledSniffers(this)
                if (detectedSniffers.isNotEmpty()) {
                    VpnStateHolder.appendLog(
                        LogLevel.ERROR,
                        "Security Alert: Packet sniffer detected. Connection blocked.",
                        null
                    )
                    VpnStateHolder.setState(VpnState.DISCONNECTED)
                    stopSelf()
                    return START_NOT_STICKY
                }
                val server = VpnStateHolder.pendingServer
                if (server == null) {
                    VpnStateHolder.appendLog(LogLevel.ERROR, "Disconnected: No node selected.", null)
                    VpnStateHolder.setState(VpnState.DISCONNECTED)
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithStatus("Connecting…")
                connectTunnel(server)
                return START_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun connectTunnel(server: ServerProfile) {
        tunnelJob?.cancel()
        statsJob?.cancel()
        runCatching { tun2SocksBridge?.stop() }
        tun2SocksBridge = null
        runCatching { sshEngine?.stop() }
        sshEngine = null
        runCatching { dnsttController?.stop() }
        dnsttController = null

        tunnelJob = serviceScope.launch {
            VpnStateHolder.setState(VpnState.CONNECTING)
            VpnStateHolder.appendLog(LogLevel.INFO, "Connecting…", null)

            val settings = VpnStateHolder.pendingSettings
            val payload = VpnStateHolder.pendingPayload
            val allowInsecureEnv = VpnStateHolder.pendingAllowVlessInsecure

            if (server.protocol.isSshMode) {
                val sshConnectedRtt = runCatching {
                    connectSshWithPayload(server, settings)
                }.getOrElse {
                    VpnStateHolder.appendLog(LogLevel.ERROR, "Disconnected (Connection failed)", null)
                    stopVpnTunnel(userInitiated = false)
                    return@launch
                }

                val establishedFd = establishTunInterface()
                if (establishedFd == null) {
                    VpnStateHolder.appendLog(LogLevel.ERROR, "Disconnected", null)
                    stopVpnTunnel(userInitiated = false)
                    return@launch
                }
                tunnelFd = establishedFd

                val bridge = Tun2SocksBridge()
                val bridged = bridge.start(
                    context = this@PaoVpnService,
                    tunFd = establishedFd,
                    socksPort = settings.localSocksPort,
                    udpgwPort = settings.udpgwPort
                )
                if (bridged) {
                    tun2SocksBridge = bridge
                }

                VpnStateHolder.setState(VpnState.CONNECTED)
                updateNotification("Connected • Encrypted Tunnel")
                VpnStateHolder.appendLog(LogLevel.SUCCESS, "Connected", null)
                startPacketAndStatsLoops(establishedFd, sshConnectedRtt, drainTun = !bridged)
                return@launch
            }

            XrayCoreController.applyVlessInsecureEnv(allowInsecureEnv)

            val endpoint = XrayConfigBuilder.resolveEndpoint(server, payload, allowInsecureEnv)
            val fullXrayJson = XrayConfigBuilder.buildJson(
                server = server,
                payload = payload,
                globalAllowVlessInsecure = allowInsecureEnv,
                socksPort = settings.localSocksPort,
                httpPort = settings.localHttpPort,
                redactSensitive = false
            )
            val maskedXrayJson = XrayConfigBuilder.buildJson(
                server = server,
                payload = payload,
                globalAllowVlessInsecure = allowInsecureEnv,
                socksPort = settings.localSocksPort,
                httpPort = settings.localHttpPort,
                redactSensitive = true
            )
            VpnStateHolder.setActiveMaskedConfigJson(maskedXrayJson)

            // Real protected socket handshake / probe
            val probe = XrayCoreController.probeEndpoint(
                endpoint = endpoint,
                protectSocket = { socket -> protect(socket) },
                timeoutMs = 6000
            )

            if (!probe.reachable) {
                VpnStateHolder.appendLog(
                    LogLevel.ERROR,
                    "Disconnected (Connection failed)",
                    null
                )
                stopVpnTunnel(userInitiated = false)
                return@launch
            }

            // Start native LibXray / Libv2ray via reflection if .aar is present in app/libs
            tryStartNativeLibXray(fullXrayJson, server)

            // Establish Android TUN interface
            val establishedFd = establishTunInterface()
            if (establishedFd == null) {
                VpnStateHolder.appendLog(LogLevel.ERROR, "Disconnected", null)
                stopVpnTunnel(userInitiated = false)
                return@launch
            }
            tunnelFd = establishedFd

            val bridge = Tun2SocksBridge()
            val bridged = bridge.start(
                context = this@PaoVpnService,
                tunFd = establishedFd,
                socksPort = settings.localSocksPort,
                udpgwPort = settings.udpgwPort
            )
            if (bridged) {
                tun2SocksBridge = bridge
            }

            VpnStateHolder.setState(VpnState.CONNECTED)
            updateNotification("Connected • Encrypted Tunnel")
            VpnStateHolder.appendLog(
                LogLevel.SUCCESS,
                "Connected",
                null
            )

            startPacketAndStatsLoops(establishedFd, probe.rttMs, drainTun = !bridged)
        }
    }

    private fun connectSshWithPayload(
        server: ServerProfile,
        settings: com.example.model.AppSettings
    ): Long {
        val startNanos = System.nanoTime()

        if (server.protocol == V2RayProtocol.SSH_SLOWDNS) {
            val dnstt = DnsttController()
            val localDnsForwardPort = dnstt.start(
                context = this,
                dnsServer = server.dnsServer.ifBlank { "1.1.1.1" },
                nameserver = server.dnsttNameserver,
                publicKey = server.dnsttPublicKey
            )
            dnsttController = dnstt

            val dnsttSocket = Socket()
            protect(dnsttSocket)
            dnsttSocket.soTimeout = 15_000
            dnsttSocket.connect(InetSocketAddress("127.0.0.1", localDnsForwardPort), 8_000)

            val engine = SshTunnelEngine(
                socket = dnsttSocket,
                inputStream = dnsttSocket.getInputStream(),
                outputStream = dnsttSocket.getOutputStream(),
                username = server.sshUsername,
                password = server.uuidOrPassword,
                localSocksPort = settings.localSocksPort,
                localHttpPort = settings.localHttpPort,
                udpgwPort = settings.udpgwPort
            )
            engine.connectAndStartListeners()
            sshEngine = engine
            dnsttSocket.soTimeout = 0
            return ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
        }

        val connectHost: String
        val connectPort: Int
        when (server.protocol) {
            V2RayProtocol.SSH_PROXY -> {
                connectHost = server.remoteProxyHost.ifBlank { server.address }
                connectPort = if (server.remoteProxyHost.isNotBlank() && server.remoteProxyPort > 0) {
                    server.remoteProxyPort
                } else {
                    server.port
                }
            }
            V2RayProtocol.SSH_WS, V2RayProtocol.SSH_DIRECT -> {
                connectHost = server.address
                connectPort = server.port
            }
            else -> {
                connectHost = server.address
                connectPort = server.port
            }
        }

        val tcpSocket = Socket()
        protect(tcpSocket)
        tcpSocket.tcpNoDelay = true
        tcpSocket.soTimeout = 10_000
        tcpSocket.connect(InetSocketAddress(connectHost, connectPort), 8_000)

        val useTls = (server.protocol == V2RayProtocol.SSH_WS || server.protocol == V2RayProtocol.SSH_DIRECT) &&
            (server.security == SecurityType.TLS || server.port in setOf(443, 8443, 2053, 2083, 2087, 2096))

        val activeSocket: Socket = if (useTls) {
            val sslContext = SSLContext.getInstance("TLS")
            if (server.allowInsecure) {
                val trustAll = arrayOf<javax.net.ssl.TrustManager>(
                    object : X509TrustManager {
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
            val sslSock = sslContext.socketFactory.createSocket(
                tcpSocket,
                connectHost,
                connectPort,
                true
            ) as SSLSocket
            val sniHost = server.sni.ifBlank { server.host.ifBlank { server.address } }
            val sslParams = sslSock.sslParameters
            if (sniHost.contains(".")) {
                sslParams.serverNames = listOf(SNIHostName(sniHost))
            }
            sslSock.sslParameters = sslParams
            sslSock.startHandshake()
            sslSock
        } else {
            tcpSocket
        }

        val payloadTemplate = server.customPayload.ifBlank {
            PayloadEngine.defaultPayloadForMode(
                isWebSocket = server.protocol == V2RayProtocol.SSH_WS,
                isProxy = server.protocol == V2RayProtocol.SSH_PROXY
            )
        }

        val payloadCtx = PayloadEngine.PayloadContext(
            targetHost = server.address,
            targetPort = server.port,
            sni = server.sni,
            hostHeader = server.host,
            userAgent = settings.customUserAgent,
            httpProtocol = settings.httpProtocolVersion
        )

        val sshInputStream = if (payloadTemplate.isNotBlank()) {
            PayloadEngine.injectAndAwaitUpgrade(
                outputStream = activeSocket.getOutputStream(),
                inputStream = activeSocket.getInputStream(),
                template = payloadTemplate,
                context = payloadCtx
            ).bufferedInput
        } else {
            activeSocket.getInputStream()
        }

        val engine = SshTunnelEngine(
            socket = activeSocket,
            inputStream = sshInputStream,
            outputStream = activeSocket.getOutputStream(),
            username = server.sshUsername,
            password = server.uuidOrPassword,
            localSocksPort = settings.localSocksPort,
            localHttpPort = settings.localHttpPort,
            udpgwPort = settings.udpgwPort
        )
        engine.connectAndStartListeners()
        sshEngine = engine
        activeSocket.soTimeout = 0
        return ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
    }

    private fun establishTunInterface(): ParcelFileDescriptor? {
        return runCatching {
            val builder = Builder()
                .setSession("PAO V2Ray NET")
                .setMtu(1500)
                .addAddress("10.0.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")

            // Prevent app loop
            runCatching { builder.addDisallowedApplication(packageName) }

            builder.establish()
        }.getOrNull()
    }

    private fun startPacketAndStatsLoops(
        pfd: ParcelFileDescriptor,
        latencyMs: Long,
        drainTun: Boolean = true
    ) {
        val uid = Process.myUid()
        val baselineRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
        val baselineTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
        var tunTxTotal = 0L
        val startTimeMs = System.currentTimeMillis()

        // Read outgoing IP packets from TUN only when native tun2socks isn't already reading the fd
        if (drainTun) {
            serviceScope.launch {
                val input = FileInputStream(pfd.fileDescriptor)
                val buffer = ByteBuffer.allocate(32767)
                try {
                    while (isActive && VpnStateHolder.vpnState.value == VpnState.CONNECTED) {
                        val readBytes = input.read(buffer.array())
                        if (readBytes > 0) {
                            tunTxTotal += readBytes
                            buffer.clear()
                        } else if (readBytes < 0) {
                            break
                        } else {
                            delay(20)
                        }
                    }
                } catch (_: Exception) {
                    // Tunnel closed
                }
            }
        }

        statsJob = serviceScope.launch {
            var prevRx = 0L
            var prevTx = 0L
            while (isActive && VpnStateHolder.vpnState.value == VpnState.CONNECTED) {
                val sshRx = sshEngine?.rxBytes?.get() ?: 0L
                val sshTx = sshEngine?.txBytes?.get() ?: 0L
                val uidRx = (TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L) - baselineRx).coerceAtLeast(0L) + sshRx
                val uidTx = (TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L) - baselineTx).coerceAtLeast(0L) + tunTxTotal + sshTx

                val rxSpeed = (uidRx - prevRx).coerceAtLeast(0L)
                val txSpeed = (uidTx - prevTx).coerceAtLeast(0L)
                prevRx = uidRx
                prevTx = uidTx

                val elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
                VpnStateHolder.updateStats(
                    VpnStats(
                        downloadBytes = uidRx,
                        uploadBytes = uidTx,
                        downloadSpeedBps = rxSpeed,
                        uploadSpeedBps = txSpeed,
                        connectedDurationSec = elapsedSec,
                        latencyMs = latencyMs
                    )
                )
                delay(1000L)
            }
        }
    }

    private fun tryStartNativeLibXray(configJson: String, server: ServerProfile): Boolean {
        return runCatching {
            val clazz = Class.forName("libv2ray.Libv2ray")
            val newPointMethod = clazz.methods.firstOrNull { it.name == "newV2RayPoint" }
            if (newPointMethod != null) {
                val point = if (newPointMethod.parameterCount == 2) {
                    newPointMethod.invoke(null, null, false)
                } else {
                    newPointMethod.invoke(null, null)
                }
                if (point != null) {
                    point.javaClass.methods.firstOrNull { it.name == "setConfigureFileContent" }
                        ?.invoke(point, configJson)
                    point.javaClass.methods.firstOrNull { it.name == "setDomainName" }
                        ?.invoke(point, "${server.address}:${server.port}")
                    point.javaClass.methods.firstOrNull { it.name == "runLoop" }
                        ?.invoke(point, false)
                    nativeCoreInstance = point
                    return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun stopVpnTunnel(userInitiated: Boolean) {
        tunnelJob?.cancel()
        statsJob?.cancel()

        runCatching { tun2SocksBridge?.stop() }
        tun2SocksBridge = null

        runCatching { sshEngine?.stop() }
        sshEngine = null

        runCatching { dnsttController?.stop() }
        dnsttController = null

        runCatching {
            nativeCoreInstance?.let { point ->
                point.javaClass.methods.firstOrNull { it.name == "stopLoop" }?.invoke(point)
            }
        }
        nativeCoreInstance = null

        runCatching { tunnelFd?.close() }
        tunnelFd = null

        VpnStateHolder.setState(VpnState.DISCONNECTED)
        VpnStateHolder.updateStats(VpnStats())
        if (userInitiated) {
            VpnStateHolder.appendLog(LogLevel.WARN, "Disconnected", null)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        VpnStateHolder.appendLog(LogLevel.WARN, "Disconnected", null)
        stopVpnTunnel(userInitiated = false)
        super.onRevoke()
    }

    override fun onDestroy() {
        runCatching { tunnelFd?.close() }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithStatus(statusText: String) {
        val notification = buildNotification(statusText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(statusText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, PaoVpnService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Disconnect", disconnectPending)
            .build()
    }
}
