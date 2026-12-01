package com.example

import com.example.core.ConfigCrypto
import com.example.core.NativeKeyBridge
import com.example.core.PayloadEngine
import com.example.core.V2RayUriParser
import com.example.core.XrayConfigBuilder
import com.example.model.DefaultPayloads
import com.example.model.LockOptions
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket

class ExampleUnitTest {

    @Test
    fun `resolveEndpoint applies plain ports 80 8080 8880 with security none`() {
        val baseServer = ServerProfile(
            name = "SG-Node",
            countryCode = "SG",
            protocol = V2RayProtocol.VLESS,
            address = "198.51.100.10",
            port = 443,
            uuidOrPassword = "11111111-2222-3333-4444-555555555555",
            security = SecurityType.TLS,
            transport = TransportType.WS,
            host = "cdn.example.com",
            path = "/vless"
        )

        val payload80 = DefaultPayloads.presets.first { it.id == "th_ais_80" }
        val eff80 = XrayConfigBuilder.resolveEndpoint(baseServer, payload80, globalAllowVlessInsecure = true)
        assertEquals(80, eff80.port)
        assertEquals(SecurityType.NONE, eff80.security)
        assertEquals(TransportType.WS, eff80.transport)
        assertTrue(eff80.allowInsecure)

        val payload8080 = DefaultPayloads.presets.first { it.id == "th_dtac_8080" }
        val eff8080 = XrayConfigBuilder.resolveEndpoint(baseServer, payload8080, globalAllowVlessInsecure = true)
        assertEquals(8080, eff8080.port)
        assertEquals(SecurityType.NONE, eff8080.security)
        assertEquals("http", eff8080.headerType)

        val payload8880 = DefaultPayloads.presets.first { it.id == "all_sim_8880" }
        val eff8880 = XrayConfigBuilder.resolveEndpoint(baseServer, payload8880, globalAllowVlessInsecure = true)
        assertEquals(8880, eff8880.port)
        assertEquals(SecurityType.NONE, eff8880.security)
    }

    @Test
    fun `locked server masks ip uuid and host in display and logs`() {
        val lockedServer = ServerProfile(
            name = "JP-Locked",
            countryCode = "JP",
            protocol = V2RayProtocol.VLESS,
            address = "203.0.113.55",
            port = 443,
            uuidOrPassword = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
            host = "secret-edge.internal",
            sni = "secret-edge.internal",
            isLocked = true,
            lockOptions = LockOptions(hideIp = true, hideUuid = true, hideHost = true)
        )

        assertEquals("•••.•••.•••.•••", ConfigCrypto.displayAddress(lockedServer))
        assertEquals("••••••••-••••-••••", ConfigCrypto.displaySecret(lockedServer))
        assertEquals("•••.locked", ConfigCrypto.displayHost(lockedServer))

        val sanitized = ConfigCrypto.sanitizeLog(
            "Connecting to 203.0.113.55 uuid aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee host secret-edge.internal",
            lockedServer
        )
        assertFalse(sanitized.contains("203.0.113.55"))
        assertFalse(sanitized.contains("aaaaaaaa-bbbb"))
        assertFalse(sanitized.contains("secret-edge.internal"))
    }

    @Test
    fun `country code inference detects common server remarks`() {
        assertEquals("SG", V2RayUriParser.inferCountryCode("Singapore VIP 01"))
        assertEquals("TH", V2RayUriParser.inferCountryCode("TH-Bangkok-80"))
        assertEquals("MM", V2RayUriParser.inferCountryCode("Myanmar Bypass"))
        assertEquals("US", V2RayUriParser.inferCountryCode("USA West 443"))
    }

    @Test
    fun `native key bridge reconstructs exact AES master key`() {
        assertEquals("PAO_V2RAY_NET_AES256_LOCK_KEY_2026", NativeKeyBridge.getMasterKey())
    }

