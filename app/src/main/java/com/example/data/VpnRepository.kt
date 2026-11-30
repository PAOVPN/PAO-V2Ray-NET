package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.ConfigCrypto
import com.example.core.V2RayUriParser
import com.example.model.AppSettings
import com.example.model.DefaultPayloads
import com.example.model.OnlineUpdatePayload
import com.example.model.PayloadPackage
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private val Context.paoDataStore: DataStore<Preferences> by preferencesDataStore(name = "pao_v2ray_prefs")

class VpnRepository(private val context: Context) {

    private object Keys {
        val CONFIG_VERSION = stringPreferencesKey("config_version")
        val MARQUEE_NOTICE = stringPreferencesKey("marquee_notice")
        val GITHUB_SYNC_URL = stringPreferencesKey("github_sync_url")
        val TELEGRAM_URL = stringPreferencesKey("telegram_url")
        val ALLOW_VLESS_INSECURE = booleanPreferencesKey("allow_vless_insecure")
        val AUTO_SYNC_ON_LAUNCH = booleanPreferencesKey("auto_sync_on_launch")
        val LOCAL_SOCKS_PORT = intPreferencesKey("local_socks_port")
        val LOCAL_HTTP_PORT = intPreferencesKey("local_http_port")
        val UDPGW_PORT = intPreferencesKey("udpgw_port")
        val HTTP_PROTOCOL_VERSION = stringPreferencesKey("http_protocol_version")
        val CUSTOM_USER_AGENT = stringPreferencesKey("custom_user_agent")
        val SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        val SELECTED_PAYLOAD_ID = stringPreferencesKey("selected_payload_id")
    }

    private val encryptedStoreFile: File
        get() = File(context.filesDir, "pao_configs.enc")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    val settingsFlow: Flow<AppSettings> = context.paoDataStore.data.map { prefs ->
        AppSettings(
            configVersion = prefs[Keys.CONFIG_VERSION] ?: "1.0.0",
            marqueeNotice = prefs[Keys.MARQUEE_NOTICE]
                ?: "PAO V2Ray NET • Ad-Free & Unlimited • Supports VLESS, VMess, Shadowsocks & SSH Payload Tunnel",
            githubSyncUrl = prefs[Keys.GITHUB_SYNC_URL]?.takeIf { it.isNotBlank() }
                ?: DEFAULT_GITHUB_SYNC_URL,
            telegramUrl = prefs[Keys.TELEGRAM_URL]?.takeIf { it.isNotBlank() && it != "https://t.me/" }
                ?: "https://t.me/HiInternets",
            allowVlessInsecure = prefs[Keys.ALLOW_VLESS_INSECURE] ?: true,
            autoSyncOnLaunch = prefs[Keys.AUTO_SYNC_ON_LAUNCH] ?: false,
            localSocksPort = prefs[Keys.LOCAL_SOCKS_PORT]?.takeIf { it in 1024..65535 } ?: 10808,
            localHttpPort = prefs[Keys.LOCAL_HTTP_PORT]?.takeIf { it in 1024..65535 } ?: 10809,
            udpgwPort = prefs[Keys.UDPGW_PORT]?.takeIf { it in 1..65535 } ?: 7300,
            httpProtocolVersion = prefs[Keys.HTTP_PROTOCOL_VERSION]?.takeIf { it.isNotBlank() } ?: "HTTP/1.1",
            customUserAgent = prefs[Keys.CUSTOM_USER_AGENT]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_USER_AGENT
        )
    }

    val selectedServerIdFlow: Flow<String?> = context.paoDataStore.data.map { it[Keys.SELECTED_SERVER_ID] }
    val selectedPayloadIdFlow: Flow<String> = context.paoDataStore.data.map {
        it[Keys.SELECTED_PAYLOAD_ID] ?: DefaultPayloads.presets.first().id
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = settingsFlow.first()
        val updated = transform(current)
        context.paoDataStore.edit { prefs ->
            prefs[Keys.CONFIG_VERSION] = updated.configVersion
            prefs[Keys.MARQUEE_NOTICE] = updated.marqueeNotice
            prefs[Keys.GITHUB_SYNC_URL] = updated.githubSyncUrl
            prefs[Keys.TELEGRAM_URL] = updated.telegramUrl
            prefs[Keys.ALLOW_VLESS_INSECURE] = updated.allowVlessInsecure
            prefs[Keys.AUTO_SYNC_ON_LAUNCH] = updated.autoSyncOnLaunch
            prefs[Keys.LOCAL_SOCKS_PORT] = updated.localSocksPort
            prefs[Keys.LOCAL_HTTP_PORT] = updated.localHttpPort
            prefs[Keys.UDPGW_PORT] = updated.udpgwPort
            prefs[Keys.HTTP_PROTOCOL_VERSION] = updated.httpProtocolVersion
            prefs[Keys.CUSTOM_USER_AGENT] = updated.customUserAgent
        }
    }

