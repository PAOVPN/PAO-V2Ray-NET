package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.LogEntry
import com.example.model.LogLevel
import com.example.model.VpnState
import com.example.ui.theme.AmberPulse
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

@Composable
fun LogDrawer(
    vpnState: VpnState,
    logs: List<LogEntry>,
    isExpanded: Boolean,
    onToggleExpand: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onCopyLogs: () -> Unit,
    onInspectXrayJson: () -> Unit,
    modifier: Modifier = Modifier
) {
    val drawerHeight by animateDpAsState(
        targetValue = if (isExpanded) 270.dp else 54.dp,
        animationSpec = spring(dampingRatio = 0.85f),
        label = "log_drawer_height"
    )

    val statusDotColor by animateColorAsState(
        targetValue = when (vpnState) {
            VpnState.DISCONNECTED -> CrimsonRed
            VpnState.CONNECTING -> CyanAccent
            VpnState.CONNECTED -> NeonGreen
        },
        label = "log_status_dot"
    )

    val listState = rememberLazyListState()
    LaunchedEffect(logs.size, isExpanded) {
        if (isExpanded && logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(drawerHeight)
            .pointerInput(isExpanded) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -18f && !isExpanded) {
                        onToggleExpand(true)
                    } else if (dragAmount > 18f && isExpanded) {
                        onToggleExpand(false)
                    }
                }
            },
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = SurfaceDark,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = BorderSubtle,
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                )
        ) {
            // Handle & Header row (always visible)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clickable { onToggleExpand(!isExpanded) }
                    .padding(horizontal = 16.dp)
                    .testTag("log_drawer_toggle"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = when (vpnState) {
                                VpnState.DISCONNECTED -> "Disconnected"
                                VpnState.CONNECTING -> "Connecting…"
                                VpnState.CONNECTED -> "Connected"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = statusDotColor
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "• Connection Log (${logs.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    val latest = logs.lastOrNull()?.message ?: "Swipe up or tap to inspect Xray Core logs"
                    Text(
                        text = latest,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "Collapse log drawer" else "Expand log drawer",
                    tint = CyanAccent
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp)
                ) {
                    // Action bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceElevated, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = onInspectXrayJson,
                            modifier = Modifier.testTag("inspect_xray_json_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Xray JSON",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanAccent
                            )
                        }
                        Row {
                            IconButton(
                                onClick = onCopyLogs,
                                modifier = Modifier.testTag("copy_logs_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy logs",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onClearLogs,
                                modifier = Modifier.testTag("clear_logs_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear logs",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Terminal log output
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgDeepCarbon)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(8.dp)
                    ) {
                        if (logs.isEmpty()) {
                            Text(
                                text = "No logs yet. Tap the Power button to start Xray tunnel.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(logs, key = { it.id }) { entry ->
                                    val msgColor: Color = when (entry.level) {
                                        LogLevel.INFO -> TextPrimary
                                        LogLevel.SUCCESS -> NeonGreen
                                        LogLevel.WARN -> AmberPulse
                                        LogLevel.ERROR -> CrimsonRed
                                    }
                                    Text(
                                        text = "[${entry.timestamp}] ${entry.message}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = msgColor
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
