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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
        allowInsecure: Boolean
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
        autoSyncOnLaunch: Boolean
    ) -> Unit,
    onSyncNow: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val clipboard = LocalClipboardManager.current
    var showSchemaDialog by remember { mutableStateOf(false) }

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

            val tabs = listOf("Import URI", "Manual Server", "AES Lock", "Sync & Core")
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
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
                    .heightIn(max = 460.dp)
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
                            text = "Paste VLESS, VMess, Shadowsocks (ss://), Base64 subscription, or AES-Locked (paovpn://v1:...) config:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        OutlinedTextField(
                            value = uriText,
                            onValueChange = { uriText = it },
                            label = { Text("Config URI / Subscription") },
                            placeholder = { Text("vless://... | vmess://... | ss://... | paovpn://v1:...") },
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
                        // MANUAL SERVER BUILDER
                        var name by remember { mutableStateOf("") }
                        var country by remember { mutableStateOf("SG") }
                        var protocol by remember { mutableStateOf(V2RayProtocol.VLESS) }
                        var address by remember { mutableStateOf("") }
                        var port by remember { mutableStateOf("80") }
                        var uuid by remember { mutableStateOf("") }
                        var ssMethod by remember { mutableStateOf("aes-256-gcm") }
                        var security by remember { mutableStateOf(SecurityType.NONE) }
                        var transport by remember { mutableStateOf(TransportType.WS) }
                        var hostHeader by remember { mutableStateOf("") }
                        var sni by remember { mutableStateOf("") }
                        var path by remember { mutableStateOf("/") }
                        var serviceName by remember { mutableStateOf("") }
                        var httpHeader by remember { mutableStateOf(false) }
                        var allowInsecure by remember { mutableStateOf(true) }

                        Text("Protocol", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            V2RayProtocol.entries.forEach { proto ->
                                FilterChip(
                                    selected = protocol == proto,
                                    onClick = { protocol = proto },
                                    label = { Text(proto.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonGreen.copy(alpha = 0.2f),
                                        selectedLabelColor = NeonGreen
                                    )
                                )
                            }
                        }

                        Text("Quick Port Preset (Non-TLS & TLS)", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("80", "8080", "8880", "443", "8443", "2083").forEach { p ->
                                FilterChip(
                                    selected = port == p,
                                    onClick = {
                                        port = p
                                        security = if (p in setOf("443", "8443", "2083")) {
                                            SecurityType.TLS
                                        } else {
                                            SecurityType.NONE
                                        }
                                    },
                                    label = { Text(p) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = address,
                                onValueChange = { address = it },
                                label = { Text("Server IP / Domain") },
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
                            value = uuid,
                            onValueChange = { uuid = it },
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
                                label = { Text("Cipher Method (e.g. aes-256-gcm, chacha20-ietf-poly1305)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Text("Transport & Security", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TransportType.entries.forEach { tr ->
                                FilterChip(
                                    selected = transport == tr,
                                    onClick = { transport = tr },
                                    label = { Text(tr.label) }
                                )
                            }
                            FilterChip(
                                selected = security == SecurityType.NONE,
                                onClick = { security = SecurityType.NONE },
                                label = { Text("Plain (No TLS)") }
                            )
                            FilterChip(
                                selected = security == SecurityType.TLS,
                                onClick = { security = SecurityType.TLS },
                                label = { Text("TLS") }
                            )
                            FilterChip(
                                selected = httpHeader,
                                onClick = { httpHeader = !httpHeader },
                                label = { Text("HTTP Header") }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = hostHeader,
                                onValueChange = { hostHeader = it },
                                label = { Text("Host Header") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = sni,
                                onValueChange = { sni = it },
                                label = { Text("SNI") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = if (transport == TransportType.GRPC) serviceName else path,
                            onValueChange = {
                                if (transport == TransportType.GRPC) serviceName = it else path = it
                            },
                            label = {
                                Text(if (transport == TransportType.GRPC) "gRPC serviceName" else "WebSocket / HTTP Path")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Allow Insecure / Plain VLESS (XRAY_VLESS_ALLOW_INSECURE=1)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = allowInsecure,
                                onCheckedChange = { allowInsecure = it }
                            )
                        }

                        Button(
                            onClick = {
                                onAddManualServer(
                                    name,
                                    country,
                                    protocol,
                                    address,
                                    port.toIntOrNull() ?: 80,
                                    uuid,
                                    ssMethod,
                                    security,
                                    transport,
                                    hostHeader,
                                    sni,
                                    path,
                                    serviceName,
                                    if (httpHeader) "http" else "none",
                                    allowInsecure
                                )
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonGreen,
                                contentColor = BgDeepCarbon
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_manual_server_button")
                        ) {
                            Text("Save Server Profile", fontWeight = FontWeight.Bold)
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
                                            "Locked • IP/UUID/Host hidden in UI & Logs"
                                        } else {
                                            "Unlocked • Ready to encrypt for sharing"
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
                        // ONLINE SYNC & XRAY CORE SETTINGS
                        var githubUrl by remember(settings.githubSyncUrl) { mutableStateOf(settings.githubSyncUrl) }
                        var telegramUrl by remember(settings.telegramUrl) { mutableStateOf(settings.telegramUrl) }
                        var marqueeNotice by remember(settings.marqueeNotice) { mutableStateOf(settings.marqueeNotice) }
                        var configVer by remember(settings.configVersion) { mutableStateOf(settings.configVersion) }
                        var allowInsecure by remember(settings.allowVlessInsecure) { mutableStateOf(settings.allowVlessInsecure) }
                        var autoSync by remember(settings.autoSyncOnLaunch) { mutableStateOf(settings.autoSyncOnLaunch) }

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

                        OutlinedTextField(
                            value = githubUrl,
                            onValueChange = { githubUrl = it },
                            label = { Text("GitHub Raw JSON / Subscription URL") },
                            placeholder = { Text("https://raw.githubusercontent.com/user/repo/main/servers.json") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_sync_url_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showSchemaDialog = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("JSON Format")
                            }
                            Button(
                                onClick = {
                                    onSaveSettings(githubUrl, telegramUrl, marqueeNotice, configVer, allowInsecure, autoSync)
                                    onSyncNow(githubUrl)
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanAccent,
                                    contentColor = BgDeepCarbon
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sync_now_settings_button")
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Sync Now", fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedTextField(
                            value = telegramUrl,
                            onValueChange = { telegramUrl = it },
                            label = { Text("Telegram Channel URL (Messenger Tab)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = configVer,
                                onValueChange = { configVer = it },
                                label = { Text("Config Ver") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = marqueeNotice,
                                onValueChange = { marqueeNotice = it },
                                label = { Text("Marquee Banner Text") },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("XRAY_VLESS_ALLOW_INSECURE=1", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("Required for plain VLESS on ports 80, 8080, 8880", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(checked = allowInsecure, onCheckedChange = { allowInsecure = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Auto-Sync GitHub JSON on Launch", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            Switch(checked = autoSync, onCheckedChange = { autoSync = it })
                        }

                        Button(
                            onClick = {
                                onSaveSettings(githubUrl, telegramUrl, marqueeNotice, configVer, allowInsecure, autoSync)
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

    if (showSchemaDialog) {
        AlertDialog(
            onDismissRequest = { showSchemaDialog = false },
            containerColor = SurfaceDark,
            title = { Text("GitHub Raw JSON Schema", color = TextPrimary) },
            text = {
                Text(
                    text = VpnRepository.SAMPLE_GITHUB_JSON_SCHEMA,
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonGreen,
                    modifier = Modifier
                        .background(BgDeepCarbon, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(VpnRepository.SAMPLE_GITHUB_JSON_SCHEMA))
                        showSchemaDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = BgDeepCarbon)
                ) {
                    Text("Copy Schema")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSchemaDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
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