    @Test
    fun `sanitizeLog removes server ip port uuid sni host and random ipv4`() {
        val server = ServerProfile(
            name = "TH-Vip",
            countryCode = "TH",
            protocol = V2RayProtocol.VLESS,
            address = "vip-node.example.net",
            port = 8080,
            uuidOrPassword = "12345678-1234-1234-1234-1234567890ab",
            host = "sni.dtac.example.com",
            sni = "cdn.true.example.com"
        )
        val raw = "Connecting vip-node.example.net port 8080 host sni.dtac.example.com sni cdn.true.example.com " +
            "uuid 12345678-1234-1234-1234-1234567890ab fallback 10.20.30.40:443"
        val cleaned = ConfigCrypto.sanitizeLog(raw, server)
        assertFalse(cleaned.contains("vip-node.example.net"))
        assertFalse(cleaned.contains("8080"))
        assertFalse(cleaned.contains("sni.dtac.example.com"))
        assertFalse(cleaned.contains("cdn.true.example.com"))
        assertFalse(cleaned.contains("12345678-1234"))
        assertFalse(cleaned.contains("10.20.30.40"))
    }

    @Test
    fun `payload engine parses crlf variables split instant_split delay_split and methods`() {
        val template =
            "CONNECT / HTTP/1.1[crlf]Host: example.com[crlf][crlf][split][crlf]PATCH / [protocol][crlf]Host:[host][crlf]X-Port:[port][crlf]X-Target:[host_port][crlf]User-Agent:[ua][crlf]CF-RAY: 123[lf]Upgrade: websocket\\r\\n[cr]"
        val ctx = PayloadEngine.PayloadContext(
            targetHost = "ssh.sg-edge.net",
            targetPort = 443,
            userAgent = "TestUA/2.0",
            httpProtocol = "HTTP/1.2"
        )
        val steps = PayloadEngine.parseSteps(template, ctx)
        assertEquals(3, steps.size)

        val part1 = String((steps[0] as PayloadEngine.PayloadStep.Send).bytes, Charsets.ISO_8859_1)
        assertEquals("CONNECT / HTTP/1.1\r\nHost: example.com\r\n\r\n", part1)

        val split = steps[1] as PayloadEngine.PayloadStep.Split
        assertEquals(100L, split.delayMs)

        val part2 = String((steps[2] as PayloadEngine.PayloadStep.Send).bytes, Charsets.ISO_8859_1)
        assertTrue(part2.startsWith("\r\nPATCH / HTTP/1.2\r\n"))
        assertTrue(part2.contains("Host:ssh.sg-edge.net\r\n"))
        assertTrue(part2.contains("X-Port:443\r\n"))
        assertTrue(part2.contains("X-Target:ssh.sg-edge.net:443\r\n"))
        assertTrue(part2.contains("User-Agent:TestUA/2.0\r\n"))
        assertTrue(part2.contains("CF-RAY: 123\n"))
        assertTrue(part2.endsWith("Upgrade: websocket\r\n\r"))

        val splitModes = PayloadEngine.parseSteps("GET / [instant_split]POST / [delay_split]END", ctx)
        assertEquals(0L, (splitModes[1] as PayloadEngine.PayloadStep.Split).delayMs)
        assertEquals(350L, (splitModes[3] as PayloadEngine.PayloadStep.Split).delayMs)
    }

    @Test
    fun `payload injection handles http 101 upgrade and direct ssh banner pushback`() {
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val serverThread = Thread {
            serverSocket.accept().use { client ->
                val inp = client.getInputStream()
                val buf = ByteArray(1024)
                inp.read(buf)
                client.getOutputStream().write(
                    "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n\r\nSSH-2.0-OpenSSH_9.0\r\n"
                        .toByteArray(Charsets.ISO_8859_1)
                )
                client.getOutputStream().flush()
            }
            serverSocket.close()
        }.apply { start() }

        Socket("127.0.0.1", port).use { sock ->
            val result = PayloadEngine.injectAndAwaitUpgrade(
                outputStream = sock.getOutputStream(),
                inputStream = sock.getInputStream(),
                template = "PATCH / [protocol][crlf]Host: [host][crlf][instant_split]Upgrade: websocket[crlf][crlf]",
                context = PayloadEngine.PayloadContext("127.0.0.1", port)
            )
            assertEquals(101, result.statusCode)
            val banner = result.bufferedInput.bufferedReader().readLine()
            assertEquals("SSH-2.0-OpenSSH_9.0", banner)
        }
        serverThread.join(2000)

        // Direct SSH stream pushback
        val directStream = ByteArrayInputStream("SSH-2.0-Dropbear\r\n".toByteArray(Charsets.ISO_8859_1))
        val directOut = ByteArrayOutputStream()
        val directRes = PayloadEngine.injectAndAwaitUpgrade(
            outputStream = directOut,
            inputStream = directStream,
            template = "",
            context = PayloadEngine.PayloadContext("127.0.0.1", 22)
        )
        assertEquals(null, directRes.statusCode)
        assertEquals("SSH-2.0-Dropbear", directRes.bufferedInput.bufferedReader().readLine())
    }

