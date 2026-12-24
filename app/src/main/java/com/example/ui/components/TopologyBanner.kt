package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted

@Composable
fun TopologyChainCard(
    isBridgeRunning: Boolean,
    isSecondVpnActive: Boolean,
    protocolBadge: String,
    localEndpoint: String,
    modifier: Modifier = Modifier,
    isSystemVpnMode: Boolean = false
) {
    val infiniteTransition = rememberInfiniteTransition(label = "topology_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_progress"
    )

    val secondActive = isSecondVpnActive && !isSystemVpnMode
    val fullyConnected = isBridgeRunning && (isSystemVpnMode || secondActive)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                fullyConnected -> EmeraldSecondary.copy(alpha = 0.45f)
                isBridgeRunning -> CyanPrimary.copy(alpha = 0.35f)
                else -> ObsidianOutline
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSystemVpnMode) "مسیر VPN کل سیستم" else "مسیر زنجیره‌ای تانل دوگانه",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val stateLabel = when {
                    isBridgeRunning && isSystemVpnMode -> "کل گوشی متصل"
                    isBridgeRunning && secondActive -> "دوگانه فعال"
                    isBridgeRunning -> "آماده اتصال VPN دوم"
                    isSecondVpnActive -> "VPN دوم روشن"
                    else -> "آفلاین"
                }
                val stateColor = when {
                    fullyConnected -> EmeraldSecondary
                    isBridgeRunning -> CyanPrimary
                    isSecondVpnActive -> EmeraldSecondary
                    else -> TextMuted
                }
                StatusBadge(text = stateLabel, color = stateColor)
            }

            Spacer(modifier = Modifier.height(14.dp))

            LtrContent {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopologyNode(
                        icon = Icons.Rounded.PhoneAndroid,
                        label = "ExpressVPN",
                        sublabel = if (isSecondVpnActive) "VPN فعال" else "VPN دوم",
                        accent = if (isSecondVpnActive) EmeraldSecondary else TextMuted,
                        active = isSecondVpnActive
                    )

                    ConnectorLine(
                        active = isBridgeRunning,
                        color = if (isSecondVpnActive) EmeraldSecondary else CyanPrimary,
                        progress = pulse,
                        modifier = Modifier.weight(1f)
                    )

                    TopologyNode(
                        icon = Icons.Rounded.Hub,
                        label = "DualBridge",
                        sublabel = localEndpoint,
                        accent = if (isBridgeRunning) CyanPrimary else TextMuted,
                        active = isBridgeRunning,
                        monoSub = true
                    )

                    ConnectorLine(
                        active = isBridgeRunning,
                        color = CyanPrimary,
                        progress = (pulse + 0.5f) % 1f,
                        modifier = Modifier.weight(1f)
                    )

                    TopologyNode(
                        icon = Icons.Rounded.Shield,
                        label = protocolBadge.ifBlank { "SS/VLESS" },
                        sublabel = "تانل اول",
                        accent = if (isBridgeRunning) CyanPrimary else TextMuted,
                        active = isBridgeRunning
                    )

                    ConnectorLine(
                        active = isBridgeRunning && isSecondVpnActive,
                        color = EmeraldSecondary,
                        progress = (pulse + 0.25f) % 1f,
                        modifier = Modifier.weight(0.8f)
                    )

                    TopologyNode(
                        icon = Icons.Rounded.Language,
                        label = "Internet",
                        sublabel = "IP اکسپرس",
                        accent = if (isBridgeRunning && isSecondVpnActive) EmeraldSecondary else TextMuted,
                        active = isBridgeRunning && isSecondVpnActive
                    )
                }
            }
        }
    }
}

@Composable
private fun TopologyNode(
    icon: ImageVector,
    label: String,
    sublabel: String,
    accent: Color,
    active: Boolean,
    monoSub: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(12.dp),
            color = if (active) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.6f) else ObsidianOutline)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else TextMuted,
                modifier = Modifier
                    .padding(9.dp)
                    .size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (active) MaterialTheme.colorScheme.onSurface else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sublabel,
            style = if (monoSub) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = if (active) accent else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ConnectorLine(
    active: Boolean,
    color: Color,
    progress: Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .height(20.dp)
            .padding(bottom = 26.dp)
    ) {
        val y = size.height / 2f
        val dash = if (active) null else PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
        drawLine(
            color = if (active) color.copy(alpha = 0.35f) else ObsidianOutline,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 3f,
            pathEffect = dash
        )
        if (active && size.width > 4f) {
            val dotX = size.width * progress
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, color.copy(alpha = 0f)),
                    center = Offset(dotX, y),
                    radius = 12f
                ),
                radius = 12f,
                center = Offset(dotX, y)
            )
            drawCircle(
                color = Color.White,
                radius = 3.5f,
                center = Offset(dotX, y)
            )
        }
    }
}