    suspend fun setSelectedServerId(id: String?) {
        context.paoDataStore.edit { prefs ->
            if (id == null) prefs.remove(Keys.SELECTED_SERVER_ID)
            else prefs[Keys.SELECTED_SERVER_ID] = id
        }
    }

    suspend fun setSelectedPayloadId(id: String) {
        context.paoDataStore.edit { prefs ->
            prefs[Keys.SELECTED_PAYLOAD_ID] = id
        }
    }

    suspend fun loadEncryptedBundle(): Pair<List<ServerProfile>, List<PayloadPackage>> =
        withContext(Dispatchers.IO) {
            if (!encryptedStoreFile.exists()) {
                return@withContext emptyList<ServerProfile>() to DefaultPayloads.presets
            }
            runCatching {
                val cipherText = encryptedStoreFile.readText(Charsets.UTF_8)
                val plainJson = ConfigCrypto.decryptLocalStore(cipherText)
                val root = JSONObject(plainJson)

                val serversArr = root.optJSONArray("servers") ?: JSONArray()
                val servers = buildList {
                    for (i in 0 until serversArr.length()) {
                        add(ConfigCrypto.jsonToServer(serversArr.getJSONObject(i)))
                    }
                }

                val packagesArr = root.optJSONArray("packages") ?: JSONArray()
                val customPackages = buildList {
                    for (i in 0 until packagesArr.length()) {
                        add(jsonToPayload(packagesArr.getJSONObject(i)))
                    }
                }
                val mergedPackages = if (customPackages.isEmpty()) {
                    DefaultPayloads.presets
                } else {
                    (DefaultPayloads.presets + customPackages).distinctBy { it.id }
                }

                servers to mergedPackages
            }.getOrElse {
                emptyList<ServerProfile>() to DefaultPayloads.presets
            }
        }

    suspend fun saveEncryptedBundle(
        servers: List<ServerProfile>,
        packages: List<PayloadPackage>
    ) = withContext(Dispatchers.IO) {
        val root = JSONObject().apply {
            put("servers", JSONArray().apply {
                servers.forEach { put(ConfigCrypto.serverToJson(it)) }
            })
            val defaultIds = DefaultPayloads.presets.map { it.id }.toSet()
            put("packages", JSONArray().apply {
                packages.filter { it.id !in defaultIds }.forEach { put(payloadToJson(it)) }
            })
        }
        val encrypted = ConfigCrypto.encryptLocalStore(root.toString())
        encryptedStoreFile.writeText(encrypted, Charsets.UTF_8)
    }

