package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.PayloadEngine
import com.example.model.AppSettings
import com.example.model.LockOptions
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import com.example.ui.theme.BgDeepCarbon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonRed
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        contentColor = TextPrimary
    ) {
        if (initialTab == 3) {
            CoreAndPortsSettingsContent(
                settings = settings,
                coreSummary = coreSummary,
                onSaveSettings = onSaveSettings,
                onDismiss = onDismiss
            )
        } else {
            AddOrImportServerContent(
                initialSegment = if (initialTab == 1) 1 else 0,
                onImportConfigs = onImportConfigs,
                onAddManualServer = onAddManualServer,
                onDismiss = onDismiss
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddOrImportServerContent(
    initialSegment: Int,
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
    onDismiss: () -> Unit
) {
    var selectedSegment by remember(initialSegment) { mutableIntStateOf(initialSegment) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        // 1. Header
        Text(
            text = "Add / Import Server",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))

        // 2. Single 2-Button Equal-Width Segmented Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BgDeepCarbon)
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Link / File (V2Ray)", "SSH Tunnel").forEachIndexed { idx, label ->
                val isSelected = selectedSegment == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) NeonGreen else Color.Transparent)
                        .clickable { selectedSegment = idx }
                        .testTag(if (idx == 0) "segment_v2ray_link" else "segment_ssh_tunnel"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) BgDeepCarbon else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedSegment == 0) {
                V2RayLinkAndManualSection(
                    onImportConfigs = onImportConfigs,
                    onAddManualServer = onAddManualServer,
                    onDismiss = onDismiss
                )
            } else {
                SshTunnelFormSection(
                    onAddManualServer = onAddManualServer,
                    onDismiss = onDismiss
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun V2RayLinkAndManualSection(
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
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var uriText by remember { mutableStateOf("") }
    var unlockPass by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    val openConfigFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }.orEmpty()
                if (content.isNotBlank()) {
                    onImportConfigs(content, unlockPass)
                    onDismiss()
                } else {
                    importError = "Selected file is empty."
                }
            }.onFailure { err ->
                importError = "Unable to read file: ${err.message}"
            }
        }
    }

    // Paste Link or Import File Card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceElevated, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Paste V2Ray Link or Import File",
            style = MaterialTheme.typography.labelLarge,
            color = CyanAccent
        )

        OutlinedButton(
            onClick = { openConfigFileLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("v2ray_choose_file_button")
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Choose .pao / Config File", color = CyanAccent)
        }

        OutlinedTextField(
            value = uriText,
            onValueChange = {
                uriText = it
                importError = null
            },
            label = { Text("V2Ray Link (vless://, vmess://, ss://, paovpn://)") },
            placeholder = { Text("Paste vless://, vmess://, ss:// or paovpn://v1:...") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("import_uri_input")
        )

        OutlinedTextField(
            value = unlockPass,
            onValueChange = { unlockPass = it },
            label = { Text("AES Passphrase (Optional)") },
            placeholder = { Text("Blank = default app key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        importError?.let { msg ->
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = CrimsonRed)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    clipboard.getText()?.text?.let {
                        uriText = it
                        importError = null
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("paste_clipboard_button")
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Paste")
            }
            Button(
                onClick = {
                    if (uriText.isBlank()) {
                        importError = "Paste a V2Ray link or choose a file first."
                    } else {
                        onImportConfigs(uriText, unlockPass)
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonGreen,
                    contentColor = BgDeepCarbon
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("confirm_import_button")
            ) {
                Text("Import Link", fontWeight = FontWeight.Bold)
            }
        }
    }

    // Manual V2Ray Entry Card
    var name by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("SG") }
    var protocol by remember { mutableStateOf(V2RayProtocol.VLESS) }
    var address by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("80") }
    var v2rayCredential by remember { mutableStateOf("") }
    var ssMethod by remember { mutableStateOf("aes-256-gcm") }
    var security by remember { mutableStateOf(SecurityType.NONE) }
    var transport by remember { mutableStateOf(TransportType.WS) }
    var v2rayPath by remember { mutableStateOf("/") }
    var v2raySni by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceElevated, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Manual V2Ray Configuration",
            style = MaterialTheme.typography.labelLarge,
            color = CyanAccent
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(V2RayProtocol.VLESS, V2RayProtocol.VMESS, V2RayProtocol.SHADOWSOCKS).forEach { proto ->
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
                label = { Text("Server Name (Optional)") },
                placeholder = { Text("SG V2Ray") },
                singleLine = true,
                modifier = Modifier.weight(2.2f)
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
                onValueChange = {
                    address = it
                    manualError = null
                },
                label = { Text("Host / IP") },
                singleLine = true,
                modifier = Modifier
                    .weight(2.2f)
                    .testTag("manual_address_input")
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter(Char::isDigit).take(5) },
                label = { Text("Port") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("manual_port_input")
            )
        }

        OutlinedTextField(
            value = v2rayCredential,
            onValueChange = {
                v2rayCredential = it
                manualError = null
            },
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
                label = { Text("Cipher Method") },
                placeholder = { Text("aes-256-gcm") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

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

        manualError?.let { msg ->
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = CrimsonRed)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Cancel", color = TextSecondary)
            }
            Button(
                onClick = {
                    if (address.isBlank() || v2rayCredential.isBlank()) {
                        manualError = "Host / IP and ${if (protocol == V2RayProtocol.SHADOWSOCKS) "Password" else "UUID"} are required."
                        return@Button
                    }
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
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonGreen,
                    contentColor = BgDeepCarbon
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("save_manual_server_button")
            ) {
                Text("Save V2Ray", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SshTunnelFormSection(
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
    onDismiss: () -> Unit
) {
    var serverName by remember { mutableStateOf("") }
    var hostOrIp by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var httpProxy by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceElevated, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Server Name (Optional)
        OutlinedTextField(
            value = serverName,
            onValueChange = { serverName = it },
            label = { Text("Server Name (Optional)") },
            placeholder = { Text("e.g. SG SSH VIP") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ssh_server_name_input")
        )

        // 2. Host / IP (wide) + Port (default 22)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = hostOrIp,
                onValueChange = {
                    hostOrIp = it
                    validationError = null
                },
                label = { Text("Host / IP") },
                placeholder = { Text("ssh.example.com") },
                singleLine = true,
                modifier = Modifier
                    .weight(2.2f)
                    .testTag("manual_address_input")
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter(Char::isDigit).take(5) },
                label = { Text("Port") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("manual_port_input")
            )
        }

        // 3. Quick Port Buttons: 22, 443, 80, 8880, 8080, 2052
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("22", "443", "80", "8880", "8080", "2052").forEach { quickPort ->
                val isSelected = port == quickPort
                FilterChip(
                    selected = isSelected,
                    onClick = { port = quickPort },
                    label = {
                        Text(
                            text = quickPort,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NeonGreen.copy(alpha = 0.22f),
                        selectedLabelColor = NeonGreen
                    ),
                    modifier = Modifier.testTag("quick_port_$quickPort")
                )
            }
        }

        // 4. Username
        OutlinedTextField(
            value = username,
            onValueChange = {
                username = it
                validationError = null
            },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_ssh_username_input")
        )

        // 5. Password with eye Show/Hide toggle
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                validationError = null
            },
            label = { Text("Password") },
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(
                    onClick = { showPassword = !showPassword },
                    modifier = Modifier.testTag("ssh_password_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showPassword) "Hide password" else "Show password",
                        tint = TextSecondary
                    )
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_uuid_input")
        )

        // 6. HTTP Proxy (Optional • IP:Port)
        OutlinedTextField(
            value = httpProxy,
            onValueChange = { httpProxy = it },
            label = { Text("HTTP Proxy (Optional · IP:Port)") },
            placeholder = { Text("e.g. 127.0.0.1:8080") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_remote_proxy_input")
        )

        // 7. Payload (Custom HTTP Header)
        OutlinedTextField(
            value = payload,
            onValueChange = { payload = it },
            label = { Text("Payload (Custom HTTP Header)") },
            placeholder = {
                Text("GET / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf]Connection: Upgrade[crlf][crlf]")
            },
            minLines = 5,
            maxLines = 8,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_custom_payload_input")
        )

        // 8. Payload Tag Buttons: [host_port], [crlf], [split], [WS Sample]
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("[host_port]", "[crlf]", "[split]", "[WS Sample]").forEach { tag ->
                OutlinedButton(
                    onClick = {
                        if (tag == "[WS Sample]") {
                            val wsSample = PayloadEngine.defaultPayloadForMode(
                                isWebSocket = true,
                                isProxy = false
                            )
                            payload = if (payload.isBlank()) wsSample else "$payload[crlf]$wsSample"
                        } else {
                            payload += tag
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("payload_tag_${tag.replace("[", "").replace("]", "").replace(" ", "_").lowercase()}")
                ) {
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanAccent,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        validationError?.let { msg ->
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = CrimsonRed)
        }
    }

    // 9. Bottom-right Cancel & Save SSH buttons
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("cancel_ssh_button")
        ) {
            Text("Cancel", color = TextSecondary)
        }
        Button(
            onClick = {
                val trimmedHost = hostOrIp.trim()
                val trimmedUser = username.trim()
                if (trimmedHost.isBlank() || trimmedUser.isBlank() || password.isBlank()) {
                    validationError = "Host / IP, Username, and Password are required."
                    return@Button
                }
                val parsedPort = port.toIntOrNull() ?: 22
                val trimmedProxy = httpProxy.trim()
                val trimmedPayload = payload.trim()

                val inferredProtocol = when {
                    trimmedProxy.isNotBlank() -> V2RayProtocol.SSH_PROXY
                    trimmedPayload.contains("websocket", ignoreCase = true) ||
                        trimmedPayload.contains("upgrade", ignoreCase = true) -> V2RayProtocol.SSH_WS
                    else -> V2RayProtocol.SSH_DIRECT
                }
                val isTlsPort = parsedPort in setOf(443, 8443, 2053, 2083, 2087, 2096)
                val inferredSecurity = if (isTlsPort) SecurityType.TLS else SecurityType.NONE
                val inferredTransport = if (inferredProtocol == V2RayProtocol.SSH_WS) TransportType.WS else TransportType.TCP

                onAddManualServer(
                    serverName.trim(),
                    "SG",
                    inferredProtocol,
                    trimmedHost,
                    parsedPort,
                    password,
                    "aes-256-gcm",
                    inferredSecurity,
                    inferredTransport,
                    "",
                    "",
                    "/",
                    "",
                    "none",
                    true,
                    trimmedUser,
                    trimmedProxy,
                    trimmedPayload
                )
                onDismiss()
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = NeonGreen,
                contentColor = BgDeepCarbon
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("save_ssh_button")
        ) {
            Text("Save SSH", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CoreAndPortsSettingsContent(
    settings: AppSettings,
    coreSummary: String,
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
    onDismiss: () -> Unit
) {
    var telegramUrl by remember(settings.telegramUrl) { mutableStateOf(settings.telegramUrl) }
    var allowInsecure by remember(settings.allowVlessInsecure) { mutableStateOf(settings.allowVlessInsecure) }
    var autoSync by remember(settings.autoSyncOnLaunch) { mutableStateOf(settings.autoSyncOnLaunch) }
    var socksPort by remember(settings.localSocksPort) { mutableStateOf(settings.localSocksPort.toString()) }
    var httpPort by remember(settings.localHttpPort) { mutableStateOf(settings.localHttpPort.toString()) }
    var udpgwPort by remember(settings.udpgwPort) { mutableStateOf(settings.udpgwPort.toString()) }
    var httpProto by remember(settings.httpProtocolVersion) { mutableStateOf(settings.httpProtocolVersion) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Local Ports & Payload Settings",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_socks_port_input")
            )
            OutlinedTextField(
                value = httpPort,
                onValueChange = { httpPort = it.filter(Char::isDigit).take(5) },
                label = { Text("HTTP Port") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_http_port_input")
            )
            OutlinedTextField(
                value = udpgwPort,
                onValueChange = { udpgwPort = it.filter(Char::isDigit).take(5) },
                label = { Text("UDPGW Port") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Cancel", color = TextSecondary)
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
                    .height(48.dp)
                    .testTag("save_settings_button")
            ) {
                Text("Save Settings", fontWeight = FontWeight.Bold)
            }
        }
    }
}
