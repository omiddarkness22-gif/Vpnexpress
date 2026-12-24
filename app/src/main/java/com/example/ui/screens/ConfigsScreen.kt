package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ConfigParser
import com.example.data.EngineSupportLevel
import com.example.data.TunnelProfile
import com.example.data.TunnelProtocol
import com.example.ui.MainUiState
import com.example.ui.components.LtrContent
import com.example.ui.components.StatusBadge
import com.example.ui.components.copyToClipboard
import com.example.ui.components.readFromClipboard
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigsScreen(
    uiState: MainUiState,
    onSelectProfile: (Long) -> Unit,
    onImportUri: (String) -> String?,
    onSaveManual: (TunnelProfile) -> Unit,
    onDeleteProfile: (Long) -> Unit,
    onPingProfile: (TunnelProfile) -> Unit,
    onPingAll: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAddSheet by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<TunnelProfile?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { content ->
                val error = onImportUri(content)
                if (error != null) onNotify(error)
            } ?: onNotify("خواندن فایل انتخاب‌شده ناموفق بود.")
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "کانفیگ‌ها",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${uiState.profiles.size} سرور ذخیره‌شده (Shadowsocks / VLESS)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { filePicker.launch(arrayOf("text/*", "*/*")) },
                        modifier = Modifier.testTag("import_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileOpen,
                            contentDescription = "وارد کردن از فایل",
                            tint = CyanPrimary
                        )
                    }
                    IconButton(
                        onClick = onPingAll,
                        enabled = uiState.profiles.isNotEmpty() && !uiState.isPingingAll,
                        modifier = Modifier.testTag("ping_all_button")
                    ) {
                        if (uiState.isPingingAll) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = EmeraldSecondary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = "تست پینگ همه",
                                tint = EmeraldSecondary
                            )
                        }
                    }
                }
            }

            if (uiState.profiles.isEmpty()) {
                EmptyConfigsState(
                    onAddClick = { showAddSheet = true },
                    onPasteClick = {
                        val text = readFromClipboard(context)
                        if (text.isBlank()) {
                            onNotify("کلیپ‌بورد خالی است.")
                        } else {
                            val err = onImportUri(text)
                            if (err != null) onNotify(err)
                        }
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.profiles, key = { it.id }) { profile ->
                        val isSelected = uiState.selectedProfile?.id == profile.id
                        val isPinging = profile.id in uiState.pingingIds
                        ProfileCard(
                            profile = profile,
                            isSelected = isSelected,
                            isPinging = isPinging,
                            isXrayAvailable = uiState.isXrayCoreAvailable,
                            onSelect = { onSelectProfile(profile.id) },
                            onPing = { onPingProfile(profile) },
                            onCopyUri = {
                                copyToClipboard(context, profile.name, ConfigParser.buildRawUri(profile))
                                onNotify("لینک کانفیگ کپی شد.")
                            },
                            onDelete = { deleteCandidate = profile }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddSheet = true },
            containerColor = CyanPrimary,
            contentColor = ObsidianBg,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("add_config_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "افزودن کانفیگ"
            )
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ObsidianSurface
        ) {
            AddConfigSheetContent(
                onImportUri = { uri ->
                    val err = onImportUri(uri)
                    if (err == null) showAddSheet = false
                    err
                },
                onSaveManual = { profile ->
                    onSaveManual(profile)
                    showAddSheet = false
                },
                onDismiss = { showAddSheet = false }
            )
        }
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = ObsidianSurface,
            title = { Text("حذف کانفیگ؟") },
            text = { Text("آیا مطمئن هستید که «${target.name}» حذف شود؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProfile(target.id)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CoralError)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("انصراف")
                }
            }
        )
    }
}

@Composable
private fun EmptyConfigsState(
    onAddClick: () -> Unit,
    onPasteClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(84.dp),
            shape = RoundedCornerShape(24.dp),
            color = ObsidianSurfaceVariant,
            border = BorderStroke(1.dp, ObsidianOutline)
        ) {
            Icon(
                imageVector = Icons.Rounded.VpnKey,
                contentDescription = null,
                tint = CyanPrimary,
                modifier = Modifier.padding(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "هنوز کانفیگی اضافه نشده",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "لینک ss:// یا vless:// خود را از کلیپ‌بورد وارد کنید تا پل محلی برای اتصال هم‌زمان ExpressVPN ساخته شود.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPasteClick,
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = ObsidianBg),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("empty_paste_button")
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("جای‌گذاری از کلیپ‌بورد")
            }
            OutlinedButton(
                onClick = onAddClick,
                border = BorderStroke(1.dp, ObsidianOutline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("empty_manual_add_button")
            ) {
                Text("افزودن دستی")
            }
        }
    }
}

