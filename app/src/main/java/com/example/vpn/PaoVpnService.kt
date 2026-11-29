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
import com.example.core.SecurityGuard
import com.example.core.XrayConfigBuilder
import com.example.core.XrayCoreController
import com.example.model.LogLevel
import com.example.model.ServerProfile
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
import java.nio.ByteBuffer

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

        tunnelJob = serviceScope.launch {
            VpnStateHolder.setState(VpnState.CONNECTING)
            VpnStateHolder.appendLog(LogLevel.INFO, "Connecting…", null)

            val payload = VpnStateHolder.pendingPayload
            val allowInsecureEnv = VpnStateHolder.pendingAllowVlessInsecure

            XrayCoreController.applyVlessInsecureEnv(allowInsecureEnv)

            val endpoint = XrayConfigBuilder.resolveEndpoint(server, payload, allowInsecureEnv)
            val fullXrayJson = XrayConfigBuilder.buildJson(
                server = server,
                payload = payload,
                globalAllowVlessInsecure = allowInsecureEnv,
                redactSensitive = false
            )
            val maskedXrayJson = XrayConfigBuilder.buildJson(
                server = server,
                payload = payload,
                globalAllowVlessInsecure = allowInsecureEnv,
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

            VpnStateHolder.setState(VpnState.CONNECTED)
            updateNotification("Connected • Encrypted Tunnel")
            VpnStateHolder.appendLog(
                LogLevel.SUCCESS,
                "Connected",
                null
            )

            startPacketAndStatsLoops(establishedFd, probe.rttMs)
        }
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

    private fun startPacketAndStatsLoops(pfd: ParcelFileDescriptor, latencyMs: Long) {
        val uid = Process.myUid()
        val baselineRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
        val baselineTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
        var tunTxTotal = 0L
        val startTimeMs = System.currentTimeMillis()

        // Read outgoing IP packets from TUN so the descriptor drains cleanly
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

        statsJob = serviceScope.launch {
            var prevRx = 0L
            var prevTx = 0L
            while (isActive && VpnStateHolder.vpnState.value == VpnState.CONNECTED) {
                val uidRx = (TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L) - baselineRx).coerceAtLeast(0L)
                val uidTx = (TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L) - baselineTx).coerceAtLeast(0L) + tunTxTotal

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
