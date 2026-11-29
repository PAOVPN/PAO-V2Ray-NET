package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.SecurityGuard
import com.example.ui.HomeScreen
import com.example.ui.MainViewModel
import com.example.ui.UiEvent
import com.example.ui.theme.PaoV2RayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PaoV2RayTheme {
                val viewModel: MainViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val snackbarHostState = remember { SnackbarHostState() }
                var openImportOnRequest by remember { mutableStateOf(false) }
                var securityAlertSniffers by remember { mutableStateOf<List<SecurityGuard.SnifferEntry>?>(null) }

                val vpnPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        viewModel.startVpnService(context)
                    }
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { _ ->
                    // Proceed with VPN connection regardless; notification shows if granted
                    viewModel.onPowerButtonClicked(context)
                }

                LaunchedEffect(viewModel) {
                    viewModel.events.collect { event ->
                        when (event) {
                            is UiEvent.ShowMessage -> {
                                snackbarHostState.showSnackbar(event.message)
                            }
                            is UiEvent.RequestVpnPermission -> {
                                vpnPermissionLauncher.launch(event.intent)
                            }
                            is UiEvent.ShowSecurityAlert -> {
                                securityAlertSniffers = event.sniffers
                            }
                            UiEvent.OpenImportSheet -> {
                                openImportOnRequest = true
                            }
                        }
                    }
                }

                HomeScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    showAppToolsOnRequest = openImportOnRequest,
                    onConsumeOpenImportRequest = { openImportOnRequest = false },
                    securityAlertSniffers = securityAlertSniffers,
                    onDismissSecurityAlert = { securityAlertSniffers = null },
                    onPowerClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.onPowerButtonClicked(context)
                        }
                    },
                    onSelectServer = viewModel::selectServer,
                    onDeleteServer = viewModel::deleteServer,
                    onSelectPayload = viewModel::selectPayload,
                    onImportConfigs = viewModel::importConfigs,
                    onAddManualServer = viewModel::addManualServer,
                    onAddCustomPayload = viewModel::addCustomPayload,
                    onExportLockedConfig = viewModel::exportLockedConfig,
                    onExportConfigString = viewModel::exportConfigString,
                    onLockInPlace = viewModel::lockServerInPlace,
                    onSaveSettings = viewModel::saveSettings,
                    onSyncNow = { url -> viewModel.syncFromGitHubUrl(url) },
                    onClearLogs = viewModel::clearLogs
                )
            }
        }
    }
}
