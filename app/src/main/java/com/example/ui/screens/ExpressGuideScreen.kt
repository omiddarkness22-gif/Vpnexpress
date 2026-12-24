package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.proxy.OvpnPatchResult
import com.example.proxy.OvpnPatcher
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
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_dual_tunnel_banner_1798125958933)
    } else {
        null
    }

    var useHttpProxy by remember { mutableStateOf(false) }
    var isPatching by remember { mutableStateOf(false) }
    var patchResult by remember { mutableStateOf<OvpnPatchResult?>(null) }

    val saveOvpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { targetUri: Uri? ->
        val content = patchResult?.patchedContent ?: return@rememberLauncherForActivityResult
        if (targetUri != null) {
            runCatching {
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onNotify("فایل اصلاح‌شده ذخیره شد. حالا در OpenVPN Connect وارد کنید.")
            }.onFailure {
                onNotify("خطا در ذخیره فایل: ${it.message}")
            }
        }
    }

    val pickOvpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileName = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: "expressvpn.ovpn"

        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()

        if (content.isNullOrBlank()) {
            onNotify("خواندن فایل .ovpn ناموفق بود.")
            return@rememberLauncherForActivityResult
        }

        val upstreamHost = uiState.selectedProfile?.host.orEmpty()
        val proxyPort = if (useHttpProxy) uiState.settings.httpPort else uiState.settings.socksPort

        isPatching = true
        scope.launch {
            val result = OvpnPatcher.patchForDualBridge(
                originalContent = content,
                originalFileName = fileName,
                upstreamHost = upstreamHost,
                proxyHost = "127.0.0.1",
                proxyPort = proxyPort,
                useHttpProxy = useHttpProxy
            )
            isPatching = false
            result.onSuccess {
                patchResult = it
                onNotify("فایل .ovpn با موفقیت برای تانل DualBridge اصلاح شد.")
            }.onFailure {
                onNotify(it.message ?: "خطا در اصلاح فایل .ovpn")
            }
        }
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
                        StatusBadge(text = "معماری واقعی بدون روت", color = EmeraldSecondary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "اتصال ExpressVPN از طریق تانل اول",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            // Why official ExpressVPN app showed Iran IP
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AmberWarning.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f))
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
                                text = "چرا اپ رسمی ExpressVPN هنوز IP ایران را نشان می‌دهد؟",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberWarning
                            )
                            Text(
                                text = "اپ رسمی ExpressVPN (حالت Lightway UDP) هیچ تنظیمی برای عبور از پروکسی محلی 127.0.0.1:10808 ندارد و مستقیم از اینترنت سیم‌کارت (ایران) استفاده می‌کند. راه‌حل واقعی روی یک گوشی بدون روت، استفاده از فایل .ovpn رسمی ExpressVPN در برنامه OpenVPN Connect به‌صورت زنجیره‌ای با DualBridge است.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Method 1: 1-Tap Auto-Patcher for ExpressVPN .ovpn
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, EmeraldSecondary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = EmeraldSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "اصلاح خودکار فایل ExpressVPN (.ovpn)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = "۱) از سایت ExpressVPN (بخش Manual Setup) فایل .ovpn سرور دلخواه (مثل هلند) و Username/Password آن را بگیرید.\n۲) فایل را اینجا انتخاب کنید تا DualBridge خودکار پروکسی محلی، تبدیل UDP→TCP و ضدلوپ IP سرور VLESS/SS شما را اضافه کند.\n۳) فایل جدید را ذخیره کرده و داخل OpenVPN Connect اجرا کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !useHttpProxy,
                                onClick = { useHttpProxy = false },
                                label = { Text("SOCKS5 (${uiState.settings.socksPort})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = CyanPrimary
                                )
                            )
                            FilterChip(
                                selected = useHttpProxy,
                                onClick = { useHttpProxy = true },
                                label = { Text("HTTP (${uiState.settings.httpPort})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = CyanPrimary
                                )
                            )
                        }

                        Button(
                            onClick = { pickOvpnLauncher.launch(arrayOf("*/*")) },
                            enabled = !isPatching,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("patch_ovpn_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldSecondary,
                                contentColor = ObsidianBg
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            if (isPatching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ObsidianBg
                                )
                            } else {
                                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(19.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("انتخاب و اصلاح خودکار فایل .ovpn")
                        }

                        AnimatedVisibility(visible = patchResult != null) {
                            val result = patchResult
                            if (result != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = EmeraldSecondary.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, EmeraldSecondary.copy(alpha = 0.4f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = EmeraldSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = result.summaryFa,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        if (result.hadUdpPort1195) {
                                            Row(verticalAlignment = Alignment.Top) {
                                                Icon(
                                                    Icons.Rounded.WarningAmber,
                                                    contentDescription = null,
                                                    tint = AmberWarning,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "نکته: اگر در OpenVPN با پورت 1195 متصل نشد، از ExpressVPN نسخه TCP را انتخاب کنید یا در فایل پورت را روی 443 قرار دهید.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AmberWarning
                                                )
                                            }
                                        }

                                        Text(
                                            text = "مهم: داخل OpenVPN Connect در بخش Apps/Bypass حتماً اپلیکیشن DualBridge را مستثنی (Exclude) کنید تا ارتباط قطع نشود.",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = CyanPrimary
                                        )

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { saveOvpnLauncher.launch(result.suggestedFileName) },
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = CyanPrimary,
                                                    contentColor = ObsidianBg
                                                ),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(17.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("ذخیره فایل", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    copyToClipboard(context, result.suggestedFileName, result.patchedContent)
                                                    onNotify("متن فایل اصلاح‌شده کپی شد.")
                                                },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("کپی متن", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        CodeSnippetBox(
                            title = if (useHttpProxy) "خطوط تزریقی HTTP Proxy" else "خطوط تزریقی SOCKS5 Proxy",
                            code = if (useHttpProxy) openVpnHttp else openVpnSocks,
                            onCopy = {
                                val text = if (useHttpProxy) openVpnHttp else openVpnSocks
                                copyToClipboard(context, "OpenVPN Proxy", text)
                                onNotify("کد پروکسی OpenVPN کپی شد.")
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
                            text = "برای استفاده روی لپ‌تاپ/گوشی دوم، اشتراک‌گذاری LAN را روشن کرده و هات‌اسپات را فعال کنید. سپس پروکسی سیستم دستگاه دوم را روی آدرس زیر بگذارید:",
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

            // Method 3: Xray JSON Export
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
                                text = "خروجی JSON هسته Xray (نسخه v26+)",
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