    suspend fun fetchOnlineUpdate(url: String, passphrase: String = ""): OnlineUpdatePayload =
        withContext(Dispatchers.IO) {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                "Enter a valid GitHub Raw JSON or Subscription URL (https://...)"
            }
            val request = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "PAO-V2Ray-NET/1.0")
                .header("Accept", "application/json, text/plain")
                .build()

            val body = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                }
                response.body?.string()?.trim()
                    ?: throw IllegalStateException("Empty response body")
            }

            if (body.startsWith("{")) {
                parseStructuredJsonUpdate(body, passphrase)
            } else {
                val parsedServers = V2RayUriParser.parseBatch(body, passphrase)
                    .map { it.copy(sourceTag = "Online Sync") }
                require(parsedServers.isNotEmpty()) {
                    "No valid VLESS, VMess, Shadowsocks, or locked configs found at URL"
                }
                OnlineUpdatePayload(
                    version = "Sync",
                    notice = "Synced ${parsedServers.size} server(s) from remote subscription",
                    telegramUrl = null,
                    servers = parsedServers,
                    packages = emptyList()
                )
            }
        }

    private fun parseStructuredJsonUpdate(jsonStr: String, passphrase: String): OnlineUpdatePayload {
        val root = JSONObject(jsonStr)
        val rawVersion = root.opt("version")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: root.opt("Version")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: root.optString("configVersion", "1")
        val version = rawVersion
        val notice = root.optString("notice", "").ifBlank {
            root.optString("Notice", "").ifBlank {
                root.optString("message", "").ifBlank {
                    "PAO V2Ray NET • Config v$version synced successfully"
                }
            }
        }
        val telegramUrl = root.optString("telegramUrl", "").ifBlank {
            root.optString("telegram", "")
        }.takeIf { it.isNotBlank() }

        val servers = mutableListOf<ServerProfile>()
        val serversArr = root.optJSONArray("servers") ?: root.optJSONArray("Servers")
        if (serversArr != null) {
            for (i in 0 until serversArr.length()) {
                runCatching {
                    val item = serversArr.get(i)
                    when (item) {
                        is String -> {
                            V2RayUriParser.parseSingle(item, passphrase)?.let {
                                servers.add(it.copy(sourceTag = "GitHub Sync"))
                            }
                        }
                        is JSONObject -> {
                            val rawUri = item.optString("uri", "")
                                .ifBlank { item.optString("config", "") }
                                .ifBlank { item.optString("link", "") }
                                .ifBlank { item.optString("url", "") }
                            val countryText = item.optString("country", "")
                            val networkText = item.optString("network", "")
                            if (rawUri.isNotBlank()) {
                                V2RayUriParser.parseSingle(rawUri, passphrase)?.let { parsed ->
                                    val overrideName = item.optString("name", "")
                                        .ifBlank { item.optString("Name", "") }
                                        .ifBlank { parsed.name }
                                    val overrideCountry = item.optString("countryCode", "").ifBlank {
                                        V2RayUriParser.inferCountryCode("$countryText $overrideName")
                                    }
                                    val locked = item.optBoolean("locked", parsed.isLocked)
                                    servers.add(
                                        parsed.copy(
                                            name = overrideName,
                                            countryCode = overrideCountry,
                                            isLocked = locked,
                                            sourceTag = "GitHub Sync",
                                            networkLabel = networkText
                                        )
                                    )
                                }
                            } else {
                                servers.add(
                                    ConfigCrypto.jsonToServer(item).copy(
                                        sourceTag = "GitHub Sync",
                                        networkLabel = networkText
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        val packages = mutableListOf<PayloadPackage>()
        val packagesArr = root.optJSONArray("packages") ?: root.optJSONArray("Packages")
        if (packagesArr != null) {
            for (i in 0 until packagesArr.length()) {
                runCatching {
                    packages.add(jsonToPayload(packagesArr.getJSONObject(i)))
                }
            }
        }

        return OnlineUpdatePayload(
            version = version,
            notice = notice,
            telegramUrl = telegramUrl,
            servers = servers,
            packages = packages
        )
    }

    private fun payloadToJson(pkg: PayloadPackage): JSONObject = JSONObject().apply {
        put("id", pkg.id)
        put("name", pkg.name)
        put("operatorTag", pkg.operatorTag)
        put("subtitle", pkg.subtitle)
        pkg.portOverride?.let { put("portOverride", it) }
        pkg.transportOverride?.let { put("transportOverride", it.name) }
        pkg.securityOverride?.let { put("securityOverride", it.name) }
        pkg.customHost?.let { put("customHost", it) }
        pkg.customPath?.let { put("customPath", it) }
        pkg.customSni?.let { put("customSni", it) }
        pkg.headerTypeOverride?.let { put("headerTypeOverride", it) }
        pkg.allowInsecureOverride?.let { put("allowInsecureOverride", it) }
    }

    private fun jsonToPayload(json: JSONObject): PayloadPackage {
        val id = json.optString("id").ifBlank { "pkg_${json.optString("name").hashCode()}" }
        return PayloadPackage(
            id = id,
            name = json.optString("name", "Custom Package"),
            operatorTag = json.optString("operatorTag", "NET"),
            subtitle = json.optString("subtitle", "Custom network payload"),
            portOverride = if (json.has("portOverride") && !json.isNull("portOverride")) {
                json.optInt("portOverride")
            } else null,
            transportOverride = json.optString("transportOverride", "").takeIf { it.isNotBlank() }?.let {
                runCatching { TransportType.valueOf(it.uppercase()) }.getOrNull()
            },
            securityOverride = json.optString("securityOverride", "").takeIf { it.isNotBlank() }?.let {
                runCatching { SecurityType.valueOf(it.uppercase()) }.getOrNull()
            },
            customHost = json.optString("customHost", "").takeIf { it.isNotBlank() },
            customPath = json.optString("customPath", "").takeIf { it.isNotBlank() },
            customSni = json.optString("customSni", "").takeIf { it.isNotBlank() },
            headerTypeOverride = json.optString("headerTypeOverride", "").takeIf { it.isNotBlank() },
            allowInsecureOverride = if (json.has("allowInsecureOverride") && !json.isNull("allowInsecureOverride")) {
                json.optBoolean("allowInsecureOverride")
            } else null
        )
    }

    companion object {
        const val DEFAULT_GITHUB_SYNC_URL =
            "https://raw.githubusercontent.com/PAOVPN/PAO-V2Ray-NET/main/PAO-V2ray.json"

        val SAMPLE_GITHUB_JSON_SCHEMA = """
            {
              "version": "2.4.0",
              "notice": "PAO V2Ray NET • Servers updated! Ports 80, 8080, 8880 & 443 ready.",
              "telegramUrl": "https://t.me/your_channel",
              "servers": [
                {
                  "name": "SG Singapore VIP",
                  "countryCode": "SG",
                  "uri": "vless://uuid@host:80?encryption=none&security=none&type=ws&host=cdn.example.com&path=/ws#SG"
                }
              ],
              "packages": [
                {
                  "id": "my_operator_ws80",
                  "name": "Operator Bypass • Port 80",
                  "operatorTag": "OP80",
                  "subtitle": "Custom HTTP Host + WS Port 80",
                  "portOverride": 80,
                  "transportOverride": "WS",
                  "securityOverride": "NONE",
                  "customHost": "m.example.com",
                  "allowInsecureOverride": true
                }
              ]
            }
        """.trimIndent()
    }
}
