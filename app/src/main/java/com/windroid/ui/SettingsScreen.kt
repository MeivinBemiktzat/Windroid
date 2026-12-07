package com.windroid.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.windroid.core.DeviceInfo
import com.windroid.core.formatBytes
import com.winlator.R
import com.winlator.core.WineInfo

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    hebrew: Boolean,
    device: DeviceInfo,
    onTheme: (ThemeChoice) -> Unit,
    onLanguage: (hebrew: Boolean) -> Unit,
    onReinstallRuntime: () -> Unit,
    onAdvanced: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var logs by remember { mutableStateOf(prefs.getBoolean("enable_wine_debug", false)) }
    var about by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.wd_settings)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                SectionTitle(stringResource(R.string.wd_language))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = hebrew, onClick = { onLanguage(true) }, label = { Text(stringResource(R.string.wd_lang_hebrew)) })
                    FilterChip(selected = !hebrew, onClick = { onLanguage(false) }, label = { Text(stringResource(R.string.wd_lang_english)) })
                }
                SectionTitle(stringResource(R.string.wd_theme))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeChoice.entries.forEach { t ->
                        FilterChip(selected = theme == t, onClick = { onTheme(t) }, label = {
                            Text(stringResource(when (t) { ThemeChoice.LIGHT -> R.string.wd_theme_light; ThemeChoice.DARK -> R.string.wd_theme_dark; ThemeChoice.SYSTEM -> R.string.wd_theme_system }))
                        })
                    }
                }
                SectionTitle(stringResource(R.string.wd_runtime))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.wd_runtime)) },
                    supportingContent = { Text(stringResource(R.string.wd_runtime_desc, WineInfo.MAIN_WINE_VERSION)) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.wd_reinstall_runtime)) },
                    leadingContent = { Icon(Icons.Outlined.Refresh, null) },
                    modifier = Modifier.clickable(onClick = onReinstallRuntime),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.wd_debug_logs)) },
                    supportingContent = { Text(stringResource(R.string.wd_debug_logs_desc)) },
                    leadingContent = { Icon(Icons.Outlined.BugReport, null) },
                    trailingContent = { Switch(checked = logs, onCheckedChange = { logs = it; prefs.edit().putBoolean("enable_wine_debug", it).apply() }) },
                )
                SectionTitle(stringResource(R.string.wd_device))
                InfoRow("ABI", device.abis.joinToString())
                InfoRow("Android API", device.sdkInt.toString())
                InfoRow("RAM", formatBytes(device.totalRamBytes))
                InfoRow("CPU", device.cpuCores.toString())
                InfoRow("Vulkan", stringResource(if (device.hasVulkan) R.string.wd_yes else R.string.wd_no))
                SectionTitle(stringResource(R.string.wd_more))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.wd_advanced)) },
                    supportingContent = { Text(stringResource(R.string.wd_advanced_desc)) },
                    leadingContent = { Icon(Icons.Outlined.Tune, null) },
                    modifier = Modifier.clickable(onClick = onAdvanced),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.wd_about)) },
                    leadingContent = { Icon(Icons.Outlined.Info, null) },
                    modifier = Modifier.clickable { about = true },
                )
            }
        }
    }
    if (about) {
        AlertDialog(
            onDismissRequest = { about = false },
            title = { Text(stringResource(R.string.wd_about)) },
            text = { Text(stringResource(R.string.wd_about_body, com.winlator.BuildConfig.VERSION_NAME)) },
            confirmButton = { TextButton(onClick = { about = false }) { Text(stringResource(R.string.wd_close)) } },
        )
    }
}
