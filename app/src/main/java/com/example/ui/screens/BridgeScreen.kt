package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.EngineSupportLevel
import com.example.proxy.BridgeStatus
import com.example.ui.AppTab
import com.example.ui.MainUiState
import com.example.ui.components.LtrContent
import com.example.ui.components.StatusBadge
import com.example.ui.components.TopologyChainCard
import com.example.ui.components.copyToClipboard
import com.example.ui.components.formatBytes
import com.example.ui.components.formatDuration
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun BridgeScreen(
    uiState: MainUiState,
    onToggleBridge: () -> Unit,
    onSetVpnMode: (Boolean) -> Unit,
    onNavigateTab: (AppTab) -> Unit,
    onLaunchExpress: () -> Unit,
    onRunProbe: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val runtime = uiState.runtime
    val isRunning = runtime.status == BridgeStatus.RUNNING
    val isStarting = runtime.status == BridgeStatus.STARTING
    val isSystemVpn = if (isRunning || isStarting) runtime.isVpnMode else uiState.settings.useVpnMode
    val isBothActive = isRunning && (isSystemVpn || uiState.companion.isAnyVpnActive)

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isRunning, runtime.startedAtMillis) {
        while (isRunning) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val ambientColor = when {
        runtime.status == BridgeStatus.ERROR -> CoralError
        isBothActive -> EmeraldSecondary
        isRunning -> CyanPrimary
        else -> Color(0xFF1E3A5F)
    }

    val displayHost = if (uiState.settings.allowLan) {
        uiState.companion.localLanIpv4 ?: "0.0.0.0"
    } else {
        "127.0.0.1"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(ambientColor.copy(alpha = 0.22f), ObsidianBg),
                    radius = 900f
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        LtrContent {
                            Text(
                                text = "DualBridge",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = "پل محلی Shadowsocks / VLESS هم‌زمان با ExpressVPN",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusBadge(
                            text = if (uiState.settings.allowLan) "حالت LAN" else "فقط محلی",
                            color = if (uiState.settings.allowLan) AmberWarning else CyanPrimary
                        )
                        StatusBadge(
                            text = if (uiState.isXrayCoreAvailable) "هسته Xray فعال" else "حالت سبک Kotlin",
                            color = if (uiState.isXrayCoreAvailable) EmeraldSecondary else TextMuted
                        )
                    }
                }
            }

            // Animated Topology Card
            item {
                TopologyChainCard(
                    isBridgeRunning = isRunning,
                    isSecondVpnActive = uiState.companion.isAnyVpnActive,
                    protocolBadge = uiState.selectedProfile?.protocolEnum?.shortBadge ?: "SS/VLESS",
                    localEndpoint = if (isSystemVpn) "tun0" else ":${uiState.settings.socksPort}",
                    isSystemVpnMode = isSystemVpn
                )
            }

            // Mode Switcher: Full System VPN vs Local Proxy
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val vpnSelected = uiState.settings.useVpnMode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_vpn_button")
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSetVpnMode(true) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (vpnSelected) EmeraldSecondary.copy(alpha = 0.2f) else Color.Transparent,
                            border = if (vpnSelected) BorderStroke(1.dp, EmeraldSecondary.copy(alpha = 0.6f)) else null
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                            ) {
                                Text(
                                    text = "VPN کل سیستم",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (vpnSelected) EmeraldSecondary else TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_proxy_button")
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSetVpnMode(false) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (!vpnSelected) CyanPrimary.copy(alpha = 0.2f) else Color.Transparent,
                            border = if (!vpnSelected) BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.6f)) else null
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                            ) {
                                Text(
                                    text = "پروکسی محلی",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (!vpnSelected) CyanPrimary else TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Central Connect Orb
            item {
                ConnectOrbSection(
                    status = runtime.status,
                    isBothActive = isBothActive,
                    isSystemVpn = isSystemVpn,
                    selectedProfileName = uiState.selectedProfile?.name,
                    uptimeText = formatDuration(runtime.startedAtMillis, nowMillis),
                    errorMessage = runtime.errorMessage,
                    onOpenExport = { onNavigateTab(AppTab.EXPRESS) },
                    onToggle = onToggleBridge
                )
            }

            // Selected Profile Quick Switcher
            item {
                val selected = uiState.selectedProfile
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("active_profile_card")
                        .clickable { onNavigateTab(AppTab.CONFIGS) },
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected != null) CyanPrimary.copy(alpha = 0.14f) else ObsidianElevated
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VpnKey,
                                contentDescription = "کانفیگ انتخاب‌شده",
                                tint = if (selected != null) CyanPrimary else TextMuted,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (selected != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = selected.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    StatusBadge(
                                        text = selected.protocolEnum.shortBadge,
                                        color = CyanPrimary
                                    )
                                }
                                LtrContent {
                                    Text(
                                        text = "${selected.host}:${selected.port}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatusBadge(text = selected.transportSummary, color = TextSecondary)
                                    val needsXrayExport = !uiState.isXrayCoreAvailable &&
                                        selected.supportLevel == EngineSupportLevel.EXPORT_REQUIRED
                                    StatusBadge(
                                        text = when {
                                            uiState.isXrayCoreAvailable -> "پشتیبانی کامل Xray"
                                            needsXrayExport -> "نیازمند هسته Xray"
                                            else -> "موتور بومی"
                                        },
                                        color = if (needsXrayExport) AmberWarning else EmeraldSecondary
                                    )
                                }
                            } else {
                                Text(
                                    text = "هیچ کانفیگی انتخاب نشده است",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "برای افزودن لینک ss:// یا vless:// ضربه بزنید",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "تغییر کانفیگ",
                            tint = TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Live Traffic Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        icon = Icons.Rounded.ArrowUpward,
                        label = "آپلود",
                        value = formatBytes(runtime.bytesUp),
                        accent = CyanPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        icon = Icons.Rounded.ArrowDownward,
                        label = "دانلود",
                        value = formatBytes(runtime.bytesDown),
                        accent = EmeraldSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        icon = Icons.Rounded.Router,
                        label = "اتصال فعال",
                        value = runtime.activeConnections.toString(),
                        accent = AmberWarning,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Local Endpoints Copy Chips
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "آدرس‌های پروکسی محلی (بدون اشغال اسلات VPN اندروید)",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        EndpointCopyRow(
                            label = "SOCKS5",
                            endpoint = "$displayHost:${uiState.settings.socksPort}",
                            onCopy = {
                                copyToClipboard(context, "SOCKS5", "$displayHost:${uiState.settings.socksPort}")
                                onNotify("آدرس SOCKS5 کپی شد.")
                            }
                        )
                        EndpointCopyRow(
                            label = "HTTP",
                            endpoint = "$displayHost:${uiState.settings.httpPort}",
                            onCopy = {
                                copyToClipboard(context, "HTTP", "$displayHost:${uiState.settings.httpPort}")
                                onNotify("آدرس HTTP کپی شد.")
                            }
                        )
                    }
                }
            }

            // ExpressVPN Companion & Live Tunnel Test Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(
                        1.dp,
                        if (uiState.companion.isAnyVpnActive) EmeraldSecondary.copy(alpha = 0.4f) else ObsidianOutline
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "وضعیت ExpressVPN",
                                    tint = if (uiState.companion.isAnyVpnActive) EmeraldSecondary else CyanPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "کنترل همراه ExpressVPN",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            StatusBadge(
                                text = if (uiState.companion.isAnyVpnActive) "VPN سیستم فعال" else "VPN خاموش",
                                color = if (uiState.companion.isAnyVpnActive) EmeraldSecondary else TextMuted
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AmberWarning.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = AmberWarning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "اپ رسمی ExpressVPN (حالت Lightway) از پروکسی محلی پشتیبانی نمی‌کند و IP ایران را نشان می‌دهد. برای گرفتن IP واقعی ExpressVPN روی همین گوشی، فایل .ovpn اکسپرس را در تب «اکسپرس» اصلاح و در OpenVPN Connect اجرا کنید.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onRunProbe,
                                enabled = isRunning && !uiState.probe.isTesting,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("probe_tunnel_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanPrimary,
                                    contentColor = ObsidianBg,
                                    disabledContainerColor = ObsidianElevated,
                                    disabledContentColor = TextMuted
                                ),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 12.dp)
                            ) {
                                if (uiState.probe.isTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ObsidianBg
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.NetworkCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تست عبور تانل", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = { onNavigateTab(AppTab.EXPRESS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("express_action_button"),
                                border = BorderStroke(1.dp, EmeraldSecondary.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldSecondary),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ساخت فایل .ovpn", maxLines = 1)
                            }
                        }

                        AnimatedVisibility(visible = uiState.probe.success != null) {
                            val ok = uiState.probe.success == true
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = if (ok) EmeraldSecondary.copy(alpha = 0.12f) else CoralError.copy(alpha = 0.12f),
                                border = BorderStroke(
                                    1.dp,
                                    if (ok) EmeraldSecondary.copy(alpha = 0.35f) else CoralError.copy(alpha = 0.35f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (ok) EmeraldSecondary else CoralError,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        if (ok && uiState.probe.exitIp != null) {
                                            LtrContent {
                                                Text(
                                                    text = "IP: ${uiState.probe.exitIp}  •  ${uiState.probe.rttMs ?: 0} ms",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = EmeraldSecondary
                                                )
                                            }
                                        }
                                        Text(
                                            text = uiState.probe.message.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (ok) MaterialTheme.colorScheme.onSurface else CoralError
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ConnectOrbSection(
    status: BridgeStatus,
    isBothActive: Boolean,
    isSystemVpn: Boolean,
    selectedProfileName: String?,
    uptimeText: String,
    errorMessage: String?,
    onOpenExport: () -> Unit,
    onToggle: () -> Unit
) {
    val isRunning = status == BridgeStatus.RUNNING
    val isBusy = status == BridgeStatus.STARTING || status == BridgeStatus.STOPPING

    val ringTransition = rememberInfiniteTransition(label = "orb_ring")
    val ringScale by ringTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isRunning) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.65f),
        label = "btn_scale"
    )

    val accent = when {
        status == BridgeStatus.ERROR -> CoralError
        isBothActive -> EmeraldSecondary
        isRunning -> CyanPrimary
        isBusy -> AmberWarning
        else -> CyanPrimary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(196.dp)
        ) {
            // Outer glow ring
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .scale(if (isRunning) ringScale else 1f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (isRunning) 0.30f else 0.12f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Main tactile orb button
            Surface(
                modifier = Modifier
                    .size(146.dp)
                    .scale(buttonScale)
                    .testTag("connect_toggle_button")
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, color = accent),
                        enabled = !isBusy,
                        onClick = onToggle
                    ),
                shape = CircleShape,
                color = if (isRunning) accent.copy(alpha = 0.18f) else ObsidianSurfaceVariant,
                border = BorderStroke(
                    width = if (isRunning) 2.5.dp else 1.5.dp,
                    color = accent.copy(alpha = if (isRunning) 0.9f else 0.45f)
                )
            ) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(40.dp),
                            color = accent,
                            strokeWidth = 3.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (isRunning) "قطع پل ارتباطی" else "روشن کردن پل ارتباطی",
                            tint = if (isRunning) accent else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(46.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when (status) {
                            BridgeStatus.RUNNING -> if (isSystemVpn) "VPN فعال (قطع)" else "فعال (توقف)"
                            BridgeStatus.STARTING -> "در حال شروع..."
                            BridgeStatus.STOPPING -> "در حال توقف..."
                            BridgeStatus.ERROR -> "تلاش مجدد"
                            BridgeStatus.DISCONNECTED -> if (isSystemVpn) "شروع VPN" else "شروع پل"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isRunning) accent else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (isRunning) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                LtrContent {
                    Text(
                        text = uptimeText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = accent
                    )
                }
            }
        } else if (status == BridgeStatus.ERROR && !errorMessage.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                shape = RoundedCornerShape(14.dp),
                color = CoralError.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = CoralError,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralError
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenExport,
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("مشاهده خروجی Xray و راهنما", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        } else {
            Text(
                text = if (selectedProfileName != null) {
                    "آماده راه‌اندازی پروکسی محلی با $selectedProfileName"
                } else {
                    "یک کانفیگ Shadowsocks یا VLESS برای شروع اضافه کنید"
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
            LtrContent {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EndpointCopyRow(
    label: String,
    endpoint: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LtrContent {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = CyanPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = endpoint,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag("copy_${label.lowercase()}_endpoint")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "کپی آدرس $label",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
