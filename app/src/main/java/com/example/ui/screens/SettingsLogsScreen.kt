package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.proxy.LogLevel
import com.example.ui.MainUiState
import com.example.ui.components.LtrContent
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsLogsScreen(
    uiState: MainUiState,
    onSavePorts: (Int, Int) -> Unit,
    onToggleLan: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var socksInput by remember { mutableStateOf(uiState.settings.socksPort.toString()) }
    var httpInput by remember { mutableStateOf(uiState.settings.httpPort.toString()) }

    LaunchedEffect(uiState.settings.socksPort, uiState.settings.httpPort) {
        socksInput = uiState.settings.socksPort.toString()
        httpInput = uiState.settings.httpPort.toString()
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
            item {
                Column {
                    Text(
                        text = "تنظیمات و لاگ زنده",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "پورت‌های محلی و پایش لحظه‌ای ترافیک پروکسی",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Port settings
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "پورت‌های شنود محلی",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LtrContent {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = socksInput,
                                    onValueChange = { socksInput = it.filter(Char::isDigit) },
                                    label = { Text("SOCKS5 Port") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("socks_port_input")
                                )
                                OutlinedTextField(
                                    value = httpInput,
                                    onValueChange = { httpInput = it.filter(Char::isDigit) },
                                    label = { Text("HTTP Port") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("http_port_input")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "اشتراک‌گذاری روی شبکه محلی (0.0.0.0)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "فقط زمانی روشن کنید که دستگاه دوم از هات‌اسپات متصل است.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.settings.allowLan,
                                onCheckedChange = onToggleLan,
                                modifier = Modifier.testTag("settings_lan_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = AmberWarning
                                )
                            )
                        }

                        Button(
                            onClick = {
                                val s = socksInput.toIntOrNull()
                                val h = httpInput.toIntOrNull()
                                when {
                                    s == null || s !in 1024..65535 -> onNotify("پورت SOCKS5 باید بین ۱۰۲۴ تا ۶۵۵۳۵ باشد.")
                                    h == null || h !in 1024..65535 -> onNotify("پورت HTTP باید بین ۱۰۲۴ تا ۶۵۵۳۵ باشد.")
                                    s == h -> onNotify("پورت SOCKS5 و HTTP نباید یکسان باشند.")
                                    else -> onSavePorts(s, h)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_ports_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ذخیره تنظیمات پورت")
                        }
                    }
                }
            }

            // Live Console Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = EmeraldSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "لاگ رویدادها (${uiState.runtime.logs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row {
                        IconButton(
                            onClick = {
                                val text = uiState.runtime.logs.joinToString("\n") {
                                    "[${it.timestamp}] ${it.level}: ${it.message}"
                                }
                                if (text.isBlank()) onNotify("لاگی برای کپی وجود ندارد.")
                                else {
                                    copyToClipboard(context, "DualBridge Logs", text)
                                    onNotify("لاگ‌ها کپی شدند.")
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, "کپی لاگ", tint = TextSecondary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, "پاک کردن لاگ", tint = CoralError, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            if (uiState.runtime.logs.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, ObsidianOutline)
                    ) {
                        Text(
                            text = "هنوز رویدادی ثبت نشده است. با روشن کردن پل ارتباطی، رخدادهای اتصال و تست تانل در اینجا نمایش داده می‌شوند.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.runtime.logs.asReversed(), key = { it.id }) { entry ->
                    val color = when (entry.level) {
                        LogLevel.SUCCESS -> EmeraldSecondary
                        LogLevel.WARN -> AmberWarning
                        LogLevel.ERROR -> CoralError
                        LogLevel.INFO -> CyanPrimary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, ObsidianOutline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            LtrContent {
                                Text(
                                    text = entry.timestamp,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = color
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
