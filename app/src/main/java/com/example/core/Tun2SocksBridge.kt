package com.example.core

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Bridges Android's VPN TUN descriptor to the local SOCKS5 proxy (`127.0.0.1:<socksPort>`)
 * using `libtun2socks.so` (badvpn-tun2socks) or Go-mobile `tun2socks` AAR if packaged.
 */
class Tun2SocksBridge {

    @Volatile
    private var tun2SocksProcess: Process? = null

    @Volatile
    private var goTun2SocksActive: Boolean = false

    val isNativeBridgeActive: Boolean
        get() = tun2SocksProcess != null || goTun2SocksActive

    fun start(
        context: Context,
        tunFd: ParcelFileDescriptor,
        socksPort: Int,
        udpgwPort: Int,
        mtu: Int = 1500
    ): Boolean {
        stop()

        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val tun2SocksBin = File(nativeLibDir, "libtun2socks.so")
        if (tun2SocksBin.exists() && tun2SocksBin.canExecute()) {
            val cmd = listOf(
                tun2SocksBin.absolutePath,
                "--netif-ipaddr", "10.0.0.2",
                "--netif-netmask", "255.255.255.0",
                "--socks-server-addr", "127.0.0.1:$socksPort",
                "--tunfd", tunFd.fd.toString(),
                "--tunmtu", mtu.toString(),
                "--udpgw-remote-server-addr", "127.0.0.1:$udpgwPort",
                "--loglevel", "warning"
            )
            val proc = runCatching {
                ProcessBuilder(cmd)
                    .redirectErrorStream(true)
                    .start()
            }.getOrNull()

            if (proc != null) {
                tun2SocksProcess = proc
                Thread({
                    runCatching { proc.inputStream.bufferedReader().forEachLine { /* silenced */ } }
                }, "pao-tun2socks-drain").apply {
                    isDaemon = true
                    start()
                }
                return true
            }
        }

        // Fallback: Go-mobile tun2socks / hev-socks5-tunnel AAR reflection
        val startedReflect = runCatching {
            val clazz = Class.forName("tun2socks.Tun2Socks")
            val startMethod = clazz.methods.firstOrNull { it.name == "start" }
            if (startMethod != null && startMethod.parameterCount >= 3) {
                startMethod.invoke(null, tunFd.fd.toLong(), "127.0.0.1:$socksPort", mtu.toLong())
                goTun2SocksActive = true
                true
            } else {
                false
            }
        }.getOrDefault(false)

        return startedReflect
    }

    fun stop() {
        runCatching { tun2SocksProcess?.destroy() }
        tun2SocksProcess = null

        if (goTun2SocksActive) {
            runCatching {
                val clazz = Class.forName("tun2socks.Tun2Socks")
                clazz.methods.firstOrNull { it.name == "stop" }?.invoke(null)
            }
            goTun2SocksActive = false
        }
    }
}
