package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.proxy.ConfigExporter
import com.example.ui.MainUiState
import com.example.ui.components.LtrContent
import com.example.ui.components.StatusBadge
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TextSecondary

@Composable
fun ExpressGuideScreen(
    uiState: MainUiState,
    onToggleLan: (Boolean) -> Unit,
    onLaunchExpress: () -> Unit,
    onLaunchOpenVpn: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_dual_tunnel_banner_1798125958933)
    } else {
        null
    }

    val lanHost = uiState.companion.localLanIpv4 ?: "192.168.43.1"
    val openVpnSocks = ConfigExporter.openVpnSocksSnippet("127.0.0.1", uiState.settings.socksPort)
    val openVpnHttp = ConfigExporter.openVpnHttpSnippet("127.0.0.1", uiState.settings.httpPort)
    val xrayConfig = uiState.selectedProfile?.let {
        ConfigExporter.xrayJson(it, uiState.settings.socksPort, uiState.settings.httpPort)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(22.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_dual_tunnel_banner_1798125958933,
                        contentDescription = "معماری تانل دوگانه",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, ObsidianBg.copy(alpha = 0.90f))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp)
                    ) {
                        StatusBadge(text = "معماری بدون تداخل VPN", color = EmeraldSecondary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "راهنمای اتصال ExpressVPN روی تانل اول",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            // Honest Android Technical Limitation Banner
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AmberWarning.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = AmberWarning,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "محدودیت فنی اندروید (بدون روت)",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberWarning
                            )
                            Text(
                                text = "سیستم‌عامل اندروید در هر لحظه فقط اجازه فعال بودن یک VpnService را می‌دهد. به همین دلیل DualBridge از VpnService استفاده نمی‌کند و به شکل پروکسی محلی SOCKS5/HTTP اجرا می‌شود تا ExpressVPN بتواند هم‌زمان بالا بماند.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Method 1: OpenVPN Connect + ExpressVPN .ovpn
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusBadge(text = "روش ۱", color = CyanPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "ExpressVPN از طریق فایل OpenVPN (روی همین گوشی)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "از پنل حساب ExpressVPN فایل کانفیگ .ovpn را دانلود کرده، خطوط زیر را به آن اضافه کنید و داخل برنامه OpenVPN Connect اجرا نمایید. ترافیک ExpressVPN اول از تانل DualBridge عبور می‌کند و IP نهایی شما همان IP اکسپرس خواهد بود.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        CodeSnippetBox(
                            title = "SOCKS5 (پیشنهادی)",
                            code = openVpnSocks,
                            onCopy = {
                                copyToClipboard(context, "OpenVPN SOCKS", openVpnSocks)
                                onNotify("کد socks-proxy کپی شد.")
                            }
                        )

                        CodeSnippetBox(
                            title = "HTTP Proxy (جایگزین)",
                            code = openVpnHttp,
                            onCopy = {
                                copyToClipboard(context, "OpenVPN HTTP", openVpnHttp)
                                onNotify("کد http-proxy کپی شد.")
                            }
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onLaunchOpenVpn,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("OpenVPN Connect", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onLaunchExpress,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmeraldSecondary.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldSecondary)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ExpressVPN", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Method 2: Hotspot / LAN Bridge
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                StatusBadge(text = "روش ۲", color = EmeraldSecondary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "پل هات‌اسپات / دو دستگاه",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Switch(
                                checked = uiState.settings.allowLan,
                                onCheckedChange = onToggleLan,
                                modifier = Modifier.testTag("express_lan_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = EmeraldSecondary
                                )
                            )
                        }
                        Text(
                            text = "اگر می‌خواهید از اپ رسمی ExpressVPN روی لپ‌تاپ یا گوشی دوم استفاده کنید، اشتراک‌گذاری LAN را روشن کرده و هات‌اسپات را فعال کنید. سپس در دستگاه دوم پروکسی را روی آدرس زیر تنظیم کنید:",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurfaceVariant
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.WifiTethering,
                                        contentDescription = null,
                                        tint = if (uiState.settings.allowLan) EmeraldSecondary else TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    LtrContent {
                                        Text(
                                            text = "SOCKS5 $lanHost:${uiState.settings.socksPort}",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = JetBrainsMonoFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        copyToClipboard(context, "LAN Proxy", "$lanHost:${uiState.settings.socksPort}")
                                        onNotify("آدرس پل هات‌اسپات کپی شد.")
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldSecondary,
                                        contentColor = ObsidianBg
                                    )
                                ) {
                                    Text("کپی")
                                }
                            }
                        }
                    }
                }
            }

            // Method 3: Xray JSON Export (for Reality/gRPC or desktop)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = CyanPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "خروجی JSON برای هسته Xray (مناسب Reality / gRPC)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (xrayConfig != null) {
                            CodeSnippetBox(
                                title = "config.json (${uiState.selectedProfile.name})",
                                code = xrayConfig,
                                onCopy = {
                                    copyToClipboard(context, "Xray JSON", xrayConfig)
                                    onNotify("فایل Xray JSON کپی شد.")
                                }
                            )
                            OutlinedButton(
                                onClick = {
                                    shareText(context, "DualBridge Xray Config", xrayConfig)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("اشتراک‌گذاری config.json")
                            }
                        } else {
                            Text(
                                text = "ابتدا یک کانفیگ در تب «کانفیگ‌ها» اضافه و انتخاب کنید تا فایل خروجی Xray ساخته شود.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun CodeSnippetBox(
    title: String,
    code: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, ObsidianOutline)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianSurfaceVariant)
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                TextButton(
                    onClick = onCopy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "کپی",
                        modifier = Modifier.size(15.dp),
                        tint = CyanPrimary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("کپی", color = CyanPrimary, style = MaterialTheme.typography.labelSmall)
                }
            }
            LtrContent {
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = EmeraldSecondary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}
