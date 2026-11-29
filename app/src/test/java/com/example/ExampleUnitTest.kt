package com.example

import com.example.core.ConfigCrypto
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

        val payload80 = DefaultPayloads.presets.first { it.id == "ws_port_80" }
        val eff80 = XrayConfigBuilder.resolveEndpoint(baseServer, payload80, globalAllowVlessInsecure = true)
        assertEquals(80, eff80.port)
        assertEquals(SecurityType.NONE, eff80.security)
        assertEquals(TransportType.WS, eff80.transport)
        assertTrue(eff80.allowInsecure)

        val payload8080 = DefaultPayloads.presets.first { it.id == "ws_port_8080" }
        val eff8080 = XrayConfigBuilder.resolveEndpoint(baseServer, payload8080, globalAllowVlessInsecure = true)
        assertEquals(8080, eff8080.port)
        assertEquals(SecurityType.NONE, eff8080.security)
        assertEquals("http", eff8080.headerType)

        val payload8880 = DefaultPayloads.presets.first { it.id == "ws_port_8880" }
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
}
