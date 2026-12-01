package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ServerProfile
import com.example.ui.theme.BgDeepCarbon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ShareExportConfigDialog(
    server: ServerProfile,
    onGenerateConfig: (ServerProfile, Boolean) -> String,
    onCopyConfig: (String) -> Unit,
    onShareConfig: (String) -> Unit,
    onExportFileComplete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var lockChecked by remember(server.id) { mutableStateOf(server.isLocked) }
    val generatedConfig = remember(server.id, lockChecked) {
        onGenerateConfig(server, lockChecked)
    }

    val safeFileName = remember(server.name) {
        val cleaned = server.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_')
        (if (cleaned.isBlank()) "pao_config" else cleaned) + ".pao"
    }

    val createPaoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(generatedConfig.toByteArray(Charsets.UTF_8))
                }
                onExportFileComplete("Saved $safeFileName")
                onDismiss()
            }.onFailure {
                onExportFileComplete("Export failed: ${it.message}")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = {
            Text(
                text = "Share / Export Config",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CountryFlagBadge(countryCode = server.countryCode, size = 34.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = server.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (server.isLocked || lockChecked) {
                                "Protected Config (AES paovpn://)"
                            } else {
                                "${server.protocol.label} • Encrypted Node"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (server.isLocked || lockChecked) CyanAccent else TextSecondary
                        )
                    }
                    if (server.isLocked || lockChecked) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Locked",
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Lock Config Checkbox
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgDeepCarbon)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .clickable(enabled = !server.isLocked) { lockChecked = !lockChecked }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("lock_config_checkbox_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = lockChecked || server.isLocked,
                        onCheckedChange = { checked ->
                            if (!server.isLocked) lockChecked = checked
                        },
                        enabled = !server.isLocked,
                        colors = CheckboxDefaults.colors(
                            checkedColor = NeonGreen,
                            checkmarkColor = BgDeepCarbon
                        ),
                        modifier = Modifier.testTag("lock_config_checkbox")
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = "Lock Config (ဖိုင်လော့ခ်ချမည်)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary
                        )
                        Text(
                            text = if (server.isLocked) {
                                "Already locked • Exports as AES paovpn:// only"
                            } else {
                                "AES-256 encrypt & export as paovpn:// format"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }

                // Preview box
                Text(
                    text = generatedConfig.take(120) + if (generatedConfig.length > 120) "…" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonGreen,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgDeepCarbon)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                )

                // 3 Bottom Action Buttons: Copy | Share | Export File (.pao)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onCopyConfig(generatedConfig)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_dialog_copy_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            onShareConfig(generatedConfig)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanAccent,
                            contentColor = BgDeepCarbon
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_dialog_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = { createPaoLauncher.launch(safeFileName) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonGreen,
                        contentColor = BgDeepCarbon
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_dialog_file_button")
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export File (.pao)", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ImportConfigOrFileDialog(
    onImportRaw: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var rawInput by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }

    val openPaoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }.orEmpty()
                if (content.isNotBlank()) {
                    onImportRaw(content, passphrase)
                    onDismiss()
                } else {
                    onShowMessage("Selected file is empty.")
                }
            }.onFailure { err ->
                onShowMessage("Could not read file: ${err.message}")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = {
            Text(
                text = "Import Config / File (.pao / Link)",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { openPaoLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("choose_pao_file_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import Config File (.pao / .vip / .txt)", color = CyanAccent)
                }

                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    label = { Text("Paste Link or paolock://") },
                    placeholder = { Text("vless:// | vmess:// | ss:// | paolock:// | paovpn://v1:...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_dialog_link_input")
                )

                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Passphrase (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboard.getText()?.text?.let { rawInput = it }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_dialog_paste_button")
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Paste")
                    }
                    Button(
                        onClick = {
                            onImportRaw(rawInput, passphrase)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonGreen,
                            contentColor = BgDeepCarbon
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_dialog_confirm_button")
                    ) {
                        Text("Import", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
