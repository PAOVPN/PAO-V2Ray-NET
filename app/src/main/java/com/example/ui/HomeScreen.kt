package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.SecurityGuard
import com.example.model.LockOptions
import com.example.model.SecurityType
import com.example.model.ServerProfile
import com.example.model.TransportType
import com.example.model.V2RayProtocol
import com.example.model.VpnState
import com.example.ui.components.AppToolsSheet
import com.example.ui.components.CountryFlagBadge
import com.example.ui.components.ImportConfigOrFileDialog
import com.example.ui.components.LogDrawer
import com.example.ui.components.PowerButton3D
import com.example.ui.components.ShareExportConfigDialog
import com.example.ui.theme.BgDeepCarbon
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    snackbarHostState: SnackbarHostState,
    showAppToolsOnRequest: Boolean,
    onConsumeOpenImportRequest: () -> Unit,
    securityAlertSniffers: List<SecurityGuard.SnifferEntry>?,
    onDismissSecurityAlert: () -> Unit,
    onPowerClick: () -> Unit,
    onSelectServer: (String) -> Unit,
    onDeleteServer: (String) -> Unit,
    onSelectPayload: (String) -> Unit,
    onImportConfigs: (String, String) -> Unit,
    onAddManualServer: (
        String, String, V2RayProtocol, String, Int, String, String,
        SecurityType, TransportType, String, String, String, String, String, Boolean,
        String, String, String, String, String, String
    ) -> Unit,
    onAddCustomPayload: (
        String, String, Int?, TransportType?, SecurityType?, String, String, String, String
    ) -> Unit,
    onExportLockedConfig: (ServerProfile, String, LockOptions) -> String,
    onExportConfigString: (ServerProfile, Boolean) -> String,
    onLockInPlace: (ServerProfile, LockOptions) -> Unit,
    onSaveSettings: (String, String, String, String, Boolean, Boolean, Int, Int, Int, String) -> Unit,
    onSyncNow: (String?) -> Unit,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    var showOverflowMenu by remember { mutableStateOf(false) }
    var isServerDropdownExpanded by remember { mutableStateOf(false) }
    var shareTargetServer by remember { mutableStateOf<ServerProfile?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showAppToolsSheet by remember { mutableStateOf(false) }
    var appToolsInitialTab by remember { mutableIntStateOf(0) }
    var isLogExpanded by remember { mutableStateOf(false) }
    var showTelegramDialog by remember { mutableStateOf(false) }

    if (showAppToolsOnRequest) {
        showImportDialog = true
        onConsumeOpenImportRequest()
    }

    val ambientGlow by animateColorAsState(
        targetValue = when (uiState.vpnState) {
            VpnState.DISCONNECTED -> CrimsonRed.copy(alpha = 0.08f)
            VpnState.CONNECTING -> CyanAccent.copy(alpha = 0.12f)
            VpnState.CONNECTED -> NeonGreen.copy(alpha = 0.14f)
        },
        animationSpec = tween(500),
        label = "ambient_bg_glow"
    )

    Scaffold(
        containerColor = BgObsidian,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LogDrawer(
                    vpnState = uiState.vpnState,
                    logs = uiState.logs,
                    isExpanded = isLogExpanded,
                    onToggleExpand = { isLogExpanded = it },
                    onClearLogs = onClearLogs,
                    onCopyLogs = {
                        val all = uiState.logs.joinToString("\n") { "[${it.timestamp}] ${it.message}" }
                        clipboard.setText(AnnotatedString(all))
                    }
                )

                PaoBottomNavBar(
                    isSyncing = uiState.isSyncing,
                    onAppClick = {
                        appToolsInitialTab = 0
                        showAppToolsSheet = true
                    },
                    onMessengerClick = {
                        val rawUrl = uiState.settings.telegramUrl.trim()
                        val targetUrl = if (rawUrl.isBlank() || rawUrl == "https://t.me/") {
                            "https://t.me/HiInternets"
                        } else {
                            rawUrl
                        }
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }.onFailure {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("No browser or Telegram app found to open $targetUrl")
                            }
                        }
                    },
                    onUpdateClick = {
                        onSyncNow(null)
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BgObsidian)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(ambientGlow, Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.56f),
                            radius = size.maxDimension * 0.52f
                        ),
                        radius = size.maxDimension * 0.52f,
                        center = Offset(size.width * 0.5f, size.height * 0.56f)
                    )
                }
                .padding(innerPadding)
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. TOP HEADER BAR
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            NeonGreen.copy(alpha = 0.24f),
                                            CyanAccent.copy(alpha = 0.24f)
                                        )
                                    )
                                )
                                .border(1.dp, NeonGreen.copy(alpha = 0.5f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "PAO V2Ray NET Emblem",
                                tint = NeonGreen,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "PAO V2Ray NET",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "NO ADS",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = BgDeepCarbon,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CyanAccent)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "Xray & SSH Payload Core • Encrypted Tunnel",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("header_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                                tint = TextPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            containerColor = SurfaceElevated
                        ) {
                            DropdownMenuItem(
                                text = { Text("Import Config / File (.pao / Link)", color = TextPrimary) },
                                onClick = {
                                    showOverflowMenu = false
                                    showImportDialog = true
                                },
                                modifier = Modifier.testTag("menu_import_config_file")
                            )
                            DropdownMenuItem(
                                text = { Text("Add / Import Server", color = TextPrimary) },
                                onClick = {
                                    showOverflowMenu = false
                                    appToolsInitialTab = 1
                                    showAppToolsSheet = true
                                },
                                modifier = Modifier.testTag("menu_add_ssh_v2ray")
                            )
                            DropdownMenuItem(
                                text = { Text("Local Ports & Payload Settings", color = TextPrimary) },
                                onClick = {
                                    showOverflowMenu = false
                                    appToolsInitialTab = 3
                                    showAppToolsSheet = true
                                },
                                modifier = Modifier.testTag("menu_local_port_settings")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 2. CONFIG VERSION & MARQUEE NOTICE BANNER
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceDark)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "v${uiState.settings.configVersion}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = BgDeepCarbon,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(NeonGreen)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                            .testTag("config_version_badge")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Campaign,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = uiState.settings.marqueeNotice,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .basicMarquee(iterations = Int.MAX_VALUE)
                            .testTag("marquee_notice_text")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3. DATA DOWNLOAD / UPLOAD STATS BAR
                StatsTelemetryBar(
                    downloadBytes = uiState.stats.downloadBytes,
                    uploadBytes = uiState.stats.uploadBytes,
                    downloadSpeedBps = uiState.stats.downloadSpeedBps,
                    uploadSpeedBps = uiState.stats.uploadSpeedBps,
                    vpnState = uiState.vpnState,
                    activeServer = uiState.selectedServer
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 4. SINGLE SERVER NODE DROPDOWN BOX + INLINE EXPANDABLE FILE LIST
                ServerNodeDropdownSection(
                    servers = uiState.servers,
                    selectedServer = uiState.selectedServer,
                    isExpanded = isServerDropdownExpanded,
                    onToggleExpand = { isServerDropdownExpanded = !isServerDropdownExpanded },
                    onSelectServer = { id ->
                        onSelectServer(id)
                        isServerDropdownExpanded = false
                    },
                    onShareServer = { server -> shareTargetServer = server },
                    onCopyServer = { server ->
                        val configStr = onExportConfigString(server, server.isLocked)
                        clipboard.setText(AnnotatedString(configStr))
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Copied config for ${server.name}")
                        }
                    },
                    onDeleteServer = onDeleteServer,
                    onTriggerUpdate = { onSyncNow(null) },
                    onOpenImport = { showImportDialog = true }
                )

                Spacer(modifier = Modifier.height(22.dp))

                // 5. BIG 3D POWER BUTTON
                PowerButton3D(
                    vpnState = uiState.vpnState,
                    durationText = formatDuration(uiState.stats.connectedDurationSec),
                    latencyMs = uiState.stats.latencyMs,
                    onClick = onPowerClick
                )

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    shareTargetServer?.let { serverToShare ->
        ShareExportConfigDialog(
            server = serverToShare,
            onGenerateConfig = onExportConfigString,
            onCopyConfig = { text ->
                clipboard.setText(AnnotatedString(text))
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Config copied to clipboard")
                }
            },
            onShareConfig = { text ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share PAO V2Ray Config"))
            },
            onExportFileComplete = { message ->
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            },
            onDismiss = { shareTargetServer = null }
        )
    }

    if (showImportDialog) {
        ImportConfigOrFileDialog(
            onImportRaw = onImportConfigs,
            onShowMessage = { msg ->
                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showImportDialog = false }
        )
    }

    if (showAppToolsSheet) {
        AppToolsSheet(
            initialTab = appToolsInitialTab,
            settings = uiState.settings,
            selectedServer = uiState.selectedServer,
            coreSummary = uiState.coreSummary,
            onImportConfigs = onImportConfigs,
            onAddManualServer = onAddManualServer,
            onExportLockedConfig = onExportLockedConfig,
            onLockInPlace = onLockInPlace,
            onShareText = { text ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share PAO V2Ray Config"))
            },
            onSaveSettings = onSaveSettings,
            onSyncNow = { url -> onSyncNow(url) },
            onDismiss = { showAppToolsSheet = false }
        )
    }

    if (!securityAlertSniffers.isNullOrEmpty()) {
        AlertDialog(
            onDismissRequest = onDismissSecurityAlert,
            containerColor = SurfaceDark,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = "Security Alert",
                    tint = CrimsonRed,
                    modifier = Modifier.size(34.dp)
                )
            },
            title = {
                Text(
                    text = "Security Alert • Connection Blocked",
                    color = CrimsonRed,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.testTag("security_alert_title")
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Packet Capture / Sniffer App များ ဖုန်းထဲတွင် တွေ့ရှိရသောကြောင့် Config လုံခြုံရေးအတွက် VPN ချိတ်ဆက်ခွင့်ကို ပိတ်ပင်ထားပါသည်။ ဆက်လက်အသုံးပြုရန် အောက်ပါ App များကို ဖျက်ပေးပါ-",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    securityAlertSniffers.forEach { sniffer ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(BgDeepCarbon)
                                .border(1.dp, CrimsonRed.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = CrimsonRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = sniffer.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = sniffer.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismissSecurityAlert,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = TextPrimary),
                    modifier = Modifier.testTag("security_alert_ok_button")
                ) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showTelegramDialog) {
        var tgInput by remember(uiState.settings.telegramUrl) { mutableStateOf(uiState.settings.telegramUrl) }
        AlertDialog(
            onDismissRequest = { showTelegramDialog = false },
            containerColor = SurfaceDark,
            title = { Text("Telegram Channel Link", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your Telegram Channel or Support URL to open from Messenger:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = tgInput,
                        onValueChange = { tgInput = it },
                        label = { Text("Telegram URL") },
                        placeholder = { Text("https://t.me/your_channel") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveSettings(
                            uiState.settings.githubSyncUrl,
                            tgInput,
                            uiState.settings.marqueeNotice,
                            uiState.settings.configVersion,
                            uiState.settings.allowVlessInsecure,
                            uiState.settings.autoSyncOnLaunch,
                            uiState.settings.localSocksPort,
                            uiState.settings.localHttpPort,
                            uiState.settings.udpgwPort,
                            uiState.settings.httpProtocolVersion
                        )
                        showTelegramDialog = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tgInput.trim())))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = BgDeepCarbon)
                ) {
                    Text("Save & Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTelegramDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ServerNodeDropdownSection(
    servers: List<ServerProfile>,
    selectedServer: ServerProfile?,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectServer: (String) -> Unit,
    onShareServer: (ServerProfile) -> Unit,
    onCopyServer: (ServerProfile) -> Unit,
    onDeleteServer: (String) -> Unit,
    onTriggerUpdate: () -> Unit,
    onOpenImport: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Single SERVER NODE Box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceDark)
                .border(
                    width = 1.2.dp,
                    color = if (isExpanded) NeonGreen else BorderSubtle,
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("server_dropdown_card"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CountryFlagBadge(
                countryCode = selectedServer?.countryCode ?: "GL",
                size = 42.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SERVER NODE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = CyanAccent
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selectedServer?.name ?: "Tap to Select or Update Servers",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (selectedServer?.isLocked == true) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Protected Config",
                            tint = CyanAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = if (selectedServer != null) {
                        if (selectedServer.isLocked) {
                            buildString {
                                if (selectedServer.networkLabel.isNotBlank()) {
                                    append("${selectedServer.networkLabel} • ")
                                }
                                append("Protected Config")
                            }
                        } else {
                            selectedServer.networkLabel.ifBlank {
                                "${selectedServer.protocol.label} • Encrypted Node"
                            }
                        }
                    } else {
                        "${servers.size} server(s) • Tap Update below or Import (.pao / Link)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (isExpanded) "Collapse server list" else "Expand server list",
                tint = NeonGreen
            )
        }

        // Expandable Server File List directly below SERVER NODE box
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                if (servers.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No Server Nodes Loaded",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Sync latest servers via Update or import a .pao file / link.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onOpenImport,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Import .pao / Link")
                            }
                            Button(
                                onClick = onTriggerUpdate,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonGreen,
                                    contentColor = BgDeepCarbon
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Update Now", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 270.dp)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(servers, key = { it.id }) { server ->
                            val isSelected = server.id == selectedServer?.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) SurfaceElevated else BgDeepCarbon)
                                    .border(
                                        width = if (isSelected) 1.4.dp else 1.dp,
                                        color = if (isSelected) NeonGreen else BorderSubtle,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectServer(server.id) }
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                    .testTag("server_list_item_${server.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CountryFlagBadge(countryCode = server.countryCode, size = 34.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = server.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "Selected server",
                                                tint = NeonGreen,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }

                                    if (server.isLocked) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = "Protected Config",
                                                tint = CyanAccent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (server.networkLabel.isNotBlank()) {
                                                    "${server.networkLabel} • Protected Config"
                                                } else {
                                                    "Protected Config"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CyanAccent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = server.networkLabel.ifBlank {
                                                "${server.protocol.label} • Encrypted Node"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // Action Icons: Share | Copy | Delete
                                IconButton(
                                    onClick = { onShareServer(server) },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("share_server_${server.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share or export config",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onCopyServer(server) },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("copy_server_${server.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy config",
                                        tint = NeonGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteServer(server.id) },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("delete_server_${server.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete server",
                                        tint = CrimsonRed.copy(alpha = 0.9f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsTelemetryBar(
    downloadBytes: Long,
    uploadBytes: Long,
    downloadSpeedBps: Long,
    uploadSpeedBps: Long,
    vpnState: VpnState,
    activeServer: ServerProfile?
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceDark,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Download
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(NeonGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "Download traffic",
                        tint = NeonGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = formatBytes(downloadBytes),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "${formatBytes(downloadSpeedBps)}/s",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonGreen
                    )
                }
            }

            // Upload
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(CyanAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "Upload traffic",
                        tint = CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = formatBytes(uploadBytes),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "${formatBytes(uploadSpeedBps)}/s",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanAccent
                    )
                }
            }

            // Status / Protocol chip (Privacy-masked: never shows port or IP)
            val badgeText = when (vpnState) {
                VpnState.CONNECTED -> "CONNECTED"
                VpnState.CONNECTING -> "CONNECTING"
                VpnState.DISCONNECTED -> activeServer?.protocol?.label ?: "READY"
            }
            val badgeColor = when (vpnState) {
                VpnState.CONNECTED -> NeonGreen
                VpnState.CONNECTING -> CyanAccent
                VpnState.DISCONNECTED -> CyanAccent
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = badgeColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(BgDeepCarbon)
                    .border(1.dp, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun PaoBottomNavBar(
    isSyncing: Boolean,
    onAppClick: () -> Unit,
    onMessengerClick: () -> Unit,
    onUpdateClick: () -> Unit
) {
    Surface(
        color = BgDeepCarbon,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(width = 1.dp, color = BorderSubtle)
                .navigationBarsPadding()
                .padding(vertical = 6.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavActionItem(
                icon = Icons.Rounded.Apps,
                label = "App",
                accentColor = NeonGreen,
                onClick = onAppClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_app_button")
            )
            BottomNavActionItem(
                icon = Icons.AutoMirrored.Rounded.Send,
                label = "Telegram",
                accentColor = CyanAccent,
                onClick = onMessengerClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_messenger_button")
            )
            BottomNavActionItem(
                icon = Icons.Rounded.Sync,
                label = if (isSyncing) "Syncing…" else "Update",
                accentColor = NeonGreen,
                isLoading = isSyncing,
                onClick = onUpdateClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_update_button")
            )
        }
    }
}

@Composable
private fun BottomNavActionItem(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    isLoading: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = accentColor,
                strokeWidth = 2.dp,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = TextPrimary
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format("%.2f GB", gb)
}

private fun formatDuration(totalSec: Long): String {
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hrs > 0) {
        String.format("%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}