@Composable
private fun ProfileCard(
    profile: TunnelProfile,
    isSelected: Boolean,
    isPinging: Boolean,
    isXrayAvailable: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onCopyUri: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = if (profile.protocolEnum == TunnelProtocol.SHADOWSOCKS) CyanPrimary else EmeraldSecondary
    val pingColor = when {
        profile.lastPingMs == null -> TextMuted
        profile.lastPingMs < 200 -> EmeraldSecondary
        profile.lastPingMs < 500 -> AmberWarning
        else -> CoralError
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_card_${profile.id}")
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) ObsidianElevated else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) CyanPrimary.copy(alpha = 0.75f) else ObsidianOutline
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(text = profile.protocolEnum.shortBadge, color = accent)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "انتخاب‌شده",
                        tint = CyanPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LtrContent {
                Text(
                    text = "${profile.host}:${profile.port}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(text = profile.transportSummary, color = TextSecondary)
                    val needsExport = !isXrayAvailable && profile.supportLevel == EngineSupportLevel.EXPORT_REQUIRED
                    StatusBadge(
                        text = when {
                            isXrayAvailable -> "پشتیبانی کامل Xray"
                            needsExport -> "نیازمند هسته Xray"
                            else -> "موتور بومی"
                        },
                        color = if (needsExport) AmberWarning else EmeraldSecondary
                    )
                }

                if (profile.lastPingMs != null) {
                    LtrContent {
                        Text(
                            text = "${profile.lastPingMs} ms",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = pingColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onPing, enabled = !isPinging) {
                    if (isPinging) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = CyanPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.NetworkPing,
                            contentDescription = "تست پینگ",
                            tint = CyanPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(onClick = onCopyUri) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "کپی لینک",
                        tint = TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف کانفیگ",
                        tint = CoralError,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AddConfigSheetContent(
    onImportUri: (String) -> String?,
    onSaveManual: (TunnelProfile) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var uriInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Manual fields
    var selectedProto by remember { mutableStateOf(TunnelProtocol.SHADOWSOCKS) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("443") }
    var secret by remember { mutableStateOf("") }
    var ssMethod by remember { mutableStateOf("aes-256-gcm") }
    var vlessNet by remember { mutableStateOf("tcp") }
    var vlessSec by remember { mutableStateOf("tls") }
    var sni by remember { mutableStateOf("") }
    var wsPath by remember { mutableStateOf("/") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Text(
            text = "افزودن کانفیگ جدید",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(10.dp))

        TabRow(selectedTabIndex = tabIndex, containerColor = ObsidianSurfaceVariant) {
            Tab(
                selected = tabIndex == 0,
                onClick = {
                    tabIndex = 0
                    errorMsg = null
                },
                text = { Text("لینک (ss / vless)") }
            )
            Tab(
                selected = tabIndex == 1,
                onClick = {
                    tabIndex = 1
                    errorMsg = null
                },
                text = { Text("ورود دستی") }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (tabIndex == 0) {
            LtrContent {
                OutlinedTextField(
                    value = uriInput,
                    onValueChange = {
                        uriInput = it
                        errorMsg = null
                    },
                    label = { Text("لینک کانفیگ (ss:// یا vless://)") },
                    placeholder = { Text("ss://... یا vless://...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("uri_import_input")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    val clip = readFromClipboard(context)
                    if (clip.isNotBlank()) uriInput = clip
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("جای‌گذاری از کلیپ‌بورد")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TunnelProtocol.entries.forEach { proto ->
                    FilterChip(
                        selected = selectedProto == proto,
                        onClick = { selectedProto = proto },
                        label = { Text(proto.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = CyanPrimary
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("نام نمایشی") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            LtrContent {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LtrContent {
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = {
                        Text(if (selectedProto == TunnelProtocol.SHADOWSOCKS) "Password" else "UUID")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (selectedProto == TunnelProtocol.SHADOWSOCKS) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("aes-256-gcm", "aes-128-gcm", "chacha20-ietf-poly1305").forEach { m ->
                        FilterChip(
                            selected = ssMethod == m,
                            onClick = { ssMethod = m },
                            label = { Text(m, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("tcp", "ws").forEach { n ->
                        FilterChip(
                            selected = vlessNet == n,
                            onClick = { vlessNet = n },
                            label = { Text(n.uppercase()) }
                        )
                    }
                    listOf("tls", "none").forEach { s ->
                        FilterChip(
                            selected = vlessSec == s,
                            onClick = { vlessSec = s },
                            label = { Text(s.uppercase()) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                LtrContent {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = sni,
                            onValueChange = { sni = it },
                            label = { Text("SNI (اختیاری)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (vlessNet == "ws") {
                            OutlinedTextField(
                                value = wsPath,
                                onValueChange = { wsPath = it },
                                label = { Text("WebSocket Path") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        if (!errorMsg.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMsg.orEmpty(),
                color = CoralError,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("انصراف")
            }
            Button(
                onClick = {
                    if (tabIndex == 0) {
                        errorMsg = onImportUri(uriInput)
                    } else {
                        val portNum = port.toIntOrNull()
                        if (host.isBlank() || portNum == null || portNum !in 1..65535 || secret.isBlank()) {
                            errorMsg = "آدرس سرور، پورت معتبر و رمز/UUID را وارد کنید."
                        } else {
                            onSaveManual(
                                TunnelProfile(
                                    name = name.ifBlank { "${selectedProto.shortBadge} - $host:$portNum" },
                                    protocol = selectedProto.name,
                                    host = host.trim(),
                                    port = portNum,
                                    passwordOrUuid = secret.trim(),
                                    method = if (selectedProto == TunnelProtocol.SHADOWSOCKS) ssMethod else "none",
                                    network = if (selectedProto == TunnelProtocol.VLESS) vlessNet else "tcp",
                                    security = if (selectedProto == TunnelProtocol.VLESS) vlessSec else "none",
                                    sni = sni.trim(),
                                    wsPath = wsPath.trim()
                                )
                            )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("save_config_button"),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = ObsidianBg),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("ذخیره کانفیگ")
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}
