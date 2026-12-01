package com.example.core

import android.util.Base64
import com.example.model.LockOptions
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object ConfigCrypto {

    private const val PREFIX = "paovpn://v1:"
    private const val ALT_PREFIX_V1 = "paolock://v1:"
    private const val ALT_PREFIX = "paolock://"
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 10_000

    fun isLockedUri(input: String): Boolean {
        val trimmed = input.trim()
        return trimmed.startsWith(PREFIX, ignoreCase = true) ||
            trimmed.startsWith(ALT_PREFIX, ignoreCase = true)
    }

    fun encryptServer(
        server: ServerProfile,
        passphrase: String = "",
        lockOptions: LockOptions = LockOptions()
    ): String {
        val secret = passphrase.ifBlank { NativeKeyBridge.getMasterKey() }
        val payloadJson = serverToJson(server.copy(isLocked = true, lockOptions = lockOptions)).toString()
        val encrypted = encryptBytes(payloadJson.toByteArray(Charsets.UTF_8), secret)
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP or Base64.URL_SAFE)
        return "$PREFIX$encoded"
    }

    fun decryptServer(
        lockedUri: String,
        passphrase: String = ""
    ): ServerProfile {
        val trimmed = lockedUri.trim()
        val b64 = when {
            trimmed.startsWith(PREFIX, ignoreCase = true) -> trimmed.substring(PREFIX.length)
            trimmed.startsWith(ALT_PREFIX_V1, ignoreCase = true) -> trimmed.substring(ALT_PREFIX_V1.length)
            trimmed.startsWith(ALT_PREFIX, ignoreCase = true) -> trimmed.substring(ALT_PREFIX.length)
            else -> throw IllegalArgumentException("Invalid locked config prefix. Expected paovpn://v1: or paolock://")
        }.trim()
        val raw = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP)
        val secret = passphrase.ifBlank { NativeKeyBridge.getMasterKey() }
        val plainBytes = decryptBytes(raw, secret)
        val json = JSONObject(String(plainBytes, Charsets.UTF_8))
        return jsonToServer(json).copy(isLocked = true)
    }

    fun encryptLocalStore(plainJson: String): String {
        val encrypted = encryptBytes(plainJson.toByteArray(Charsets.UTF_8), NativeKeyBridge.getMasterKey())
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptLocalStore(cipherBase64: String): String {
        val raw = Base64.decode(cipherBase64, Base64.NO_WRAP)
        val plain = decryptBytes(raw, NativeKeyBridge.getMasterKey())
        return String(plain, Charsets.UTF_8)
    }

    private fun encryptBytes(plain: ByteArray, passphrase: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plain)
        return salt + iv + ciphertext
    }

    private fun decryptBytes(packed: ByteArray, passphrase: String): ByteArray {
        require(packed.size > SALT_LEN + IV_LEN + 16) { "Corrupted encrypted payload" }
        val salt = packed.copyOfRange(0, SALT_LEN)
        val iv = packed.copyOfRange(SALT_LEN, SALT_LEN + IV_LEN)
        val ciphertext = packed.copyOfRange(SALT_LEN + IV_LEN, packed.size)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, 256)
        val encoded = factory.generateSecret(spec).encoded
        return SecretKeySpec(encoded, "AES")
    }

    fun serverToJson(server: ServerProfile): JSONObject = JSONObject().apply {
        put("id", server.id)
        put("name", server.name)
        put("countryCode", server.countryCode)
        put("protocol", server.protocol.name)
        put("address", server.address)
        put("port", server.port)
        put("uuidOrPassword", server.uuidOrPassword)
        put("alterId", server.alterId)
        put("encryption", server.encryption)
        put("ssMethod", server.ssMethod)
        put("security", server.security.name)
        put("transport", server.transport.name)
        put("sni", server.sni)
        put("host", server.host)
        put("path", server.path)
        put("serviceName", server.serviceName)
        put("headerType", server.headerType)
        put("allowInsecure", server.allowInsecure)
        put("sshUsername", server.sshUsername)
        put("remoteProxyHost", server.remoteProxyHost)
        put("remoteProxyPort", server.remoteProxyPort)
        put("customPayload", server.customPayload)
        put("dnsServer", server.dnsServer)
        put("dnsttNameserver", server.dnsttNameserver)
        put("dnsttPublicKey", server.dnsttPublicKey)
        put("isLocked", server.isLocked)
        put("sourceTag", server.sourceTag)
        put("networkLabel", server.networkLabel)
        put("lockOptions", JSONObject().apply {
            put("hideIp", server.lockOptions.hideIp)
            put("hideUuid", server.lockOptions.hideUuid)
            put("hideHost", server.lockOptions.hideHost)
            put("lockEdit", server.lockOptions.lockEdit)
        })
    }

    fun jsonToServer(json: JSONObject): ServerProfile {
        val lockObj = json.optJSONObject("lockOptions")
        val lockOptions = if (lockObj != null) {
            LockOptions(
                hideIp = lockObj.optBoolean("hideIp", true),
                hideUuid = lockObj.optBoolean("hideUuid", true),
                hideHost = lockObj.optBoolean("hideHost", true),
                lockEdit = lockObj.optBoolean("lockEdit", true)
            )
        } else {
            LockOptions()
        }
        return ServerProfile(
            id = json.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
            name = json.optString("name", "Imported Server"),
            countryCode = json.optString("countryCode", "GL"),
            protocol = runCatching {
                V2RayProtocol.valueOf(json.optString("protocol", "VLESS").uppercase())
            }.getOrDefault(V2RayProtocol.VLESS),
            address = json.optString("address", ""),
            port = json.optInt("port", 443),
            uuidOrPassword = json.optString("uuidOrPassword", ""),
            alterId = json.optInt("alterId", 0),
            encryption = json.optString("encryption", "none"),
            ssMethod = json.optString("ssMethod", "aes-256-gcm"),
            security = runCatching {
                SecurityType.valueOf(json.optString("security", "NONE").uppercase())
            }.getOrDefault(SecurityType.NONE),
            transport = runCatching {
                TransportType.valueOf(json.optString("transport", "WS").uppercase())
            }.getOrDefault(TransportType.WS),
            sni = json.optString("sni", ""),
            host = json.optString("host", ""),
            path = json.optString("path", "/"),
            serviceName = json.optString("serviceName", ""),
            headerType = json.optString("headerType", "none"),
            allowInsecure = json.optBoolean("allowInsecure", true),
            sshUsername = json.optString("sshUsername", ""),
            remoteProxyHost = json.optString("remoteProxyHost", ""),
            remoteProxyPort = json.optInt("remoteProxyPort", 8080),
            customPayload = json.optString("customPayload", ""),
            dnsServer = json.optString("dnsServer", ""),
            dnsttNameserver = json.optString("dnsttNameserver", ""),
            dnsttPublicKey = json.optString("dnsttPublicKey", ""),
            isLocked = json.optBoolean("isLocked", false),
            lockOptions = lockOptions,
            sourceTag = json.optString("sourceTag", "Imported"),
            networkLabel = json.optString("networkLabel", "")
        )
    }

    fun displayAddress(server: ServerProfile): String {
        return if (server.isLocked && server.lockOptions.hideIp) "•••.•••.•••.•••" else server.address
    }

    fun displaySecret(server: ServerProfile): String {
        return if (server.isLocked && server.lockOptions.hideUuid) "••••••••-••••-••••" else {
            if (server.uuidOrPassword.length > 10) {
                server.uuidOrPassword.take(4) + "••••" + server.uuidOrPassword.takeLast(4)
            } else {
                "••••"
            }
        }
    }

    fun displayHost(server: ServerProfile): String {
        val raw = server.host.ifBlank { server.sni }
        if (raw.isBlank()) return "Default"
        return if (server.isLocked && server.lockOptions.hideHost) "•••.locked" else raw
    }

    fun sanitizeLog(message: String, server: ServerProfile?): String {
        var out = message
        if (server != null) {
            if (server.customPayload.isNotBlank()) {
                out = out.replace(server.customPayload, "•••", ignoreCase = true)
                server.customPayload.lines().map { it.trim() }.filter { it.length >= 4 }.forEach { line ->
                    out = out.replace(line, "•••", ignoreCase = true)
                }
            }
            if (server.address.isNotBlank()) {
                out = out.replace(server.address, "•••", ignoreCase = true)
            }
            if (server.uuidOrPassword.isNotBlank()) {
                out = out.replace(server.uuidOrPassword, "•••", ignoreCase = true)
            }
            if (server.sshUsername.isNotBlank()) {
                out = out.replace(server.sshUsername, "•••", ignoreCase = true)
            }
            if (server.remoteProxyHost.isNotBlank()) {
                out = out.replace(server.remoteProxyHost, "•••", ignoreCase = true)
            }
            if (server.remoteProxyPort > 0) {
                out = out.replace(Regex("\\b${server.remoteProxyPort}\\b"), "•••")
            }
            if (server.host.isNotBlank()) {
                out = out.replace(server.host, "•••", ignoreCase = true)
            }
            if (server.sni.isNotBlank()) {
                out = out.replace(server.sni, "•••", ignoreCase = true)
            }
            if (server.dnsServer.isNotBlank()) {
                out = out.replace(server.dnsServer, "•••", ignoreCase = true)
            }
            if (server.dnsttNameserver.isNotBlank()) {
                out = out.replace(server.dnsttNameserver, "•••", ignoreCase = true)
            }
            if (server.dnsttPublicKey.isNotBlank()) {
                out = out.replace(server.dnsttPublicKey, "•••", ignoreCase = true)
            }
            out = out.replace(Regex("\\b${server.port}\\b"), "•••")
        }
        // Scrub any IPv4 addresses or host:port patterns leaked from exceptions
        out = out.replace(Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d{1,5})?\\b"), "•••")
        out = out.replace(Regex("\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b"), "•••")
        return out
    }
}
