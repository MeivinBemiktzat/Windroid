package com.windroid.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.windroid.core.formatBytes
import com.windroid.programs.GraphicsMode
import com.windroid.programs.InstalledPrograms
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.winlator.R
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.InstallDesktop
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private val RESOLUTIONS = listOf("native", "1920x1080", "1280x720", "1024x768", "1024x576", "800x600")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProgramDetailsScreen(
    program: Program,
    manager: ProgramManager,
    inAppList: Boolean,
    onBack: () -> Unit,
    onRun: () -> Unit,
    onSave: (Program) -> Unit,
    onAddToAppList: () -> Unit,
    onRemoveFromAppList: () -> Unit,
    onPinShortcut: () -> Unit,
    onOpenFiles: () -> Unit,
    onDelete: () -> Unit,
    onSetupCompleted: (Program) -> Unit = {},
    onRunPreset: (String) -> Unit = {},
    onHelp: (topic: String) -> Unit = {},
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var args by remember(program.id) { mutableStateOf(program.arguments) }
    val envSize = produceState(0L, program.id) { value = withContext(Dispatchers.IO) { manager.environmentSize(program) } }.value

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.wd_program_details)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgramIcon(manager.repository.iconFile(program.id), 72.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(program.name, style = MaterialTheme.typography.titleLarge.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content), fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { heading() })
                        Text(program.windowsPath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(16.dp))
                if (program.setupPending) {
                    SetupCard(program, manager, onRun, onSetupCompleted)
                }
                else Button(onClick = onRun, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_run)) }
                ProgramGateStatus(program)
                if (!program.setupPending) ProblemsCard(program, manager, onSave, onRun, onHelp)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inAppList) OutlinedButton(onClick = onRemoveFromAppList) { Icon(Icons.Outlined.Apps, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_remove_app_entry)) }
                    else OutlinedButton(onClick = onAddToAppList) { Icon(Icons.Outlined.Apps, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_add_app_entry)) }
                    OutlinedButton(onClick = onPinShortcut) { Icon(Icons.Outlined.AddToHomeScreen, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_pin_home)) }
                    OutlinedButton(onClick = onOpenFiles) { Icon(Icons.Outlined.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_open_files)) }
                }
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        InfoRow(stringResource(R.string.wd_architecture), program.arch.label)
                        program.publisher?.let { InfoRow(stringResource(R.string.wd_publisher), it) }
                        program.version?.let { InfoRow(stringResource(R.string.wd_version), it) }
                        InfoRow(stringResource(R.string.wd_last_run), if (program.lastLaunchedAt == 0L) stringResource(R.string.wd_never) else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(program.lastLaunchedAt)))
                        InfoRow(stringResource(R.string.wd_environment_size), formatBytes(envSize))
                        InfoRow(stringResource(R.string.wd_app_list_entry), stringResource(if (inAppList) R.string.wd_yes else R.string.wd_no))
                    }
                }
                if (!program.setupPending) ProgramSessionCard(program.id)
                Spacer(Modifier.height(8.dp))
                SectionTitle(stringResource(R.string.wd_program_settings))
                Text(stringResource(R.string.wd_resolution), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RESOLUTIONS.forEach { r ->
                        FilterChip(selected = program.screenSize == r, onClick = { onSave(program.copy(screenSize = r)) },
                            label = { Text(if (r == "native") stringResource(R.string.wd_resolution_native) else r) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.wd_graphics_mode), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GraphicsMode.entries.forEach { m ->
                        FilterChip(selected = program.graphicsMode == m, onClick = { onSave(program.copy(graphicsMode = m)) }, label = {
                            Text(stringResource(when (m) {
                                GraphicsMode.AUTO -> R.string.wd_graphics_auto
                                GraphicsMode.LITE -> R.string.wd_graphics_lite
                                GraphicsMode.PERFORMANCE -> R.string.wd_graphics_performance
                            }))
                        })
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { onSave(program.copy(hebrewLocale = !program.hebrewLocale)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.wd_hebrew_locale), modifier = Modifier.weight(1f))
                    Switch(checked = program.hebrewLocale, onCheckedChange = { onSave(program.copy(hebrewLocale = it)) })
                }
                OutlinedTextField(
                    value = args, onValueChange = { args = it.take(500) }, singleLine = true,
                    label = { Text(stringResource(R.string.wd_arguments)) }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { if (args != program.arguments) TextButton(onClick = { onSave(program.copy(arguments = args)) }) { Text(stringResource(R.string.wd_ok)) } },
                )
                if (!program.setupPending) ProgramExtras(program, manager, onSave, onRunPreset)
                ProgramAdvancedSection(program, manager, onSave)
                Spacer(Modifier.height(20.dp))
                OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.wd_delete_program), color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.wd_delete_program)) },
            text = { Text(stringResource(R.string.wd_delete_program_confirm, program.name)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.wd_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.wd_cancel)) } },
        )
    }
}

/** Installer entries: run the installer, then pick the program it installed (InstalledPrograms). */
@Composable
private fun SetupCard(program: Program, manager: ProgramManager, onRun: () -> Unit, onCompleted: (Program) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<InstalledPrograms.Candidate>?>(null) }
    var chosen by remember { mutableStateOf<InstalledPrograms.Candidate?>(null) }
    var error by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(androidx.compose.material.icons.Icons.Outlined.InstallDesktop, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.wd_installer_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.wd_installer_body), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onRun, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_installer_run))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                picking = true; candidates = null; chosen = null; error = false
                scope.launch { candidates = withContext(Dispatchers.IO) { manager.installedCandidates(program) }; chosen = candidates?.firstOrNull() }
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(androidx.compose.material.icons.Icons.Outlined.CheckCircle, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_installer_pick))
            }
        }
    }
    if (picking) {
        val list = candidates
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.wd_installer_pick_title)) },
            text = {
                when {
                    list == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.wd_installer_searching))
                    }
                    list.isEmpty() -> Text(stringResource(R.string.wd_installer_none))
                    else -> Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        if (error) Text(stringResource(R.string.wd_installer_failed), color = MaterialTheme.colorScheme.error)
                        list.forEach { c ->
                            Row(Modifier.fillMaxWidth().clickable { chosen = c }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.RadioButton(selected = chosen == c, onClick = { chosen = c })
                                Column(Modifier.weight(1f)) {
                                    Text(c.label, style = MaterialTheme.typography.bodyLarge.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                                    Text(c.windowsPath, style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                    if (c.fromShortcut) Text(stringResource(R.string.wd_installer_shortcut), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = chosen != null, onClick = {
                    val c = chosen ?: return@TextButton
                    scope.launch {
                        val updated = withContext(Dispatchers.IO) { runCatching { manager.completeSetup(program, c) }.getOrNull() }
                        if (updated == null) error = true else { picking = false; onCompleted(updated) }
                    }
                }) { Text(stringResource(R.string.wd_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.wd_cancel)) } },
        )
    }
}
