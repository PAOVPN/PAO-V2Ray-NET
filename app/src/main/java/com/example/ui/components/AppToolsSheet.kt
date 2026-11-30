package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.V2RayUriParser
import com.example.data.VpnRepository
import com.example.model.AppSettings
import com.example.model.LockOptions
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import com.example.ui.theme.BgDeepCarbon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppToolsSheet(
    initialTab: Int = 0,
    settings: AppSettings,
    selectedServer: ServerProfile?,
    coreSummary: String,
    onImportConfigs: (rawInput: String, passphrase: String) -> Unit,
    onAddManualServer: (
        name: String,
        countryCode: String,
        protocol: V2RayProtocol,
        address: String,
        port: Int,
        uuidOrPassword: String,
        ssMethod: String,
        security: SecurityType,
        transport: TransportType,
        hostHeader: String,
        sni: String,
        path: String,
        serviceName: String,
        headerType: String,
        allowInsecure: Boolean,
        sshUsername: String,
        remoteProxy: String,
        customPayload: String
    ) -> Unit,
    onExportLockedConfig: (ServerProfile, String, LockOptions) -> String,
    onLockInPlace: (ServerProfile, LockOptions) -> Unit,
    onShareText: (String) -> Unit,
    onSaveSettings: (
        githubUrl: String,
        telegramUrl: String,
        marqueeNotice: String,
        configVersion: String,
        allowVlessInsecure: Boolean,
        autoSyncOnLaunch: Boolean,
        localSocksPort: Int,
        localHttpPort: Int,
        udpgwPort: Int,
        httpProtocolVersion: String
    ) -> Unit,
    onSyncNow: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = "PAO App Tools & Core",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))

            val tabs = listOf("Import URI", "Add Server / SSH", "AES Lock", "Core & Ports")
            ScrollableTabRow(
                selectedTabIndex = selectedTab.coerceAtMost(tabs.lastIndex),
                containerColor = SurfaceDark,
                contentColor = NeonGreen,
                edgePadding = 12.dp
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = title,
                                color = if (selectedTab == idx) NeonGreen else TextSecondary,
                                fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        modifier = Modifier.testTag("app_tools_tab_$idx")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // IMPORT TAB
                        var uriText by remember { mutableStateOf("") }
                        var unlockPass by remember { mutableStateOf("") }

                        Text(
                            text = "Paste VLESS, VMess, Shadowsocks (ss://), SSH (ssh://), Base64 subscription, or AES-Locked (paovpn://v1:...) config:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        OutlinedTextField(
                            value = uriText,
                            onValueChange = { uriText = it },
                            label = { Text("Config URI / Subscription") },
                            placeholder = { Text("vless:// | vmess:// | ss:// | ssh:// | paovpn://v1:...") },
                            minLines = 4,
                            maxLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_uri_input")
                        )

                        OutlinedTextField(
                            value = unlockPass,
                            onValueChange = { unlockPass = it },
                            label = { Text("AES Unlock Passphrase (optional)") },
                            placeholder = { Text("Leave blank for default app lock key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.getText()?.text?.let { uriText = it }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("paste_clipboard_button")
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Paste")
                            }
                            Button(
                                onClick = {
                                    onImportConfigs(uriText, unlockPass)
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonGreen,
                                    contentColor = BgDeepCarbon
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("confirm_import_button")
                            ) {
                                Text("Import Config", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    1 -> {
                        // CLEAN 2-CATEGORY SERVER BUILDER: "V2Ray (Xray)" vs "SSH Tunnel"
                        var serverCategory by remember { mutableIntStateOf(0) } // 0 = V2Ray (Xray), 1 = SSH Tunnel

                        var name by remember { mutableStateOf("") }
                        var country by remember { mutableStateOf("SG") }
                        var protocol by remember { mutableStateOf(V2RayProtocol.VLESS) }
                        var address by remember { mutableStateOf("") }
                        var port by remember { mutableStateOf("80") }

                        // V2Ray specific state
                        var v2rayCredential by remember { mutableStateOf("") }
                        var ssMethod by remember { mutableStateOf("aes-256-gcm") }
                        var security by remember { mutableStateOf(SecurityType.NONE) }
                        var transport by remember { mutableStateOf(TransportType.WS) }
                        var v2rayPath by remember { mutableStateOf("/") }
                        var v2raySni by remember { mutableStateOf("") }

                        // SSH specific state
                        var sshUsername by remember { mutableStateOf("") }
                        var sshPassword by remember { mutableStateOf("") }
                        var showSshPassword by remember { mutableStateOf(false) }
                        var proxyHost by remember { mutableStateOf("") }
                        var proxyPort by remember { mutableStateOf("8080") }
                        var sshSni by remember { mutableStateOf("") }
                        var sshUseTls by remember { mutableStateOf(false) }
                        var customPayload by remember { mutableStateOf("") }

                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // 1. Main Category Selector: V2Ray (Xray) | SSH Tunnel
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(BgDeepCarbon, RoundedCornerShape(14.dp))
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("V2Ray (Xray)", "SSH Tunnel").forEachIndexed { idx, title ->
                                    val selected = serverCategory == idx
                                    Button(
                                        onClick = {
                                            serverCategory = idx
                                            if (idx == 0 && protocol.isSshMode) {
                                                protocol = V2RayProtocol.VLESS
                                                port = "80"
                                                transport = TransportType.WS
                                                security = SecurityType.NONE
                                            } else if (idx == 1 && !protocol.isSshMode) {
                                                protocol = V2RayProtocol.SSH_PROXY
                                                port = "22"
                                                sshUseTls = false
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (selected) NeonGreen else SurfaceDark,
                                            contentColor = if (selected) BgDeepCarbon else TextSecondary
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag(if (idx == 0) "category_tab_v2ray" else "category_tab_ssh")
                                    ) {
                                        Text(
                                            text = title,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            if (serverCategory == 0) {
                                // ================= V2RAY (XRAY) =================
                                val v2rayTypes = listOf(
                                    V2RayProtocol.VLESS,
                                    V2RayProtocol.VMESS,
                                    V2RayProtocol.SHADOWSOCKS
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SurfaceElevated, RoundedCornerShape(14.dp))
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Protocol",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanAccent
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        v2rayTypes.forEach { proto ->
                                            FilterChip(
                                                selected = protocol == proto,
                                                onClick = { protocol = proto },
                                                label = { Text(proto.label) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = NeonGreen.copy(alpha = 0.22f),
                                                    selectedLabelColor = NeonGreen
                                                ),
                                                modifier = Modifier.testTag("mode_chip_${proto.name.lowercase()}")
                                            )
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = name,
                                            onValueChange = { name = it },
                                            label = { Text("Server Name") },
                                            placeholder = { Text("SG VIP-80") },
                                            singleLine = true,
                                            modifier = Modifier.weight(2f)
                                        )
                                        OutlinedTextField(
                                            value = country,
                                            onValueChange = { country = it.uppercase().take(2) },
                                            label = { Text("Flag") },
                                            placeholder = { Text("SG") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = address,
                                            onValueChange = { address = it },
                                            label = { Text("Host / IP") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(2f)
                                                .testTag("manual_address_input")
                                        )
                                        OutlinedTextField(
                                            value = port,
                                            onValueChange = { port = it.filter(Char::isDigit).take(5) },
                                            label = { Text("Port") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("manual_port_input")
                                        )
                                    }

                                    OutlinedTextField(
                                        value = v2rayCredential,
                                        onValueChange = { v2rayCredential = it },
                                        label = {
                                            Text(if (protocol == V2RayProtocol.SHADOWSOCKS) "Password" else "UUID")
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("manual_uuid_input")
                                    )

                                    if (protocol == V2RayProtocol.SHADOWSOCKS) {
                                        OutlinedTextField(
                                            value = ssMethod,
                                            onValueChange = { ssMethod = it },
                                            label = { Text("Cipher Method (e.g. aes-256-gcm)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Text(
                                        text = "Network & TLS",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanAccent
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(TransportType.WS, TransportType.TCP, TransportType.GRPC).forEach { tr ->
                                            FilterChip(
                                                selected = transport == tr,
                                                onClick = { transport = tr },
                                                label = { Text(tr.label) }
                                            )
                                        }
                                        FilterChip(
                                            selected = security == SecurityType.TLS,
                                            onClick = {
                                                security = if (security == SecurityType.TLS) SecurityType.NONE else SecurityType.TLS
                                            },
                                            label = { Text("TLS") }
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = v2rayPath,
                                            onValueChange = { v2rayPath = it },
                                            label = { Text(if (transport == TransportType.GRPC) "Service Name" else "Path") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = v2raySni,
                                            onValueChange = { v2raySni = it },
                                            label = { Text("SNI") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("manual_sni_input")
                                        )
                                    }
                                }
                            } else {
                                // ================= SSH TUNNEL =================
                                val sshTypes = listOf(
                                    V2RayProtocol.SSH_PROXY,
                                    V2RayProtocol.SSH_WS,
                                    V2RayProtocol.SSH_DIRECT
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SurfaceElevated, RoundedCornerShape(14.dp))
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "SSH Mode",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanAccent
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        sshTypes.forEach { proto ->
                                            FilterChip(
                                                selected = protocol == proto,
                                                onClick = {
                                                    protocol = proto
                                                    when (proto) {
                                                        V2RayProtocol.SSH_PROXY, V2RayProtocol.SSH_DIRECT -> {
                                                            if (port in setOf("80", "443", "8080", "8880")) port = "22"
                                                            sshUseTls = false
                                                        }
                                                        V2RayProtocol.SSH_WS -> {
                                                            if (port == "22") port = "80"
                                                        }
                                                        else -> {}
                                                    }
                                                },
                                                label = { Text(proto.label) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = NeonGreen.copy(alpha = 0.22f),
                                                    selectedLabelColor = NeonGreen
                                                ),
                                                modifier = Modifier.testTag("mode_chip_${proto.name.lowercase()}")
                                            )
                                        }
                                    }

                                    // Server Name & Flag
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = name,
                                            onValueChange = { name = it },
                                            label = { Text("Server Name") },
                                            placeholder = { Text("SG SSH Tunnel") },
                                            singleLine = true,
                                            modifier = Modifier.weight(2f)
                                        )
                                        OutlinedTextField(
                                            value = country,
                                            onValueChange = { country = it.uppercase().take(2) },
                                            label = { Text("Flag") },
                                            placeholder = { Text("SG") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    // Server Host / IP & SSH Port
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = address,
                                            onValueChange = { address = it },
                                            label = { Text("Server Host / IP") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(2f)
                                                .testTag("manual_address_input")
                                        )
                                        OutlinedTextField(
                                            value = port,
                                            onValueChange = { port = it.filter(Char::isDigit).take(5) },
                                            label = { Text("SSH Port") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("manual_port_input")
                                        )
                                    }

                                    // Quick SSH port presets
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("22", "80", "443", "8080", "8880").forEach { presetPort ->
                                            FilterChip(
                                                selected = port == presetPort,
                                                onClick = {
                                                    port = presetPort
                                                    if (protocol == V2RayProtocol.SSH_WS) {
                                                        sshUseTls = presetPort == "443"
                                                    }
                                                },
                                                label = { Text(presetPort) }
                                            )
                                        }
                                    }

                                    // Username & Password
                                    OutlinedTextField(
                                        value = sshUsername,
                                        onValueChange = { sshUsername = it },
                                        label = { Text("Username") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("manual_ssh_username_input")
                                    )

                                    OutlinedTextField(
                                        value = sshPassword,
                                        onValueChange = { sshPassword = it },
                                        label = { Text("Password") },
                                        visualTransformation = if (showSshPassword) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        trailingIcon = {
                                            IconButton(onClick = { showSshPassword = !showSshPassword }) {
                                                Icon(
                                                    imageVector = if (showSshPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = "Toggle password visibility",
                                                    tint = TextSecondary
                                                )
                                            }
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("manual_uuid_input")
                                    )

                                    // Conditional: Remote HTTP Proxy (Host + Port) ONLY for "SSH + Proxy"
                                    if (protocol == V2RayProtocol.SSH_PROXY) {
                                        Text(
                                            text = "Remote HTTP Proxy",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CyanAccent
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedTextField(
                                                value = proxyHost,
                                                onValueChange = { proxyHost = it },
                                                label = { Text("Proxy Host / IP") },
                                                placeholder = { Text("proxy.example.com") },
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(2f)
                                                    .testTag("manual_remote_proxy_host_input")
                                            )
                                            OutlinedTextField(
                                                value = proxyPort,
                                                onValueChange = { proxyPort = it.filter(Char::isDigit).take(5) },
                                                label = { Text("Port") },
                                                placeholder = { Text("8080") },
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("manual_remote_proxy_port_input")
                                            )
                                        }
                                    }

                                    // Conditional: SNI / Bug Host + WSS TLS ONLY for "SSH + WS/WSS"
                                    if (protocol == V2RayProtocol.SSH_WS) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Enable WSS (SSL/TLS)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextPrimary
                                            )
                                            Switch(
                                                checked = sshUseTls,
                                                onCheckedChange = { sshUseTls = it }
                                            )
                                        }
                                        OutlinedTextField(
                                            value = sshSni,
                                            onValueChange = { sshSni = it },
                                            label = { Text("SNI / Bug Host") },
                                            placeholder = { Text("bug.example.com") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("manual_sni_input")
                                        )
                                    }

                                    // Custom Payload (Multiline) + Side Shortcut Buttons
                                    Text(
                                        text = "Custom Payload",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanAccent
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        OutlinedTextField(
                                            value = customPayload,
                                            onValueChange = { customPayload = it },
                                            label = { Text("HTTP Payload") },
                                            placeholder = {
                                                Text("CONNECT [host_port] [protocol][crlf]Host: [host][crlf][crlf]")
                                            },
                                            minLines = 5,
                                            maxLines = 8,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("manual_custom_payload_input")
                                        )
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.width(82.dp)
                                        ) {
                                            listOf("[crlf]", "[split]", "[host]", "[ua]").forEach { tag ->
                                                OutlinedButton(
                                                    onClick = { customPayload += tag },
                                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                                        horizontal = 6.dp,
                                                        vertical = 4.dp
                                                    ),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(34.dp)
                                                ) {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = CyanAccent,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("[port]", "[host_port]", "[protocol]", "[instant_split]", "[delay_split]").forEach { extraTag ->
                                            FilterChip(
                                                selected = false,
                                                onClick = { customPayload += extraTag },
                                                label = { Text(extraTag, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    if (serverCategory == 0) {
                                        val isGrpc = transport == TransportType.GRPC
                                        onAddManualServer(
                                            name,
                                            country,
                                            protocol,
                                            address,
                                            port.toIntOrNull() ?: 80,
                                            v2rayCredential,
                                            ssMethod,
                                            security,
                                            transport,
                                            v2raySni,
                                            v2raySni,
                                            if (isGrpc) "/" else v2rayPath.ifBlank { "/" },
                                            if (isGrpc) v2rayPath.removePrefix("/") else "",
                                            "none",
                                            true,
                                            "",
                                            "",
                                            ""
                                        )
                                    } else {
                                        val effectiveProxy = if (protocol == V2RayProtocol.SSH_PROXY && proxyHost.isNotBlank()) {
                                            "${proxyHost.trim()}:${proxyPort.trim().ifBlank { "8080" }}"
                                        } else {
                                            ""
                                        }
                                        val effectiveSni = if (protocol == V2RayProtocol.SSH_WS) sshSni.trim() else ""
                                        val effectiveSec = if (protocol == V2RayProtocol.SSH_WS && sshUseTls) {
                                            SecurityType.TLS
                                        } else {
                                            SecurityType.NONE
                                        }
                                        onAddManualServer(
                                            name,
                                            country,
                                            protocol,
                                            address,
                                            port.toIntOrNull() ?: if (protocol == V2RayProtocol.SSH_WS) 80 else 22,
                                            sshPassword,
                                            "aes-256-gcm",
                                            effectiveSec,
                                            if (protocol == V2RayProtocol.SSH_WS) TransportType.WS else TransportType.TCP,
                                            effectiveSni,
                                            effectiveSni,
                                            "/",
                                            "",
                                            "none",
                                            true,
                                            sshUsername,
                                            effectiveProxy,
                                            customPayload
                                        )
                                    }
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonGreen,
                                    contentColor = BgDeepCarbon
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("save_manual_server_button")
                            ) {
                                Text("Save Server Profile", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    2 -> {
                        // AES CONFIG LOCK & EXPORT
                        if (selectedServer == null) {
                            Text(
                                text = "Select or import a server profile first to lock & export it with AES-256 encryption.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        } else {
                            var customPass by remember { mutableStateOf("") }
                            var hideIp by remember { mutableStateOf(true) }
                            var hideUuid by remember { mutableStateOf(true) }
                            var hideHost by remember { mutableStateOf(true) }
                            var exportedText by remember { mutableStateOf("") }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceElevated, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = CyanAccent)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = selectedServer.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (selectedServer.isLocked) {
                                            "Locked • IP/Port/Credentials/Payload hidden in UI & Logs"
                                        } else {
                                            "Ready • Encrypt with C++ Native JNI AES-256"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selectedServer.isLocked) NeonGreen else TextSecondary
                                    )
                                }
                            }

                            LockCheckboxRow("Hide Server IP / Address", hideIp) { hideIp = it }
                            LockCheckboxRow("Hide UUID / Password", hideUuid) { hideUuid = it }
                            LockCheckboxRow("Hide Custom Host / SNI", hideHost) { hideHost = it }

                            OutlinedTextField(
                                value = customPass,
                                onValueChange = { customPass = it },
                                label = { Text("Custom Lock Passphrase (optional)") },
                                placeholder = { Text("Blank = built-in AES-256 app key") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        onLockInPlace(
                                            selectedServer,
                                            LockOptions(hideIp = hideIp, hideUuid = hideUuid, hideHost = hideHost)
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Lock in App")
                                }
                                Button(
                                    onClick = {
                                        exportedText = onExportLockedConfig(
                                            selectedServer,
                                            customPass,
                                            LockOptions(hideIp = hideIp, hideUuid = hideUuid, hideHost = hideHost)
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanAccent,
                                        contentColor = BgDeepCarbon
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("generate_aes_export_button")
                                ) {
                                    Text("Generate AES", fontWeight = FontWeight.Bold)
                                }
                            }

                            if (!selectedServer.isLocked) {
                                OutlinedButton(
                                    onClick = {
                                        exportedText = V2RayUriParser.exportPlainUri(selectedServer)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Export Standard URI (Unlocked)")
                                }
                            }

                            if (exportedText.isNotBlank()) {
                                OutlinedTextField(
                                    value = exportedText,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Exported Output") },
                                    minLines = 3,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { clipboard.setText(AnnotatedString(exportedText)) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copy")
                                    }
                                    Button(
                                        onClick = { onShareText(exportedText) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = NeonGreen,
                                            contentColor = BgDeepCarbon
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share")
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        // CORE, LOCAL PORT SETTINGS & TELEGRAM
                        var telegramUrl by remember(settings.telegramUrl) { mutableStateOf(settings.telegramUrl) }
                        var allowInsecure by remember(settings.allowVlessInsecure) { mutableStateOf(settings.allowVlessInsecure) }
                        var autoSync by remember(settings.autoSyncOnLaunch) { mutableStateOf(settings.autoSyncOnLaunch) }
                        var socksPort by remember(settings.localSocksPort) { mutableStateOf(settings.localSocksPort.toString()) }
                        var httpPort by remember(settings.localHttpPort) { mutableStateOf(settings.localHttpPort.toString()) }
                        var udpgwPort by remember(settings.udpgwPort) { mutableStateOf(settings.udpgwPort.toString()) }
                        var httpProto by remember(settings.httpProtocolVersion) { mutableStateOf(settings.httpProtocolVersion) }

                        Text(
                            text = coreSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonGreen,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BgDeepCarbon, RoundedCornerShape(10.dp))
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        )

                        Text("Local Tunnel Port Settings", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = socksPort,
                                onValueChange = { socksPort = it.filter(Char::isDigit).take(5) },
                                label = { Text("SOCKS5 Port") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_socks_port_input")
                            )
                            OutlinedTextField(
                                value = httpPort,
                                onValueChange = { httpPort = it.filter(Char::isDigit).take(5) },
                                label = { Text("HTTP Port") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_http_port_input")
                            )
                            OutlinedTextField(
                                value = udpgwPort,
                                onValueChange = { udpgwPort = it.filter(Char::isDigit).take(5) },
                                label = { Text("UDPGW Port") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_udpgw_port_input")
                            )
                        }

                        Text("Payload [protocol] Version", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("HTTP/1.1", "HTTP/1.2").forEach { ver ->
                                FilterChip(
                                    selected = httpProto == ver,
                                    onClick = { httpProto = ver },
                                    label = { Text(ver) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = telegramUrl,
                            onValueChange = { telegramUrl = it },
                            label = { Text("Telegram Channel URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("XRAY_VLESS_ALLOW_INSECURE=1", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("Required for plain VLESS / WSS self-signed TLS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(checked = allowInsecure, onCheckedChange = { allowInsecure = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Auto-Sync Servers on Launch", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            Switch(checked = autoSync, onCheckedChange = { autoSync = it })
                        }

                        Button(
                            onClick = {
                                onSaveSettings(
                                    settings.githubSyncUrl,
                                    telegramUrl,
                                    settings.marqueeNotice,
                                    settings.configVersion,
                                    allowInsecure,
                                    autoSync,
                                    socksPort.toIntOrNull() ?: 10808,
                                    httpPort.toIntOrNull() ?: 10809,
                                    udpgwPort.toIntOrNull() ?: 7300,
                                    httpProto
                                )
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonGreen,
                                contentColor = BgDeepCarbon
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_settings_button")
                        ) {
                            Text("Save Settings", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
    }
}