    @Test
    fun `ssh proxy and payload sanitizeLog scrubbing and display masking`() {
        val sshServer = ServerProfile(
            name = "SG-SSH-Node",
            countryCode = "SG",
            protocol = V2RayProtocol.SSH_PROXY,
            address = "198.51.100.88",
            port = 22,
            uuidOrPassword = "SuperSecretSshPass99",
            sshUsername = "pao_vip_user",
            remoteProxyHost = "203.0.113.77",
            remoteProxyPort = 3128,
            sni = "sni.carrier.example",
            customPayload = "CONNECT [host_port] HTTP/1.1[crlf]Host: sni.carrier.example[crlf][crlf]",
            isLocked = true
        )

        assertEquals("•••.•••.•••.•••", ConfigCrypto.displayAddress(sshServer))
        assertEquals("••••••••-••••-••••", ConfigCrypto.displaySecret(sshServer))
        assertEquals("•••.locked", ConfigCrypto.displayHost(sshServer))

        val rawLog = "Auth user=pao_vip_user pass=SuperSecretSshPass99 proxy=203.0.113.77:3128 " +
            "target=198.51.100.88:22 sni=sni.carrier.example payload=${sshServer.customPayload}"
        val scrubbed = ConfigCrypto.sanitizeLog(rawLog, sshServer)
        assertFalse(scrubbed.contains("pao_vip_user"))
        assertFalse(scrubbed.contains("SuperSecretSshPass99"))
        assertFalse(scrubbed.contains("203.0.113.77"))
        assertFalse(scrubbed.contains("3128"))
        assertFalse(scrubbed.contains("198.51.100.88"))
        assertFalse(scrubbed.contains("sni.carrier.example"))
        assertFalse(scrubbed.contains("CONNECT"))
    }

    @Test
    fun `locked prefix supports paovpn and paolock and slowdns sanitizeLog scrubs dns fields`() {
        assertTrue(ConfigCrypto.isLockedUri("paovpn://v1:abc123"))
        assertTrue(ConfigCrypto.isLockedUri("paolock://abc123"))
        assertFalse(ConfigCrypto.isLockedUri("vless://1111@host:443"))

        val slowDnsServer = ServerProfile(
            name = "SG-SlowDNS",
            countryCode = "SG",
            protocol = V2RayProtocol.SSH_SLOWDNS,
            address = "198.51.100.99",
            port = 22,
            uuidOrPassword = "SlowDnsPassword88",
            sshUsername = "dnstt_user",
            dnsServer = "9.9.9.9",
            dnsttNameserver = "ns1.secret-tunnel.example",
            dnsttPublicKey = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        )
        val raw = "Starting SlowDNS dns=9.9.9.9 ns=ns1.secret-tunnel.example " +
            "key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef " +
            "user=dnstt_user pass=SlowDnsPassword88 host=198.51.100.99"
        val cleaned = ConfigCrypto.sanitizeLog(raw, slowDnsServer)
        assertFalse(cleaned.contains("9.9.9.9"))
        assertFalse(cleaned.contains("ns1.secret-tunnel.example"))
        assertFalse(cleaned.contains("0123456789abcdef"))
        assertFalse(cleaned.contains("dnstt_user"))
        assertFalse(cleaned.contains("SlowDnsPassword88"))
        assertFalse(cleaned.contains("198.51.100.99"))
    }

    @Test
    fun `websocket ports 2052 and 2086 resolve to plain security while 443 resolves to tls`() {
        val base = ServerProfile(
            name = "SG-WS",
            countryCode = "SG",
            protocol = V2RayProtocol.VLESS,
            address = "edge.example.com",
            port = 2052,
            uuidOrPassword = "11111111-2222-3333-4444-555555555555",
            security = SecurityType.TLS,
            transport = TransportType.WS
        )
        val eff2052 = XrayConfigBuilder.resolveEndpoint(base, null, globalAllowVlessInsecure = true)
        assertEquals(2052, eff2052.port)
        assertEquals(SecurityType.NONE, eff2052.security)

        val eff2086 = XrayConfigBuilder.resolveEndpoint(base.copy(port = 2086), null, globalAllowVlessInsecure = true)
        assertEquals(2086, eff2086.port)
        assertEquals(SecurityType.NONE, eff2086.security)

        val eff443 = XrayConfigBuilder.resolveEndpoint(base.copy(port = 443), null, globalAllowVlessInsecure = true)
        assertEquals(443, eff443.port)
        assertEquals(SecurityType.TLS, eff443.security)
    }

