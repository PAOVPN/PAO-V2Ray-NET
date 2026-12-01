package com.example.core

import android.content.Context
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Controls the native `libdnstt.so` SlowDNS (DNSTT) client binary when packaged in nativeLibraryDir
 * (or Go-mobile binding via reflection), forwarding local TCP traffic to the remote SSH endpoint
 * over DNS queries (`-udp` or `-doh`).
 */
class DnsttController {

    @Volatile
    private var dnsttProcess: Process? = null

    @Volatile
    private var goMobileInstance: Any? = null

    @Volatile
    var localForwardPort: Int = 0
        private set

    fun start(
        context: Context,
        dnsServer: String,
        nameserver: String,
        publicKey: String
    ): Int {
        stop()

        val cleanDns = dnsServer.trim().ifBlank { "1.1.1.1" }
        val cleanNs = nameserver.trim()
        val cleanKey = publicKey.trim()
        require(cleanNs.isNotBlank() && cleanKey.isNotBlank()) {
            "SlowDNS Nameserver and Public Key are required"
        }

        val forwardPort = findFreeLocalPort()
        localForwardPort = forwardPort
        val listenAddr = "127.0.0.1:$forwardPort"

        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val dnsttBinary = File(nativeLibDir, "libdnstt.so")
        if (dnsttBinary.exists() && dnsttBinary.canExecute()) {
            val transportArgs = if (cleanDns.startsWith("https://", ignoreCase = true)) {
                listOf("-doh", cleanDns)
            } else {
                val dnsHostPort = if (cleanDns.contains(":")) cleanDns else "$cleanDns:53"
                listOf("-udp", dnsHostPort)
            }

            val cmd = buildList {
                add(dnsttBinary.absolutePath)
                addAll(transportArgs)
                add("-pubkey")
                add(cleanKey)
                add(cleanNs)
                add(listenAddr)
            }

            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            dnsttProcess = proc

            // Drain process output in background so buffer never blocks
            Thread({
                runCatching { proc.inputStream.bufferedReader().forEachLine { /* silenced for privacy */ } }
            }, "pao-dnstt-drain").apply {
                isDaemon = true
                start()
            }

            awaitLocalPortReady(forwardPort, proc)
            return forwardPort
        }

        // Fallback: check Go-mobile dnstt AAR binding via reflection
        val startedGoMobile = tryStartGoMobileDnstt(cleanDns, cleanNs, cleanKey, listenAddr)
        if (startedGoMobile) {
            awaitLocalPortReady(forwardPort, null)
            return forwardPort
        }

        throw IllegalStateException("SlowDNS native client (libdnstt.so) is not packaged in app/jniLibs")
    }

    fun stop() {
        runCatching { dnsttProcess?.destroy() }
        dnsttProcess = null

        runCatching {
            goMobileInstance?.let { inst ->
                inst.javaClass.methods.firstOrNull { it.name == "stop" || it.name == "close" }?.invoke(inst)
            }
        }
        goMobileInstance = null
        localForwardPort = 0
    }

    private fun tryStartGoMobileDnstt(
        dnsServer: String,
        nameserver: String,
        publicKey: String,
        listenAddr: String
    ): Boolean {
        val candidateClasses = listOf("dnstt.Dnstt", "mobile.Mobile")
        for (clsName in candidateClasses) {
            val started = runCatching {
                val clazz = Class.forName(clsName)
                val startMethod = clazz.methods.firstOrNull {
                    (it.name == "startClient" || it.name == "start") && it.parameterCount == 4
                }
                if (startMethod != null) {
                    val result = startMethod.invoke(null, dnsServer, nameserver, publicKey, listenAddr)
                    goMobileInstance = result
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    private fun awaitLocalPortReady(port: Int, proc: Process?) {
        val deadline = System.currentTimeMillis() + 4_000L
        while (System.currentTimeMillis() < deadline) {
            if (proc != null && !isProcessAlive(proc)) {
                throw IllegalStateException("SlowDNS tunnel process exited unexpectedly")
            }
            val connected = runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress("127.0.0.1", port), 250)
                    true
                }
            }.getOrDefault(false)
            if (connected) return
            Thread.sleep(100L)
        }
        throw IllegalStateException("Timed out waiting for SlowDNS local listener")
    }

    private fun isProcessAlive(proc: Process): Boolean {
        return runCatching {
            proc.exitValue()
            false
        }.getOrDefault(true)
    }

    private fun findFreeLocalPort(): Int {
        ServerSocket(0).use { sock ->
            return sock.localPort
        }
    }
}
