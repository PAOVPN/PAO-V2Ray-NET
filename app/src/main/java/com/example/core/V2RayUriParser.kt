package com.example.core

import android.net.Uri
import android.util.Base64
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

object V2RayUriParser {

    private val tlsPorts = setOf(443, 8443, 2053, 2083, 2087, 2096)
    private val plainPorts = setOf(80, 8080, 8880, 2052, 2082, 2086, 2095)

    fun parseBatch(rawInput: String, passphrase: String = ""): List<ServerProfile> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return emptyList()

        // Check if entire text is base64-encoded subscription lines
        val candidates = if (!trimmed.contains("://") && !trimmed.startsWith("{")) {
            val decoded = tryDecodeBase64(trimmed)
            if (decoded != null && decoded.contains("://")) {
                decoded.lines()
            } else {
                trimmed.lines()
            }
        } else {
            trimmed.lines()
        }

        val results = mutableListOf<ServerProfile>()
        for (line in candidates) {
            val item = line.trim()
            if (item.isEmpty()) continue
            parseSingle(item, passphrase)?.let { results.add(it) }
        }
        return results
    }

    fun parseSingle(rawLine: String, passphrase: String = ""): ServerProfile? {
        val line = rawLine.trim()
        return when {
            ConfigCrypto.isLockedUri(line) -> ConfigCrypto.decryptServer(line, passphrase)
            line.startsWith("vless://", ignoreCase = true) -> parseVless(line)
            line.startsWith("vmess://", ignoreCase = true) -> parseVmess(line)
            line.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(line)
            line.startsWith("ssh://", ignoreCase = true) -> parseSsh(line)
            else -> null
        }
    }

    private fun parseVless(uriString: String): ServerProfile {
        val uri = Uri.parse(uriString)
        val uuid = uri.userInfo?.let { urlDecode(it) }.orEmpty()
        val host = uri.host.orEmpty()
        val port = if (uri.port > 0) uri.port else 443
        require(uuid.isNotBlank() && host.isNotBlank()) { "Invalid VLESS URI: missing UUID or host" }

        val typeParam = uri.getQueryParameter("type")?.lowercase() ?: "tcp"
        val securityParam = uri.getQueryParameter("security")?.lowercase()
        val encryptionParam = uri.getQueryParameter("encryption")?.lowercase() ?: "none"
        val hostHeader = uri.getQueryParameter("host").orEmpty()
        val sni = uri.getQueryParameter("sni").orEmpty()
        val path = uri.getQueryParameter("path").orEmpty().ifBlank { "/" }
        val serviceName = uri.getQueryParameter("serviceName").orEmpty()
        val headerType = uri.getQueryParameter("headerType")?.lowercase() ?: "none"
        val allowInsecureParam = uri.getQueryParameter("allowInsecure")
        val remark = uri.fragment?.let { urlDecode(it) }?.ifBlank { null } ?: "VLESS-$host:$port"

        val resolvedSecurity = when (securityParam) {
            "tls" -> SecurityType.TLS
            "reality" -> SecurityType.REALITY
            "none", "" -> SecurityType.NONE
            null -> if (port in tlsPorts) SecurityType.TLS else SecurityType.NONE
            else -> SecurityType.NONE
        }

        val resolvedTransport = when (typeParam) {
            "ws", "websocket" -> TransportType.WS
            "grpc" -> TransportType.GRPC
            "http", "h2" -> TransportType.HTTP
            else -> TransportType.TCP
        }

        val allowInsecure = when {
            allowInsecureParam == "1" || allowInsecureParam.equals("true", ignoreCase = true) -> true
            port in plainPorts || resolvedSecurity == SecurityType.NONE -> true
            else -> true
        }

        return ServerProfile(
            name = remark,
            countryCode = inferCountryCode(remark),
            protocol = V2RayProtocol.VLESS,
            address = host,
            port = port,
            uuidOrPassword = uuid,
            encryption = encryptionParam,
            security = resolvedSecurity,
            transport = resolvedTransport,
            sni = sni,
            host = hostHeader,
            path = path,
            serviceName = serviceName,
            headerType = headerType,
            allowInsecure = allowInsecure,
            sourceTag = "VLESS Import"
        )
    }

    private fun parseVmess(uriString: String): ServerProfile {
        val payload = uriString.removePrefix("vmess://").removePrefix("VMESS://").trim()
        val jsonStr = tryDecodeBase64(payload)
            ?: throw IllegalArgumentException("Invalid VMess Base64 payload")
        val json = JSONObject(jsonStr)

        val address = json.optString("add")
        val port = json.optString("port").toIntOrNull() ?: json.optInt("port", 443)
        val id = json.optString("id")
        require(address.isNotBlank() && id.isNotBlank()) { "Invalid VMess config: missing add or id" }

        val aid = json.optString("aid").toIntOrNull() ?: json.optInt("aid", 0)
        val scy = json.optString("scy", "auto").ifBlank { "auto" }
        val net = json.optString("net", "tcp").lowercase()
        val type = json.optString("type", "none").lowercase()
        val host = json.optString("host", "")
        val path = json.optString("path", "/").ifBlank { "/" }
        val tls = json.optString("tls", "").lowercase()
        val sni = json.optString("sni", "")
        val remark = json.optString("ps", "").ifBlank { "VMess-$address:$port" }

        val security = when {
            tls == "tls" -> SecurityType.TLS
            port in tlsPorts && tls != "none" -> SecurityType.TLS
            else -> SecurityType.NONE
        }

        val transport = when (net) {
            "ws" -> TransportType.WS
            "grpc" -> TransportType.GRPC
            "h2", "http" -> TransportType.HTTP
            else -> TransportType.TCP
        }

        return ServerProfile(
            name = remark,
            countryCode = inferCountryCode(remark),
            protocol = V2RayProtocol.VMESS,
            address = address,
            port = port,
            uuidOrPassword = id,
            alterId = aid,
            encryption = scy,
            security = security,
            transport = transport,
            sni = sni,
            host = host,
            path = path,
            serviceName = if (transport == TransportType.GRPC) path else "",
            headerType = type.ifBlank { "none" },
            allowInsecure = true,
            sourceTag = "VMess Import"
        )
    }

    private fun parseShadowsocks(uriString: String): ServerProfile {
        val raw = uriString.substringAfter("://")
        val fragmentPart = raw.substringAfter("#", "")
        val remark = if (fragmentPart.isNotEmpty()) urlDecode(fragmentPart) else ""
        val withoutFragment = raw.substringBefore("#")
        val queryPart = withoutFragment.substringAfter("?", "")
        val mainPart = withoutFragment.substringBefore("?")

        val method: String
        val password: String
        val host: String
        val port: Int

        if (mainPart.contains("@")) {
            val userInfoRaw = mainPart.substringBefore("@")
            val hostPort = mainPart.substringAfter("@")
            val decodedUser = if (userInfoRaw.contains(":")) {
                userInfoRaw
            } else {
                tryDecodeBase64(userInfoRaw) ?: userInfoRaw
            }
            method = decodedUser.substringBefore(":")
            password = decodedUser.substringAfter(":", "")
            val hp = splitHostPort(hostPort)
            host = hp.first
            port = hp.second
        } else {
            val decodedAll = tryDecodeBase64(mainPart)
                ?: throw IllegalArgumentException("Invalid Shadowsocks Base64 URI")
            val userPart = decodedAll.substringBeforeLast("@")
            val hostPort = decodedAll.substringAfterLast("@")
            method = userPart.substringBefore(":")
            password = userPart.substringAfter(":", "")
            val hp = splitHostPort(hostPort)
            host = hp.first
            port = hp.second
        }

        require(host.isNotBlank() && method.isNotBlank()) { "Invalid Shadowsocks URI" }

        var transport = TransportType.TCP
        var hostHeader = ""
        var path = "/"
        if (queryPart.isNotBlank()) {
            val pluginParam = Uri.parse("ss://dummy?$queryPart").getQueryParameter("plugin").orEmpty()
            if (pluginParam.contains("v2ray-plugin", ignoreCase = true) || pluginParam.contains("mode=websocket", ignoreCase = true)) {
                transport = TransportType.WS
                pluginParam.split(";").forEach { token ->
                    if (token.startsWith("host=")) hostHeader = token.removePrefix("host=")
                    if (token.startsWith("path=")) path = token.removePrefix("path=")
                }
            }
        }

        val finalRemark = remark.ifBlank { "SS-$host:$port" }
        return ServerProfile(
            name = finalRemark,
            countryCode = inferCountryCode(finalRemark),
            protocol = V2RayProtocol.SHADOWSOCKS,
            address = host,
            port = port,
            uuidOrPassword = password,
            ssMethod = method,
            security = if (port in tlsPorts) SecurityType.TLS else SecurityType.NONE,
            transport = transport,
            host = hostHeader,
            path = path,
            allowInsecure = true,
            sourceTag = "SS Import"
        )
    }

    private fun parseSsh(uriString: String): ServerProfile {
        val uri = Uri.parse(uriString)
        val userInfo = uri.userInfo?.let { urlDecode(it) }.orEmpty()
        val username = userInfo.substringBefore(":")
        val password = userInfo.substringAfter(":", "")
        val host = uri.host.orEmpty()
        val port = if (uri.port > 0) uri.port else 22
        require(host.isNotBlank()) { "Invalid SSH URI: missing host" }

        val modeParam = uri.getQueryParameter("mode")?.lowercase().orEmpty()
        val proxyParam = uri.getQueryParameter("proxy").orEmpty()
        val sni = uri.getQueryParameter("sni").orEmpty()
        val hostHeader = uri.getQueryParameter("host").orEmpty()
        val payload = uri.getQueryParameter("payload")?.let { urlDecode(it) }.orEmpty()
        val dnsServer = uri.getQueryParameter("dns").orEmpty()
        val nsDomain = uri.getQueryParameter("ns").orEmpty()
        val pubKey = uri.getQueryParameter("pubkey").orEmpty()
        val securityParam = uri.getQueryParameter("security")?.lowercase()
        val remark = uri.fragment?.let { urlDecode(it) }?.ifBlank { null } ?: "SSH-$host"

        val (proxyHost, proxyPort) = if (proxyParam.isNotBlank()) {
            splitHostPort(proxyParam)
        } else {
            "" to 8080
        }

        val protocol = when {
            modeParam == "slowdns" || modeParam == "dnstt" || nsDomain.isNotBlank() -> V2RayProtocol.SSH_SLOWDNS
            modeParam == "ws" || modeParam == "wss" || modeParam == "ssh_ws" -> V2RayProtocol.SSH_WS
            modeParam == "proxy" || modeParam == "ssh_proxy" || proxyHost.isNotBlank() -> V2RayProtocol.SSH_PROXY
            else -> V2RayProtocol.SSH_DIRECT
        }
        val security = when {
            securityParam == "tls" || modeParam == "wss" || port in tlsPorts -> SecurityType.TLS
            else -> SecurityType.NONE
        }

        return ServerProfile(
            name = remark,
            countryCode = inferCountryCode(remark),
            protocol = protocol,
            address = host,
            port = port,
            uuidOrPassword = password,
            sshUsername = username,
            remoteProxyHost = proxyHost,
            remoteProxyPort = proxyPort,
            customPayload = payload,
            dnsServer = dnsServer,
            dnsttNameserver = nsDomain,
            dnsttPublicKey = pubKey,
            security = security,
            transport = if (protocol == V2RayProtocol.SSH_WS) TransportType.WS else TransportType.TCP,
            sni = sni,
            host = hostHeader,
            allowInsecure = true,
            sourceTag = "SSH Import"
        )
    }

    fun exportPlainUri(server: ServerProfile): String {
        return when (server.protocol) {
            V2RayProtocol.VLESS -> {
                val params = buildList {
                    add("encryption=${urlEncode(server.encryption.ifBlank { "none" })}")
                    add("security=${server.security.wireValue}")
                    add("type=${server.transport.wireValue}")
                    if (server.host.isNotBlank()) add("host=${urlEncode(server.host)}")
                    if (server.sni.isNotBlank()) add("sni=${urlEncode(server.sni)}")
                    if (server.transport == TransportType.WS || server.transport == TransportType.HTTP) {
                        add("path=${urlEncode(server.path.ifBlank { "/" })}")
                    }
                    if (server.transport == TransportType.GRPC && server.serviceName.isNotBlank()) {
                        add("serviceName=${urlEncode(server.serviceName)}")
                    }
                    if (server.headerType.isNotBlank() && server.headerType != "none") {
                        add("headerType=${urlEncode(server.headerType)}")
                    }
                    if (server.allowInsecure) add("allowInsecure=1")
                }.joinToString("&")
                "vless://${server.uuidOrPassword}@${formatHost(server.address)}:${server.port}?$params#${urlEncode(server.name)}"
            }
            V2RayProtocol.VMESS -> {
                val json = JSONObject().apply {
                    put("v", "2")
                    put("ps", server.name)
                    put("add", server.address)
                    put("port", server.port.toString())
                    put("id", server.uuidOrPassword)
                    put("aid", server.alterId.toString())
                    put("scy", server.encryption.ifBlank { "auto" })
                    put("net", server.transport.wireValue)
                    put("type", server.headerType.ifBlank { "none" })
                    put("host", server.host)
                    put("path", if (server.transport == TransportType.GRPC) server.serviceName else server.path)
                    put("tls", if (server.security == SecurityType.TLS) "tls" else "")
                    put("sni", server.sni)
                }
                val encoded = Base64.encodeToString(json.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                "vmess://$encoded"
            }
            V2RayProtocol.SHADOWSOCKS -> {
                val creds = Base64.encodeToString(
                    "${server.ssMethod}:${server.uuidOrPassword}".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
                )
                "ss://$creds@${formatHost(server.address)}:${server.port}#${urlEncode(server.name)}"
            }
            V2RayProtocol.SSH_PROXY, V2RayProtocol.SSH_WS, V2RayProtocol.SSH_DIRECT, V2RayProtocol.SSH_SLOWDNS -> {
                val userCreds = "${urlEncode(server.sshUsername)}:${urlEncode(server.uuidOrPassword)}"
                val params = buildList {
                    val modeTag = when (server.protocol) {
                        V2RayProtocol.SSH_PROXY -> "proxy"
                        V2RayProtocol.SSH_WS -> if (server.security == SecurityType.TLS) "wss" else "ws"
                        V2RayProtocol.SSH_SLOWDNS -> "slowdns"
                        else -> "direct"
                    }
                    add("mode=$modeTag")
                    if (server.remoteProxyHost.isNotBlank()) {
                        add("proxy=${urlEncode("${server.remoteProxyHost}:${server.remoteProxyPort}")}")
                    }
                    if (server.sni.isNotBlank()) add("sni=${urlEncode(server.sni)}")
                    if (server.host.isNotBlank()) add("host=${urlEncode(server.host)}")
                    if (server.customPayload.isNotBlank()) add("payload=${urlEncode(server.customPayload)}")
                    if (server.dnsServer.isNotBlank()) add("dns=${urlEncode(server.dnsServer)}")
                    if (server.dnsttNameserver.isNotBlank()) add("ns=${urlEncode(server.dnsttNameserver)}")
                    if (server.dnsttPublicKey.isNotBlank()) add("pubkey=${urlEncode(server.dnsttPublicKey)}")
                }.joinToString("&")
                "ssh://$userCreds@${formatHost(server.address)}:${server.port}?$params#${urlEncode(server.name)}"
            }
        }
    }

    fun inferCountryCode(name: String): String {
        val upper = name.uppercase()
        return when {
            upper.contains("🇸🇬") || upper.contains("SINGAPORE") || Regex("\\bSG\\b").containsMatchIn(upper) || upper.startsWith("SG") -> "SG"
            upper.contains("🇺🇸") || upper.contains("UNITED STATES") || upper.contains("USA") || Regex("\\bUS\\b").containsMatchIn(upper) -> "US"
            upper.contains("🇯🇵") || upper.contains("JAPAN") || upper.contains("TOKYO") || Regex("\\bJP\\b").containsMatchIn(upper) -> "JP"
            upper.contains("🇹🇭") || upper.contains("THAILAND") || upper.contains("BANGKOK") || Regex("\\bTH\\b").containsMatchIn(upper) -> "TH"
            upper.contains("🇲🇲") || upper.contains("MYANMAR") || upper.contains("YANGON") || Regex("\\bMM\\b").containsMatchIn(upper) -> "MM"
            upper.contains("🇩🇪") || upper.contains("GERMANY") || upper.contains("FRANKFURT") || Regex("\\bDE\\b").containsMatchIn(upper) -> "DE"
            upper.contains("🇬🇧") || upper.contains("UK") || upper.contains("LONDON") || Regex("\\bGB\\b").containsMatchIn(upper) -> "GB"
            upper.contains("🇰🇷") || upper.contains("KOREA") || upper.contains("SEOUL") || Regex("\\bKR\\b").containsMatchIn(upper) -> "KR"
            upper.contains("🇭🇰") || upper.contains("HONG KONG") || Regex("\\bHK\\b").containsMatchIn(upper) -> "HK"
            upper.contains("🇳🇱") || upper.contains("NETHERLANDS") || Regex("\\bNL\\b").containsMatchIn(upper) -> "NL"
            upper.contains("🇮🇳") || upper.contains("INDIA") || upper.contains("MUMBAI") || Regex("\\bIN\\b").containsMatchIn(upper) -> "IN"
            upper.contains("🇮🇩") || upper.contains("INDONESIA") || Regex("\\bID\\b").containsMatchIn(upper) -> "ID"
            upper.contains("🇲🇾") || upper.contains("MALAYSIA") || Regex("\\bMY\\b").containsMatchIn(upper) -> "MY"
            upper.contains("🇻🇳") || upper.contains("VIETNAM") || Regex("\\bVN\\b").containsMatchIn(upper) -> "VN"
            else -> "GL"
        }
    }

    private fun splitHostPort(hostPort: String): Pair<String, Int> {
        return if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            val h = hostPort.substring(1, endBracket)
            val p = hostPort.substring(endBracket + 2).toIntOrNull() ?: 443
            h to p
        } else {
            val idx = hostPort.lastIndexOf(':')
            if (idx > 0) {
                hostPort.substring(0, idx) to (hostPort.substring(idx + 1).toIntOrNull() ?: 443)
            } else {
                hostPort to 443
            }
        }
    }

    private fun formatHost(host: String): String =
        if (host.contains(":") && !host.startsWith("[")) "[$host]" else host

    private fun tryDecodeBase64(input: String): String? {
        return runCatching {
            val clean = input.trim().replace("-", "+").replace("_", "/")
            val padded = clean.padEnd((clean.length + 3) / 4 * 4, '=')
            String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun urlDecode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun urlEncode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8").replace("+", "%20") }.getOrDefault(value)
}