    @Test
    fun `netmod double-request payload auto-splits and survives initial 400 before 101 ssh banner`() {
        val doublePayload =
            "CONNECT [host_port] [protocol][crlf]Host: bug.example.com[crlf][crlf]" +
                "PATCH / [protocol][crlf]Host: [host][crlf]CF-RAY: 12345[crlf]User-Agent: [ua][crlf]Upgrade: websocket[crlf]Connection: Upgrade[crlf][crlf]"
        val ctx = PayloadEngine.PayloadContext(
            targetHost = "127.0.0.1",
            targetPort = 80
        )
        val steps = PayloadEngine.parseSteps(doublePayload, ctx)
        assertEquals(3, steps.size)
        assertEquals(100L, (steps[1] as PayloadEngine.PayloadStep.Split).delayMs)
        assertEquals(2, PayloadEngine.countExpectedResponses(steps))
        val part2 = String((steps[2] as PayloadEngine.PayloadStep.Send).bytes, Charsets.ISO_8859_1)
        assertTrue(part2.contains("User-Agent: Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"))

        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val html400Body = "<html><body>400 Bad Request</body></html>"
        val serverThread = Thread {
            serverSocket.accept().use { client ->
                val inp = client.getInputStream()
                val buf = ByteArray(4096)
                // Read first request
                inp.read(buf)
                // Respond with 400 Bad Request + Content-Length body (Cloudflare/CDN style)
                val resp1 = "HTTP/1.1 400 Bad Request\r\nServer: cloudflare\r\nContent-Length: ${html400Body.length}\r\n\r\n$html400Body"
                client.getOutputStream().write(resp1.toByteArray(Charsets.ISO_8859_1))
                client.getOutputStream().flush()
                // Read second request
                inp.read(buf)
                // Respond with 101 Switching Protocols + SSH banner
                val resp2 = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\nSSH-2.0-OpenSSH_9.6\r\n"
                client.getOutputStream().write(resp2.toByteArray(Charsets.ISO_8859_1))
                client.getOutputStream().flush()
            }
            serverSocket.close()
        }.apply { start() }

        Socket("127.0.0.1", port).use { sock ->
            val result = PayloadEngine.injectAndAwaitUpgrade(
                outputStream = sock.getOutputStream(),
                inputStream = sock.getInputStream(),
                template = doublePayload,
                context = PayloadEngine.PayloadContext("127.0.0.1", port)
            )
            assertEquals(101, result.statusCode)
            val banner = result.bufferedInput.bufferedReader().readLine()
            assertEquals("SSH-2.0-OpenSSH_9.6", banner)
        }
        serverThread.join(2500)
    }

    @Test
    fun `double-request payload accepts 200 then 200 response before ssh banner`() {
        val payload = "CONNECT [host_port] [protocol][crlf][crlf][split]GET / [protocol][crlf]Host: [host][crlf][crlf]"
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val serverThread = Thread {
            serverSocket.accept().use { client ->
                val inp = client.getInputStream()
                val buf = ByteArray(2048)
                inp.read(buf)
                client.getOutputStream().write("HTTP/1.1 200 Connection established\r\nContent-Length: 2\r\n\r\nOK".toByteArray(Charsets.ISO_8859_1))
                client.getOutputStream().flush()
                inp.read(buf)
                client.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\nSSH-2.0-Dropbear_2024\r\n".toByteArray(Charsets.ISO_8859_1))
                client.getOutputStream().flush()
            }
            serverSocket.close()
        }.apply { start() }

        Socket("127.0.0.1", port).use { sock ->
            val result = PayloadEngine.injectAndAwaitUpgrade(
                outputStream = sock.getOutputStream(),
                inputStream = sock.getInputStream(),
                template = payload,
                context = PayloadEngine.PayloadContext("127.0.0.1", port)
            )
            assertEquals(200, result.statusCode)
            val banner = result.bufferedInput.bufferedReader().readLine()
            assertEquals("SSH-2.0-Dropbear_2024", banner)
        }
        serverThread.join(2500)
    }
}
