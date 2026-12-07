package com.windroid.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.windroid.core.DeviceInfo
import com.windroid.core.formatBytes
import com.windroid.engine.EngineSession
import com.windroid.engine.RuntimeInstaller
import com.windroid.programs.Program
import com.winlator.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    programs: List<Program>,
    runtime: RuntimeInstaller.State,
    running: EngineSession.Running?,
    device: DeviceInfo,
    iconFile: (Program) -> java.io.File,
    onRun: (Program) -> Unit,
    onDetails: (Program) -> Unit,
    onPickExe: () -> Unit,
    onPickFolder: () -> Unit,
    onPickZip: () -> Unit,
    onExplorer: () -> Unit,
    onSettings: () -> Unit,
    onInstallRuntime: () -> Unit,
    onReturnToRunning: () -> Unit,
) {
    var addMenu by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wd_app_name), fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onExplorer) { Icon(Icons.Outlined.FolderOpen, stringResource(R.string.wd_file_explorer)) }
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.wd_settings)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.wd_pick_exe)) }, leadingIcon = { Icon(Icons.Outlined.InsertDriveFile, null) }, onClick = { addMenu = false; onPickExe() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.wd_pick_folder)) }, leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) }, onClick = { addMenu = false; onPickFolder() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.wd_pick_zip)) }, leadingIcon = { Icon(Icons.Outlined.FolderZip, null) }, onClick = { addMenu = false; onPickZip() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.wd_from_explorer)) }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) }, onClick = { addMenu = false; onExplorer() })
                }
                ExtendedFloatingActionButton(
                    onClick = { addMenu = true },
                    icon = { Icon(Icons.Outlined.Add, null) },
                    text = { Text(stringResource(R.string.wd_add_program)) },
                )
            }
        },
    ) { padding ->
        val recent = programs.filter { it.lastLaunchedAt > 0 }.sortedByDescending { it.lastLaunchedAt }.take(6)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                StatusCard(runtime, running, device, onInstallRuntime, onReturnToRunning)
            }
            if (recent.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(stringResource(R.string.wd_recent)) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recent, key = { it.id }) { p -> RecentTile(p, iconFile(p), onRun, onDetails) }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(stringResource(R.string.wd_all_programs)) }
            if (programs.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { EmptyLibrary(onPickExe) }
            }
            items(programs.sortedBy { it.name.lowercase() }, key = { it.id }) { p ->
                ProgramCard(p, iconFile(p), onRun, onDetails)
            }
        }
    }
}

@Composable
private fun StatusCard(runtime: RuntimeInstaller.State, running: EngineSession.Running?, device: DeviceInfo, onInstall: () -> Unit, onReturn: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.wd_engine_status), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            when (runtime) {
                RuntimeInstaller.State.READY -> StatusLine(Icons.Outlined.CheckCircle, stringResource(R.string.wd_engine_ready), MaterialTheme.colorScheme.secondary)
                RuntimeInstaller.State.NOT_INSTALLED -> StatusLine(Icons.Outlined.WarningAmber, stringResource(R.string.wd_engine_not_installed), MaterialTheme.colorScheme.error)
                RuntimeInstaller.State.NEEDS_UPDATE -> StatusLine(Icons.Outlined.WarningAmber, stringResource(R.string.wd_engine_needs_update), MaterialTheme.colorScheme.error)
            }
            if (device.supportsEngine) StatusLine(Icons.Outlined.PhoneAndroid, stringResource(R.string.wd_device_supported))
            else StatusLine(Icons.Outlined.ErrorOutline, stringResource(R.string.wd_device_unsupported, device.primaryAbi), MaterialTheme.colorScheme.error)
            StatusLine(Icons.Outlined.Memory, stringResource(R.string.wd_ram, formatBytes(device.availRamBytes), formatBytes(device.totalRamBytes)))
            StatusLine(Icons.Outlined.ViewInAr, stringResource(if (device.hasVulkan) R.string.wd_vulkan_yes else R.string.wd_vulkan_no))
            if (device.tier == DeviceInfo.Tier.LOW) StatusLine(Icons.Outlined.WarningAmber, stringResource(R.string.wd_low_ram_hint))
            AnimatedVisibility(visible = running != null, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.DesktopWindows, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.wd_engine_running, running?.name ?: ""), modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = onReturn) { Text(stringResource(R.string.wd_return_to_program)) }
                }
            }
            if (runtime != RuntimeInstaller.State.READY && device.supportsEngine) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = onInstall) { Text(stringResource(R.string.wd_install_engine)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProgramCard(p: Program, icon: java.io.File, onRun: (Program) -> Unit, onDetails: (Program) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onRun(p) }, onLongClick = { onDetails(p) }),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgramIcon(icon, 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.windowsPath, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { onDetails(p) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.wd_program_details)) }
            IconButton(onClick = { onRun(p) }) { Icon(Icons.Outlined.PlayArrow, stringResource(R.string.wd_run), tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentTile(p: Program, icon: java.io.File, onRun: (Program) -> Unit, onDetails: (Program) -> Unit) {
    Column(
        Modifier.width(88.dp).combinedClickable(onClick = { onRun(p) }, onLongClick = { onDetails(p) }).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProgramIcon(icon, 56.dp)
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.DesktopWindows, null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.wd_no_programs_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.wd_no_programs_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onAdd) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_add_program)) }
    }
}
