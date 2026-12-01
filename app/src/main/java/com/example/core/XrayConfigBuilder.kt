package com.example.core

import com.example.model.PayloadPackage
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import org.json.JSONArray
import org.json.JSONObject

object XrayConfigBuilder {

    private val nonTlsPorts = setOf(80, 8080, 8880, 2052, 2082, 2086, 2095)
    private val tlsPorts = setOf(443, 8443, 2053, 2083, 2087, 2096)

    data class EffectiveEndpoint(
        val address: String,
        val port: Int,
        val protocol: V2RayProtocol,
        val security: SecurityType,
        val transport: TransportType,
        val host: String,
        val sni: String,
        val path: String,
        val serviceName: String,
        val headerType: String,
        val allowInsecure: Boolean
    )

    fun resolveEndpoint(
        server: ServerProfile,
        payload: PayloadPackage?,
        globalAllowVlessInsecure: Boolean = true
    ): EffectiveEndpoint {
        val port = payload?.portOverride ?: server.port
        val transport = payload?.transportOverride ?: server.transport
        val security = payload?.securityOverride ?: when {
            port in nonTlsPorts -> SecurityType.NONE
            port in tlsPorts && server.security == SecurityType.NONE -> SecurityType.TLS
            else -> server.security
        }
        val host = payload?.customHost?.takeIf { it.isNotBlank() } ?: server.host
        val sni = payload?.customSni?.takeIf { it.isNotBlank() } ?: server.sni
        val path = payload?.customPath?.takeIf { it.isNotBlank() } ?: server.path.ifBlank { "/" }
        val headerType = payload?.headerTypeOverride?.takeIf { it.isNotBlank() } ?: server.headerType
        val allowInsecure = (payload?.allowInsecureOverride ?: server.allowInsecure) ||
            (globalAllowVlessInsecure && (security == SecurityType.NONE || port in nonTlsPorts))

        return EffectiveEndpoint(
            address = server.address,
            port = port,
            protocol = server.protocol,
            security = security,
            transport = transport,
            host = host,
            sni = sni,
            path = path,
            serviceName = server.serviceName,
            headerType = headerType,
            allowInsecure = allowInsecure
        )
    }

