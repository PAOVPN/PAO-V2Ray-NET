package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.VpnState
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.TextSecondary

@Composable
fun PowerButton3D(
    vpnState: VpnState,
    durationText: String,
    latencyMs: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "power_press_scale"
    )

    val glowColor by animateColorAsState(
        targetValue = when (vpnState) {
            VpnState.DISCONNECTED -> CrimsonRed
            VpnState.CONNECTING -> CyanAccent
            VpnState.CONNECTED -> NeonGreen
        },
        animationSpec = tween(350),
        label = "power_glow_color"
    )

    val secondaryGlowColor by animateColorAsState(
        targetValue = when (vpnState) {
            VpnState.DISCONNECTED -> Color(0xFF9C1126)
            VpnState.CONNECTING -> AmberPulse
            VpnState.CONNECTED -> CyanAccent
        },
        animationSpec = tween(350),
        label = "power_secondary_glow"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "power_pulse")
    val pulseFactor by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_factor"
    )
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "connecting_spin"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(216.dp)
                .scale(scale),
            contentAlignment = Alignment.Center
        ) {
            // Outer animated glow + 3D metallic bevel ring
            Canvas(modifier = Modifier.size(216.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f

                val effectivePulse = if (vpnState == VpnState.DISCONNECTED) 0.94f else pulseFactor
                // Ambient radial glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = if (vpnState == VpnState.CONNECTED) 0.34f else 0.24f),
                            glowColor.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR * effectivePulse
                    ),
                    radius = maxR * effectivePulse,
                    center = center
                )

                // 3D Outer dark metallic rim
                val outerRimRadius = maxR * 0.80f
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF2D353E),
                            Color(0xFF101418),
                            Color(0xFF252C34)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    radius = outerRimRadius,
                    center = center
                )

                // Recessed trough ring
                val trackRadius = maxR * 0.71f
                drawCircle(
                    color = Color(0xFF0A0D10),
                    radius = trackRadius,
                    center = center
                )

                // Luminous neon indicator ring
                val ringRadius = maxR * 0.72f
                val strokeWidth = 5.5.dp.toPx()
                if (vpnState == VpnState.CONNECTING) {
                    drawCircle(
                        color = glowColor.copy(alpha = 0.18f),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = strokeWidth)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(Color.Transparent, CyanAccent, NeonGreen)
                        ),
                        startAngle = rotationAngle,
                        sweepAngle = 220f,
                        useCenter = false,
                        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                } else {
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(glowColor, secondaryGlowColor, glowColor)
                        ),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = strokeWidth)
                    )
                }
            }

            // Inner 3D Dome Button
            Box(
                modifier = Modifier
                    .size(134.dp)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF2B323A),
                                Color(0xFF181D22),
                                Color(0xFF0E1115)
                            ),
                            center = Offset(110f, 90f),
                            radius = 240f
                        )
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(bounded = true, color = glowColor),
                        onClick = onClick
                    )
                    .testTag("power_button"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = when (vpnState) {
                            VpnState.DISCONNECTED -> "Connect VPN"
                            VpnState.CONNECTING -> "Connecting VPN"
                            VpnState.CONNECTED -> "Disconnect VPN"
                        },
                        tint = glowColor,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when (vpnState) {
                            VpnState.DISCONNECTED -> "TAP START"
                            VpnState.CONNECTING -> "WAIT..."
                            VpnState.CONNECTED -> "ACTIVE"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        ),
                        color = glowColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = when (vpnState) {
                VpnState.DISCONNECTED -> "DISCONNECTED"
                VpnState.CONNECTING -> "ESTABLISHING XRAY TUNNEL…"
                VpnState.CONNECTED -> buildString {
                    append("CONNECTED • $durationText")
                    if (latencyMs != null && latencyMs > 0) append(" • ${latencyMs}ms")
                }
            },
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            ),
            color = when (vpnState) {
                VpnState.DISCONNECTED -> CrimsonRed
                VpnState.CONNECTING -> CyanAccent
                VpnState.CONNECTED -> NeonGreen
            },
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Text(
            text = when (vpnState) {
                VpnState.DISCONNECTED -> "Ad-Free • Unlimited • Tap power button to connect"
                VpnState.CONNECTING -> "Probing transport & initializing VpnService TUN"
                VpnState.CONNECTED -> "Encrypted tunnel running • No time limit"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
