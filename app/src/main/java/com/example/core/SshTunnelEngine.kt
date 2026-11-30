package com.example.core

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.DHParameterSpec
import javax.crypto.spec.DHPublicKeySpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin RFC 4253 / 4252 / 4254 SSH-2.0 Tunnel Engine with
 * Local SOCKS5, Local HTTP CONNECT Proxy, and UDPGW Port Forwarding.
 *
 * Operates over any pre-established socket (Direct SSH, HTTP Proxy + Payload, or WS/WSS + Payload).
 */
class SshTunnelEngine(
    private val socket: Socket,
    private val inputStream: InputStream,
    private val outputStream: OutputStream,
    private val username: String,
    private val password: String,
    private val localSocksPort: Int,
    private val localHttpPort: Int,
    private val udpgwPort: Int
) {

    private val running = AtomicBoolean(false)
    private val writeLock = Any()
    private val nextChannelId = AtomicInteger(1)
    private val channels = ConcurrentHashMap<Int, SshChannel>()
    private val pendingOpens = ConcurrentHashMap<Int, PendingChannelOpen>()
    private val listenerSockets = CopyOnWriteArrayList<ServerSocket>()
    private val threads = CopyOnWriteArrayList<Thread>()

    val rxBytes = AtomicLong(0L)
    val txBytes = AtomicLong(0L)

    // Transport crypto state
    private var seqOut = 0L
    private var seqIn = 0L
    private var cipherOut: Cipher? = null
    private var cipherIn: Cipher? = null
    private var macOut: Mac? = null
    private var macIn: Mac? = null
    private var macOutLen = 0
    private var macInLen = 0
    private var blockOutSize = 8
    private var blockInSize = 8

    private class PendingChannelOpen {
        val lock = Object()
        @Volatile var completed = false
        @Volatile var remoteChannelId = 0
        @Volatile var initialWindow = 0L
        @Volatile var maxPacketSize = 32768
        @Volatile var failureReason: String? = null
    }

    private class SshChannel(
        val localId: Int,
        val remoteId: Int,
        initialRemoteWindow: Long,
        val maxPacketSize: Int,
        private val clientSocket: Socket
    ) {
        val remoteWindow = AtomicLong(initialRemoteWindow)
        val windowLock = Object()
        val closed = AtomicBoolean(false)
        val clientOut: OutputStream = clientSocket.getOutputStream()
        val clientIn: InputStream = clientSocket.getInputStream()

        fun closeQuietly() {
            if (closed.compareAndSet(false, true)) {
                runCatching { clientSocket.close() }
                synchronized(windowLock) { windowLock.notifyAll() }
            }
        }
    }

    fun connectAndStartListeners() {
        // 1. SSH Banner Exchange
        val clientBanner = "SSH-2.0-PAOV2Ray_1.0"
        synchronized(writeLock) {
            outputStream.write("$clientBanner\r\n".toByteArray(Charsets.ISO_8859_1))
            outputStream.flush()
        }
        val serverBanner = readSshBanner(inputStream)
        if (!serverBanner.startsWith("SSH-2.0-")) {
            throw IllegalStateException("Unsupported SSH banner")
        }

        // 2. KEXINIT
        val clientKexInit = buildKexInitPayload()
        sendPacket(clientKexInit)
        val serverKexInit = readPacketUntilType(SSH_MSG_KEXINIT)

        val negotiated = negotiateAlgorithms(serverKexInit)

        // 3. Key Exchange (ECDH secp256r1 or DH Group 14)
        val (sharedSecretMpint, exchangeHash) = performKex(
            kexAlg = negotiated.kexAlg,
            clientBanner = clientBanner,
            serverBanner = serverBanner,
            clientKexInit = clientKexInit,
            serverKexInit = serverKexInit
        )

        // 4. NEWKEYS
        sendPacket(byteArrayOf(SSH_MSG_NEWKEYS.toByte()))
        readPacketUntilType(SSH_MSG_NEWKEYS)
        activateKeys(
            kexHashAlg = negotiated.kexHashAlg,
            cipherAlg = negotiated.cipherAlg,
            macAlg = negotiated.macAlg,
            kMpint = sharedSecretMpint,
            h = exchangeHash,
            sessionId = exchangeHash
        )

        // 5. UserAuth ("ssh-userauth" -> password)
        val svcReq = ByteArrayOutputStream().apply {
            write(SSH_MSG_SERVICE_REQUEST)
            writeSshString("ssh-userauth")
        }.toByteArray()
        sendPacket(svcReq)
        readPacketUntilType(SSH_MSG_SERVICE_ACCEPT)

        val authReq = ByteArrayOutputStream().apply {
            write(SSH_MSG_USERAUTH_REQUEST)
            writeSshString(username)
            writeSshString("ssh-connection")
            writeSshString("password")
            write(0) // FALSE
            writeSshString(password)
        }.toByteArray()
        sendPacket(authReq)

        while (true) {
            val pkt = readPacket()
            when (pkt[0].toInt() and 0xFF) {
                SSH_MSG_USERAUTH_SUCCESS -> break
                SSH_MSG_USERAUTH_FAILURE -> throw IllegalStateException("SSH authentication rejected")
                SSH_MSG_USERAUTH_BANNER, SSH_MSG_IGNORE, SSH_MSG_DEBUG -> continue
                else -> continue
            }
        }

        running.set(true)

        // 6. Start SSH incoming packet dispatch loop
        startDaemonThread("ssh-reader") {
            readLoop()
        }

        // 7. Start Local SOCKS5, Local HTTP Proxy, and UDPGW forwarding servers
        startLocalSocksListener()
        startLocalHttpListener()
        startLocalUdpgwListener()
    }

    fun stop() {
        running.set(false)
        listenerSockets.forEach { runCatching { it.close() } }
        listenerSockets.clear()
        channels.values.forEach { it.closeQuietly() }
        channels.clear()
        pendingOpens.values.forEach { pending ->
            synchronized(pending.lock) {
                pending.failureReason = "Tunnel closed"
                pending.completed = true
                pending.lock.notifyAll()
            }
        }
        pendingOpens.clear()
        runCatching { socket.close() }
        threads.forEach { runCatching { it.interrupt() } }
        threads.clear()
    }

    private fun startLocalSocksListener() {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), localSocksPort))
        listenerSockets.add(server)
        startDaemonThread("local-socks-$localSocksPort") {
            while (running.get()) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                startDaemonThread("socks-client") {
                    handleSocks5Client(client)
                }
            }
        }
    }

    private fun startLocalHttpListener() {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), localHttpPort))
        listenerSockets.add(server)
        startDaemonThread("local-http-$localHttpPort") {
            while (running.get()) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                startDaemonThread("http-client") {
                    handleHttpProxyClient(client)
                }
            }
        }
    }

    private fun startLocalUdpgwListener() {
        if (udpgwPort <= 0) return
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), udpgwPort))
        listenerSockets.add(server)
        startDaemonThread("local-udpgw-$udpgwPort") {
            while (running.get()) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                startDaemonThread("udpgw-client") {
                    // Forward local UDPGW stream to remote 127.0.0.1:<udpgwPort> over SSH direct-tcpip
                    val ch = runCatching { openDirectTcpIp("127.0.0.1", udpgwPort, client) }.getOrNull()
                    if (ch == null) {
                        runCatching { client.close() }
                    } else {
                        pumpClientToSsh(ch)
                    }
                }
            }
        }
    }

    private fun handleSocks5Client(client: Socket) {
        try {
            val inp = client.getInputStream()
            val out = client.getOutputStream()
            val ver = inp.read()
            if (ver != 0x05) {
                client.close()
                return
            }
            val nMethods = inp.read().coerceAtLeast(0)
            if (nMethods > 0) inp.readNBytesCompat(nMethods)
            // No-auth accepted
            out.write(byteArrayOf(0x05, 0x00))
            out.flush()

            val hdr = inp.readNBytesCompat(4)
            val cmd = hdr[1].toInt() and 0xFF
            val atyp = hdr[3].toInt() and 0xFF
            if (cmd != 0x01) {
                out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()
                client.close()
                return
            }

            val destHost = when (atyp) {
                0x01 -> {
                    val ip = inp.readNBytesCompat(4)
                    ip.joinToString(".") { (it.toInt() and 0xFF).toString() }
                }
                0x03 -> {
                    val len = inp.read()
                    String(inp.readNBytesCompat(len), Charsets.UTF_8)
                }
                0x04 -> {
                    val ip6 = inp.readNBytesCompat(16)
                    InetAddress.getByAddress(ip6).hostAddress ?: "::1"
                }
                else -> {
                    client.close()
                    return
                }
            }
            val portBytes = inp.readNBytesCompat(2)
            val destPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)

            val channel = openDirectTcpIp(destHost, destPort, client)
            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()
            pumpClientToSsh(channel)
        } catch (_: Exception) {
            runCatching { client.close() }
        }
    }

    private fun handleHttpProxyClient(client: Socket) {
        try {
            val inp = client.getInputStream()
            val out = client.getOutputStream()
            val headerBytes = ByteArrayOutputStream()
            var state = 0
            while (headerBytes.size() < 16384) {
                val b = inp.read()
                if (b < 0) break
                headerBytes.write(b)
                when {
                    state == 0 && b == '\r'.code -> state = 1
                    state == 1 && b == '\n'.code -> state = 2
                    state == 2 && b == '\r'.code -> state = 3
                    state == 3 && b == '\n'.code -> break
                    else -> state = if (b == '\r'.code) 1 else 0
                }
            }
            val rawReq = headerBytes.toString(Charsets.ISO_8859_1.name())
            val firstLine = rawReq.lineSequence().firstOrNull()?.trim().orEmpty()
            val parts = firstLine.split(" ")
            if (parts.size < 2) {
                client.close()
                return
            }
            val method = parts[0].uppercase()
            val target = parts[1]

            if (method == "CONNECT") {
                val hostPort = target.split(":")
                val destHost = hostPort.first()
                val destPort = hostPort.getOrNull(1)?.toIntOrNull() ?: 443
                val channel = openDirectTcpIp(destHost, destPort, client)
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                out.flush()
                pumpClientToSsh(channel)
            } else {
                val uri = java.net.URI(target)
                val destHost = uri.host ?: rawReq.lines()
                    .firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()?.substringBefore(":")
                    ?: run { client.close(); return }
                val destPort = if (uri.port > 0) uri.port else 80
                val channel = openDirectTcpIp(destHost, destPort, client)
                sendChannelData(channel, rawReq.toByteArray(Charsets.ISO_8859_1))
                pumpClientToSsh(channel)
            }
        } catch (_: Exception) {
            runCatching { client.close() }
        }
    }

    private fun openDirectTcpIp(destHost: String, destPort: Int, clientSocket: Socket): SshChannel {
        val localId = nextChannelId.getAndIncrement()
        val pending = PendingChannelOpen()
        pendingOpens[localId] = pending

        val openPkt = ByteArrayOutputStream().apply {
            write(SSH_MSG_CHANNEL_OPEN)
            writeSshString("direct-tcpip")
            writeUint32(localId.toLong())
            writeUint32(INITIAL_WINDOW)
            writeUint32(MAX_PACKET_SIZE.toLong())
            writeSshString(destHost)
            writeUint32(destPort.toLong())
            writeSshString("127.0.0.1")
            writeUint32(0L)
        }.toByteArray()
        sendPacket(openPkt)

        synchronized(pending.lock) {
            val deadline = System.currentTimeMillis() + 10_000L
            while (!pending.completed && running.get()) {
                val waitMs = deadline - System.currentTimeMillis()
                if (waitMs <= 0L) break
                pending.lock.wait(waitMs)
            }
        }
        pendingOpens.remove(localId)
        if (!pending.completed || pending.failureReason != null) {
            throw IllegalStateException(pending.failureReason ?: "SSH channel open timeout")
        }

        val ch = SshChannel(
            localId = localId,
            remoteId = pending.remoteChannelId,
            initialRemoteWindow = pending.initialWindow,
            maxPacketSize = pending.maxPacketSize.coerceIn(1024, 32768),
            clientSocket = clientSocket
        )
        channels[localId] = ch
        return ch
    }

    private fun pumpClientToSsh(channel: SshChannel) {
        val buf = ByteArray(16_384)
        try {
            while (running.get() && !channel.closed.get()) {
                val n = channel.clientIn.read(buf)
                if (n < 0) break
                if (n > 0) {
                    txBytes.addAndGet(n.toLong())
                    sendChannelData(channel, buf.copyOfRange(0, n))
                }
            }
        } catch (_: Exception) {
        } finally {
            if (running.get()) {
                runCatching {
                    val eof = ByteArrayOutputStream().apply {
                        write(SSH_MSG_CHANNEL_EOF)
                        writeUint32(channel.remoteId.toLong())
                    }.toByteArray()
                    sendPacket(eof)
                    val close = ByteArrayOutputStream().apply {
                        write(SSH_MSG_CHANNEL_CLOSE)
                        writeUint32(channel.remoteId.toLong())
                    }.toByteArray()
                    sendPacket(close)
                }
            }
            channels.remove(channel.localId)
            channel.closeQuietly()
        }
    }

    private fun sendChannelData(channel: SshChannel, data: ByteArray) {
        var offset = 0
        while (offset < data.size && running.get() && !channel.closed.get()) {
            val chunk = synchronized(channel.windowLock) {
                while (channel.remoteWindow.get() <= 0L && running.get() && !channel.closed.get()) {
                    channel.windowLock.wait(200)
                }
                val avail = channel.remoteWindow.get().toInt().coerceAtLeast(0)
                val toSend = minOf(avail, minOf(channel.maxPacketSize, data.size - offset))
                if (toSend > 0) channel.remoteWindow.addAndGet(-toSend.toLong())
                toSend
            }
            if (chunk <= 0) break
            val pkt = ByteArrayOutputStream(9 + chunk).apply {
                write(SSH_MSG_CHANNEL_DATA)
                writeUint32(channel.remoteId.toLong())
                writeUint32(chunk.toLong())
                write(data, offset, chunk)
            }.toByteArray()
            sendPacket(pkt)
            offset += chunk
        }
    }

    private fun readLoop() {
        try {
            while (running.get()) {
                val pkt = readPacket()
                val msgType = pkt[0].toInt() and 0xFF
                val reader = ByteReader(pkt, 1)
                when (msgType) {
                    SSH_MSG_CHANNEL_OPEN_CONFIRMATION -> {
                        val recipient = reader.readUint32().toInt()
                        val sender = reader.readUint32().toInt()
                        val initWin = reader.readUint32()
                        val maxPkt = reader.readUint32().toInt()
                        pendingOpens[recipient]?.let { pending ->
                            synchronized(pending.lock) {
                                pending.remoteChannelId = sender
                                pending.initialWindow = initWin
                                pending.maxPacketSize = maxPkt
                                pending.completed = true
                                pending.lock.notifyAll()
                            }
                        }
                    }
                    SSH_MSG_CHANNEL_OPEN_FAILURE -> {
                        val recipient = reader.readUint32().toInt()
                        reader.readUint32() // reason code
                        val desc = reader.readSshString()
                        pendingOpens[recipient]?.let { pending ->
                            synchronized(pending.lock) {
                                pending.failureReason = desc.ifBlank { "Channel rejected" }
                                pending.completed = true
                                pending.lock.notifyAll()
                            }
                        }
                    }
                    SSH_MSG_CHANNEL_WINDOW_ADJUST -> {
                        val recipient = reader.readUint32().toInt()
                        val add = reader.readUint32()
                        channels[recipient]?.let { ch ->
                            synchronized(ch.windowLock) {
                                ch.remoteWindow.addAndGet(add)
                                ch.windowLock.notifyAll()
                            }
                        }
                    }
                    SSH_MSG_CHANNEL_DATA -> {
                        val recipient = reader.readUint32().toInt()
                        val bytes = reader.readSshBytes()
                        channels[recipient]?.let { ch ->
                            runCatching {
                                ch.clientOut.write(bytes)
                                ch.clientOut.flush()
                                rxBytes.addAndGet(bytes.size.toLong())
                                val adj = ByteArrayOutputStream().apply {
                                    write(SSH_MSG_CHANNEL_WINDOW_ADJUST)
                                    writeUint32(ch.remoteId.toLong())
                                    writeUint32(bytes.size.toLong())
                                }.toByteArray()
                                sendPacket(adj)
                            }.onFailure {
                                channels.remove(recipient)
                                ch.closeQuietly()
                            }
                        }
                    }
                    SSH_MSG_CHANNEL_EOF, SSH_MSG_CHANNEL_CLOSE -> {
                        val recipient = reader.readUint32().toInt()
                        channels.remove(recipient)?.closeQuietly()
                    }
                    SSH_MSG_DISCONNECT -> break
                    SSH_MSG_GLOBAL_REQUEST -> {
                        val reqName = reader.readSshString()
                        val wantReply = reader.readByte() != 0
                        if (wantReply) {
                            sendPacket(byteArrayOf(SSH_MSG_REQUEST_FAILURE.toByte()))
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            running.set(false)
        }
    }

    // ---- Low-level SSH Binary Packet Framing ----

    private fun readSshBanner(inp: InputStream): String {
        val lineBuf = ByteArrayOutputStream()
        for (attempt in 0 until 16) {
            lineBuf.reset()
            while (lineBuf.size() < 512) {
                val b = inp.read()
                if (b < 0) throw EOFException("Stream closed before SSH banner")
                if (b == '\n'.code) break
                if (b != '\r'.code) lineBuf.write(b)
            }
            val line = lineBuf.toString(Charsets.ISO_8859_1.name())
            if (line.startsWith("SSH-")) return line
        }
        throw IllegalStateException("No SSH-2.0 banner received")
    }

    private fun sendPacket(payload: ByteArray) {
        synchronized(writeLock) {
            val blockSize = blockOutSize.coerceAtLeast(8)
            var padLen = blockSize - ((payload.size + 5) % blockSize)
            if (padLen < 4) padLen += blockSize
            val packetLen = 1 + payload.size + padLen

            val raw = ByteArray(4 + packetLen)
            raw[0] = ((packetLen ushr 24) and 0xFF).toByte()
            raw[1] = ((packetLen ushr 16) and 0xFF).toByte()
            raw[2] = ((packetLen ushr 8) and 0xFF).toByte()
            raw[3] = (packetLen and 0xFF).toByte()
            raw[4] = padLen.toByte()
            System.arraycopy(payload, 0, raw, 5, payload.size)
            val padding = ByteArray(padLen)
            SecureRandom().nextBytes(padding)
            System.arraycopy(padding, 0, raw, 5 + payload.size, padLen)

            val macBytes = macOut?.let { mac ->
                mac.reset()
                mac.update(seqOut.toUint32Bytes())
                mac.update(raw)
                mac.doFinal()
            }

            val encrypted = cipherOut?.update(raw) ?: raw
            outputStream.write(encrypted)
            if (macBytes != null) {
                outputStream.write(macBytes)
            }
            outputStream.flush()
            seqOut = (seqOut + 1L) and 0xFFFFFFFFL
        }
    }

    private fun readPacket(): ByteArray {
        val blockSize = blockInSize.coerceAtLeast(8)
        val firstBlockEnc = inputStream.readNBytesCompat(blockSize)
        val firstBlock = cipherIn?.update(firstBlockEnc) ?: firstBlockEnc
        val packetLen = ((firstBlock[0].toInt() and 0xFF) shl 24) or
            ((firstBlock[1].toInt() and 0xFF) shl 16) or
            ((firstBlock[2].toInt() and 0xFF) shl 8) or
            (firstBlock[3].toInt() and 0xFF)
        if (packetLen < 2 || packetLen > 262_144) {
            throw IllegalStateException("Invalid SSH packet length: $packetLen")
        }
        val totalLen = 4 + packetLen
        val remainingLen = totalLen - blockSize
        val restPlain = if (remainingLen > 0) {
            val restEnc = inputStream.readNBytesCompat(remainingLen)
            cipherIn?.update(restEnc) ?: restEnc
        } else {
            ByteArray(0)
        }
        if (macInLen > 0) {
            val receivedMac = inputStream.readNBytesCompat(macInLen)
            val expectedMac = macIn?.let { mac ->
                mac.reset()
                mac.update(seqIn.toUint32Bytes())
                mac.update(firstBlock)
                mac.update(restPlain)
                mac.doFinal()
            }
            if (expectedMac != null && !MessageDigest.isEqual(receivedMac, expectedMac)) {
                throw IllegalStateException("SSH MAC verification failed")
            }
        }
        seqIn = (seqIn + 1L) and 0xFFFFFFFFL

        val full = ByteArray(totalLen)
        System.arraycopy(firstBlock, 0, full, 0, blockSize)
        if (restPlain.isNotEmpty()) {
            System.arraycopy(restPlain, 0, full, blockSize, restPlain.size)
        }
        val padLen = full[4].toInt() and 0xFF
        val payloadLen = packetLen - 1 - padLen
        if (payloadLen < 1) throw IllegalStateException("Corrupt SSH packet padding")
        return full.copyOfRange(5, 5 + payloadLen)
    }

    private fun readPacketUntilType(expectedType: Int): ByteArray {
        while (true) {
            val pkt = readPacket()
            val t = pkt[0].toInt() and 0xFF
            if (t == expectedType) return pkt
            if (t == SSH_MSG_DISCONNECT) throw IllegalStateException("SSH server disconnected")
        }
    }

    private data class NegotiatedAlgorithms(
        val kexAlg: String,
        val kexHashAlg: String,
        val cipherAlg: String,
        val macAlg: String
    )

    private fun buildKexInitPayload(): ByteArray {
        val cookie = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return ByteArrayOutputStream().apply {
            write(SSH_MSG_KEXINIT)
            write(cookie)
            writeSshString(CLIENT_KEX_LIST)
            writeSshString(CLIENT_HOSTKEY_LIST)
            writeSshString(CLIENT_CIPHER_LIST)
            writeSshString(CLIENT_CIPHER_LIST)
            writeSshString(CLIENT_MAC_LIST)
            writeSshString(CLIENT_MAC_LIST)
            writeSshString("none")
            writeSshString("none")
            writeSshString("")
            writeSshString("")
            write(0) // first_kex_packet_follows = FALSE
            writeUint32(0L)
        }.toByteArray()
    }

    private fun negotiateAlgorithms(serverKexInit: ByteArray): NegotiatedAlgorithms {
        val reader = ByteReader(serverKexInit, 17) // type(1) + cookie(16)
        val serverKex = reader.readSshString().split(",")
        reader.readSshString() // host keys
        val serverCiphersC2S = reader.readSshString().split(",")
        reader.readSshString() // ciphers s2c
        val serverMacsC2S = reader.readSshString().split(",")

        val kexAlg = CLIENT_KEX_LIST.split(",").firstOrNull { it in serverKex }
            ?: "diffie-hellman-group14-sha256"
        val kexHash = if (kexAlg.endsWith("sha1")) "SHA-1" else "SHA-256"
        val cipherAlg = CLIENT_CIPHER_LIST.split(",").firstOrNull { it in serverCiphersC2S }
            ?: "aes128-ctr"
        val macAlg = CLIENT_MAC_LIST.split(",").firstOrNull { it in serverMacsC2S }
            ?: "hmac-sha2-256"

        return NegotiatedAlgorithms(kexAlg, kexHash, cipherAlg, macAlg)
    }

    private fun performKex(
        kexAlg: String,
        clientBanner: String,
        serverBanner: String,
        clientKexInit: ByteArray,
        serverKexInit: ByteArray
    ): Pair<ByteArray, ByteArray> {
        val hashAlg = if (kexAlg.endsWith("sha1")) "SHA-1" else "SHA-256"
        return if (kexAlg == "ecdh-sha2-nistp256") {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            val kp = kpg.generateKeyPair()
            val ecPub = kp.public as java.security.interfaces.ECPublicKey
            val qClient = encodeEcPoint(ecPub.w)

            sendPacket(ByteArrayOutputStream().apply {
                write(SSH_MSG_KEX_ECDH_INIT)
                writeSshBytes(qClient)
            }.toByteArray())

            val reply = readPacketUntilType(SSH_MSG_KEX_ECDH_REPLY)
            val r = ByteReader(reply, 1)
            val hostKeyBlob = r.readSshBytes()
            val qServer = r.readSshBytes()
            r.readSshBytes() // signature

            val serverEcPub = decodeEcPointToPublicKey(qServer)
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(kp.private)
            ka.doPhase(serverEcPub, true)
            val secretRaw = ka.generateSecret()
            val kMpint = toMpint(BigInteger(1, secretRaw))

            val h = computeExchangeHash(
                hashAlg = hashAlg,
                vC = clientBanner,
                vS = serverBanner,
                iC = clientKexInit,
                iS = serverKexInit,
                kS = hostKeyBlob,
                qC = qClient,
                qS = qServer,
                kMpint = kMpint
            )
            kMpint to h
        } else {
            val dhSpec = DHParameterSpec(GROUP14_P, BigInteger.valueOf(2L))
            val kpg = KeyPairGenerator.getInstance("DH")
            kpg.initialize(dhSpec)
            val kp = kpg.generateKeyPair()
            val eClient = toMpint((kp.public as javax.crypto.interfaces.DHPublicKey).y)

            sendPacket(ByteArrayOutputStream().apply {
                write(SSH_MSG_KEXDH_INIT)
                writeSshBytes(eClient)
            }.toByteArray())

            val reply = readPacketUntilType(SSH_MSG_KEXDH_REPLY)
            val r = ByteReader(reply, 1)
            val hostKeyBlob = r.readSshBytes()
            val fServerBytes = r.readSshBytes()
            r.readSshBytes() // signature

            val fServer = BigInteger(1, fServerBytes)
            val kf = KeyFactory.getInstance("DH")
            val serverDhPub = kf.generatePublic(DHPublicKeySpec(fServer, GROUP14_P, BigInteger.valueOf(2L)))
            val ka = KeyAgreement.getInstance("DH")
            ka.init(kp.private)
            ka.doPhase(serverDhPub, true)
            val kMpint = toMpint(BigInteger(1, ka.generateSecret()))

            val h = computeExchangeHash(
                hashAlg = hashAlg,
                vC = clientBanner,
                vS = serverBanner,
                iC = clientKexInit,
                iS = serverKexInit,
                kS = hostKeyBlob,
                qC = eClient,
                qS = fServerBytes,
                kMpint = kMpint
            )
            kMpint to h
        }
    }

    private fun computeExchangeHash(
        hashAlg: String,
        vC: String,
        vS: String,
        iC: ByteArray,
        iS: ByteArray,
        kS: ByteArray,
        qC: ByteArray,
        qS: ByteArray,
        kMpint: ByteArray
    ): ByteArray {
        val buf = ByteArrayOutputStream().apply {
            writeSshString(vC)
            writeSshString(vS)
            writeSshBytes(iC)
            writeSshBytes(iS)
            writeSshBytes(kS)
            writeSshBytes(qC)
            writeSshBytes(qS)
            write(kMpint)
        }.toByteArray()
        return MessageDigest.getInstance(hashAlg).digest(buf)
    }

    private fun activateKeys(
        kexHashAlg: String,
        cipherAlg: String,
        macAlg: String,
        kMpint: ByteArray,
        h: ByteArray,
        sessionId: ByteArray
    ) {
        val keyLen = if (cipherAlg.contains("256")) 32 else 16
        val ivLen = 16
        val transformation = if (cipherAlg.endsWith("cbc")) "AES/CBC/NoPadding" else "AES/CTR/NoPadding"
        val macName = if (macAlg == "hmac-sha1") "HmacSHA1" else "HmacSHA256"
        val macKeyLen = if (macAlg == "hmac-sha1") 20 else 32

        val ivC2S = deriveSshKey(kexHashAlg, kMpint, h, 'A'.code.toByte(), sessionId, ivLen)
        val ivS2C = deriveSshKey(kexHashAlg, kMpint, h, 'B'.code.toByte(), sessionId, ivLen)
        val keyC2S = deriveSshKey(kexHashAlg, kMpint, h, 'C'.code.toByte(), sessionId, keyLen)
        val keyS2C = deriveSshKey(kexHashAlg, kMpint, h, 'D'.code.toByte(), sessionId, keyLen)
        val macKeyC2S = deriveSshKey(kexHashAlg, kMpint, h, 'E'.code.toByte(), sessionId, macKeyLen)
        val macKeyS2C = deriveSshKey(kexHashAlg, kMpint, h, 'F'.code.toByte(), sessionId, macKeyLen)

        cipherOut = Cipher.getInstance(transformation).apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyC2S, "AES"), IvParameterSpec(ivC2S))
        }
        cipherIn = Cipher.getInstance(transformation).apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(keyS2C, "AES"), IvParameterSpec(ivS2C))
        }
        macOut = Mac.getInstance(macName).apply { init(SecretKeySpec(macKeyC2S, macName)) }
        macIn = Mac.getInstance(macName).apply { init(SecretKeySpec(macKeyS2C, macName)) }
        macOutLen = macKeyLen
        macInLen = macKeyLen
        blockOutSize = 16
        blockInSize = 16
    }

    private fun deriveSshKey(
        hashAlg: String,
        kMpint: ByteArray,
        h: ByteArray,
        letter: Byte,
        sessionId: ByteArray,
        neededLen: Int
    ): ByteArray {
        val md = MessageDigest.getInstance(hashAlg)
        val out = ByteArrayOutputStream()
        md.update(kMpint)
        md.update(h)
        md.update(letter)
        md.update(sessionId)
        var block = md.digest()
        out.write(block)
        while (out.size() < neededLen) {
            md.reset()
            md.update(kMpint)
            md.update(h)
            md.update(out.toByteArray())
            block = md.digest()
            out.write(block)
        }
        return out.toByteArray().copyOfRange(0, neededLen)
    }

    private fun startDaemonThread(name: String, block: () -> Unit) {
        val t = Thread(block, name).apply { isDaemon = true }
        threads.add(t)
        t.start()
    }

    private class ByteReader(private val data: ByteArray, private var pos: Int = 0) {
        fun readByte(): Int = data[pos++].toInt() and 0xFF
        fun readUint32(): Long {
            val v = ((data[pos].toLong() and 0xFF) shl 24) or
                ((data[pos + 1].toLong() and 0xFF) shl 16) or
                ((data[pos + 2].toLong() and 0xFF) shl 8) or
                (data[pos + 3].toLong() and 0xFF)
            pos += 4
            return v
        }

        fun readSshBytes(): ByteArray {
            val len = readUint32().toInt()
            val out = data.copyOfRange(pos, pos + len)
            pos += len
            return out
        }

        fun readSshString(): String = String(readSshBytes(), Charsets.UTF_8)
    }

    companion object {
        private const val SSH_MSG_DISCONNECT = 1
        private const val SSH_MSG_IGNORE = 2
        private const val SSH_MSG_DEBUG = 4
        private const val SSH_MSG_SERVICE_REQUEST = 5
        private const val SSH_MSG_SERVICE_ACCEPT = 6
        private const val SSH_MSG_KEXINIT = 20
        private const val SSH_MSG_NEWKEYS = 21
        private const val SSH_MSG_KEXDH_INIT = 30
        private const val SSH_MSG_KEXDH_REPLY = 31
        private const val SSH_MSG_KEX_ECDH_INIT = 30
        private const val SSH_MSG_KEX_ECDH_REPLY = 31
        private const val SSH_MSG_USERAUTH_REQUEST = 50
        private const val SSH_MSG_USERAUTH_FAILURE = 51
        private const val SSH_MSG_USERAUTH_SUCCESS = 52
        private const val SSH_MSG_USERAUTH_BANNER = 53
        private const val SSH_MSG_GLOBAL_REQUEST = 80
        private const val SSH_MSG_REQUEST_FAILURE = 82
        private const val SSH_MSG_CHANNEL_OPEN = 90
        private const val SSH_MSG_CHANNEL_OPEN_CONFIRMATION = 91
        private const val SSH_MSG_CHANNEL_OPEN_FAILURE = 92
        private const val SSH_MSG_CHANNEL_WINDOW_ADJUST = 93
        private const val SSH_MSG_CHANNEL_DATA = 94
        private const val SSH_MSG_CHANNEL_EOF = 96
        private const val SSH_MSG_CHANNEL_CLOSE = 97

        private const val INITIAL_WINDOW = 2_097_152L
        private const val MAX_PACKET_SIZE = 32_768

        private const val CLIENT_KEX_LIST =
            "ecdh-sha2-nistp256,diffie-hellman-group14-sha256,diffie-hellman-group14-sha1"
        private const val CLIENT_HOSTKEY_LIST =
            "ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256,ssh-rsa"
        private const val CLIENT_CIPHER_LIST = "aes128-ctr,aes256-ctr,aes128-cbc"
        private const val CLIENT_MAC_LIST = "hmac-sha2-256,hmac-sha1"

        private val GROUP14_P = BigInteger(
            "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD1" +
                "29024E088A67CC74020BBEA63B139B22514A08798E3404DD" +
                "EF9519B3CD3A431B302B0A6DF25F14374FE1356D6D51C245" +
                "E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7ED" +
                "EE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3D" +
                "C2007CB8A163BF0598DA48361C55D39A69163FA8FD24CF5F" +
                "83655D23DCA3AD961C62F356208552BB9ED529077096966D" +
                "670C354E4ABC9804F1746C08CA18217C32905E462E36CE3B" +
                "E39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9" +
                "DE2BCBF6955817183995497CEA956AE515D2261898FA0510" +
                "15728E5A8AACAA68FFFFFFFFFFFFFFFF",
            16
        )

        private fun encodeEcPoint(point: java.security.spec.ECPoint): ByteArray {
            val x = toFixed32(point.affineX)
            val y = toFixed32(point.affineY)
            return byteArrayOf(0x04) + x + y
        }

        private fun decodeEcPointToPublicKey(qServer: ByteArray): java.security.PublicKey {
            // Uncompressed NIST P-256 point -> X.509 SubjectPublicKeyInfo header + Q
            val spkiHeader = byteArrayOf(
                0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2A, 0x86.toByte(),
                0x48, 0xCE.toByte(), 0x3D, 0x02, 0x01, 0x06, 0x08, 0x2A,
                0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x03, 0x01, 0x07, 0x03,
                0x42, 0x00
            )
            val x509 = spkiHeader + qServer
            return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(x509))
        }

        private fun toFixed32(v: BigInteger): ByteArray {
            val raw = v.toByteArray()
            return when {
                raw.size == 32 -> raw
                raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
                else -> ByteArray(32 - raw.size) + raw
            }
        }

        private fun toMpint(v: BigInteger): ByteArray {
            val bytes = v.toByteArray()
            return if (bytes[0].toInt() < 0) byteArrayOf(0) + bytes else bytes
        }

        private fun ByteArrayOutputStream.writeUint32(v: Long) {
            write(((v ushr 24) and 0xFF).toInt())
            write(((v ushr 16) and 0xFF).toInt())
            write(((v ushr 8) and 0xFF).toInt())
            write((v and 0xFF).toInt())
        }

        private fun ByteArrayOutputStream.writeSshBytes(bytes: ByteArray) {
            writeUint32(bytes.size.toLong())
            write(bytes)
        }

        private fun ByteArrayOutputStream.writeSshString(text: String) {
            writeSshBytes(text.toByteArray(Charsets.UTF_8))
        }

        private fun Long.toUint32Bytes(): ByteArray = byteArrayOf(
            ((this ushr 24) and 0xFF).toByte(),
            ((this ushr 16) and 0xFF).toByte(),
            ((this ushr 8) and 0xFF).toByte(),
            (this and 0xFF).toByte()
        )

        private fun InputStream.readNBytesCompat(n: Int): ByteArray {
            val out = ByteArray(n)
            var off = 0
            while (off < n) {
                val r = read(out, off, n - off)
                if (r < 0) throw EOFException("Unexpected end of stream")
                off += r
            }
            return out
        }
    }
}