    fun buildJson(
        server: ServerProfile,
        payload: PayloadPackage?,
        globalAllowVlessInsecure: Boolean = true,
        socksPort: Int = 10808,
        httpPort: Int = 10809,
        redactSensitive: Boolean = false
    ): String {
        val eff = resolveEndpoint(server, payload, globalAllowVlessInsecure)

        val displayAddr = if (redactSensitive && server.isLocked && server.lockOptions.hideIp) {
            "***LOCKED_IP***"
        } else {
            eff.address
        }
        val displaySecret = if (redactSensitive && server.isLocked && server.lockOptions.hideUuid) {
            "***LOCKED_CREDENTIAL***"
        } else {
            server.uuidOrPassword
        }
        val displayHost = if (redactSensitive && server.isLocked && server.lockOptions.hideHost) {
            "***LOCKED_HOST***"
        } else {
            eff.host
        }
        val displaySni = if (redactSensitive && server.isLocked && server.lockOptions.hideHost) {
            "***LOCKED_SNI***"
        } else {
            eff.sni
        }

        val root = JSONObject().apply {
            put("log", JSONObject().apply {
                put("loglevel", "warning")
            })

            put("dns", JSONObject().apply {
                put("servers", JSONArray().apply {
                    put("1.1.1.1")
                    put("8.8.8.8")
                })
            })

            put("inbounds", JSONArray().apply {
                put(JSONObject().apply {
                    put("tag", "socks")
                    put("port", socksPort)
                    put("listen", "127.0.0.1")
                    put("protocol", "socks")
                    put("sniffing", JSONObject().apply {
                        put("enabled", true)
                        put("destOverride", JSONArray().apply {
                            put("http")
                            put("tls")
                        })
                    })
                    put("settings", JSONObject().apply {
                        put("auth", "noauth")
                        put("udp", true)
                    })
                })
                put(JSONObject().apply {
                    put("tag", "http")
                    put("port", httpPort)
                    put("listen", "127.0.0.1")
                    put("protocol", "http")
                })
            })

            put("outbounds", JSONArray().apply {
                put(buildProxyOutbound(server, eff, displayAddr, displaySecret, displayHost, displaySni))
                put(JSONObject().apply {
                    put("tag", "direct")
                    put("protocol", "freedom")
                })
                put(JSONObject().apply {
                    put("tag", "block")
                    put("protocol", "blackhole")
                })
            })

            put("routing", JSONObject().apply {
                put("domainStrategy", "IPIfNonMatch")
                put("rules", JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "field")
                        put("ip", JSONArray().put("geoip:private"))
                        put("outboundTag", "direct")
                    })
                })
            })
        }

        return root.toString(2)
    }

    private fun buildProxyOutbound(
        server: ServerProfile,
        eff: EffectiveEndpoint,
        addr: String,
        secret: String,
        hostHeader: String,
        sni: String
    ): JSONObject {
        val settings = when (eff.protocol) {
            V2RayProtocol.VLESS -> JSONObject().apply {
                put("vnext", JSONArray().put(JSONObject().apply {
                    put("address", addr)
                    put("port", eff.port)
                    put("users", JSONArray().put(JSONObject().apply {
                        put("id", secret)
                        put("encryption", server.encryption.ifBlank { "none" })
                        put("level", 0)
                    }))
                }))
            }

            V2RayProtocol.VMESS -> JSONObject().apply {
                put("vnext", JSONArray().put(JSONObject().apply {
                    put("address", addr)
                    put("port", eff.port)
                    put("users", JSONArray().put(JSONObject().apply {
                        put("id", secret)
                        put("alterId", server.alterId)
                        put("security", server.encryption.ifBlank { "auto" })
                        put("level", 0)
                    }))
                }))
            }

            V2RayProtocol.SHADOWSOCKS -> JSONObject().apply {
                put("servers", JSONArray().put(JSONObject().apply {
                    put("address", addr)
                    put("port", eff.port)
                    put("method", server.ssMethod.ifBlank { "aes-256-gcm" })
                    put("password", secret)
                    put("ota", false)
                    put("level", 0)
                }))
            }

            V2RayProtocol.SSH_PROXY, V2RayProtocol.SSH_WS, V2RayProtocol.SSH_DIRECT, V2RayProtocol.SSH_SLOWDNS -> JSONObject().apply {
                put("address", addr)
                put("port", eff.port)
                put("user", if (secret == "***LOCKED_CREDENTIAL***") "***LOCKED_USER***" else server.sshUsername)
                put("password", secret)
            }
        }

        val streamSettings = JSONObject().apply {
            put("network", eff.transport.wireValue)
            put("security", eff.security.wireValue)

            if (eff.security == SecurityType.TLS) {
                put("tlsSettings", JSONObject().apply {
                    put("allowInsecure", eff.allowInsecure)
                    val effectiveSni = sni.ifBlank { hostHeader.ifBlank { addr } }
                    put("serverName", effectiveSni)
                    put("alpn", JSONArray().apply {
                        if (eff.transport == TransportType.GRPC) {
                            put("h2")
                        } else {
                            put("h2")
                            put("http/1.1")
                        }
                    })
                })
            }

            when (eff.transport) {
                TransportType.WS -> {
                    put("wsSettings", JSONObject().apply {
                        put("path", eff.path.ifBlank { "/" })
                        if (hostHeader.isNotBlank()) {
                            put("headers", JSONObject().apply {
                                put("Host", hostHeader)
                            })
                        }
                    })
                }
                TransportType.GRPC -> {
                    put("grpcSettings", JSONObject().apply {
                        put("serviceName", eff.serviceName.ifBlank { eff.path.removePrefix("/") })
                        put("multiMode", false)
                    })
                }
                TransportType.HTTP -> {
                    put("httpSettings", JSONObject().apply {
                        put("path", eff.path.ifBlank { "/" })
                        if (hostHeader.isNotBlank()) {
                            put("host", JSONArray().put(hostHeader))
                        }
                    })
                }
                TransportType.TCP -> {
                    if (eff.headerType.equals("http", ignoreCase = true)) {
                        put("tcpSettings", JSONObject().apply {
                            put("header", JSONObject().apply {
                                put("type", "http")
                                put("request", JSONObject().apply {
                                    put("version", "1.1")
                                    put("method", "GET")
                                    put("path", JSONArray().put(eff.path.ifBlank { "/" }))
                                    put("headers", JSONObject().apply {
                                        if (hostHeader.isNotBlank()) {
                                            put("Host", JSONArray().put(hostHeader))
                                        }
                                        put("Connection", JSONArray().put("keep-alive"))
                                        put("Pragma", "no-cache")
                                    })
                                })
                            })
                        })
                    }
                }
            }

            put("sockopt", JSONObject().apply {
                put("tcpFastOpen", true)
                put("mark", 255)
            })
        }

        return JSONObject().apply {
            put("tag", "proxy")
            put("protocol", when (eff.protocol) {
                V2RayProtocol.VLESS -> "vless"
                V2RayProtocol.VMESS -> "vmess"
                V2RayProtocol.SHADOWSOCKS -> "shadowsocks"
                V2RayProtocol.SSH_PROXY -> "ssh-proxy"
                V2RayProtocol.SSH_WS -> "ssh-ws"
                V2RayProtocol.SSH_DIRECT -> "ssh-direct"
                V2RayProtocol.SSH_SLOWDNS -> "ssh-slowdns"
            })
            put("settings", settings)
            put("streamSettings", streamSettings)
        }
    }
}
