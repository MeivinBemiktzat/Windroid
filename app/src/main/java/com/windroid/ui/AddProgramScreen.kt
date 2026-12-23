package com.windroid.ui

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.windroid.programs.InstallerType
import com.windroid.programs.PeInfo
import com.windroid.programs.PeKind
import com.windroid.programs.PeSubsystem
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProgramScreen(
    pending: PendingAdd,
    manager: ProgramManager,
    onChoose: (String) -> Unit,
    onBack: () -> Unit,
    onAdded: (Program, addToAppList: Boolean, icon: Bitmap?) -> Unit,
) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.wd_add_program)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
        )
    }) { padding ->
        val source = pending.source
        if (source == null) {
            ChooseExecutable(pending.candidates, onChoose, Modifier.padding(padding))
        } else {
            AnalyzeAndAdd(source, manager, onAdded, Modifier.padding(padding))
        }
    }
}

@Composable
private fun ChooseExecutable(candidates: List<String>, onChoose: (String) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxSize()) {
        Text(
            stringResource(if (candidates.isEmpty()) R.string.wd_no_exe_in_folder else R.string.wd_choose_exe_in_folder),
            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp),
        )
        LazyColumn {
            items(candidates) { path ->
                ListItem(
                    headlineContent = { Text(path.substringAfterLast('/')) },
                    supportingContent = { Text(path) },
                    leadingContent = { Icon(Icons.Outlined.InsertDriveFile, null) },
                    modifier = Modifier.clickable { onChoose(path) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun AnalyzeAndAdd(source: ProgramManager.Source, manager: ProgramManager, onAdded: (Program, Boolean, Bitmap?) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember(source) { mutableStateOf<PeInfo?>(null) }
    var fileName by remember(source) { mutableStateOf("") }
    var icon by remember(source) { mutableStateOf<Bitmap?>(null) }
    var name by remember(source) { mutableStateOf("") }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var trusted by remember(source) { mutableStateOf(false) }
    var addToAppList by remember(source) { mutableStateOf(true) }
    var adding by remember(source) { mutableStateOf(false) }
    var progress by remember(source) { mutableIntStateOf(0) }
    var showImports by remember(source) { mutableStateOf(false) }

    LaunchedEffect(source) {
        val result = withContext(Dispatchers.IO) { runCatching { manager.analyze(source) } }
        result.onSuccess { (pe, file) ->
            info = pe; fileName = file
            // A name no other program has, so the library never shows two identical entries.
            val existing = withContext(Dispatchers.IO) { manager.repository.all().map { it.name } }
            val suggested = pe.displayName(file).trim().take(com.windroid.programs.Library.MAX_NAME)
            name = if (existing.any { it.trim().equals(suggested, ignoreCase = true) }) com.windroid.programs.Library.copyName(suggested, existing) else suggested
            icon = withContext(Dispatchers.IO) { manager.decodeIcon(pe) }
        }.onFailure { error = context.getString(R.string.wd_add_failed, context.getString(R.string.wd_reason_copy)) }
    }

    val pe = info
    if (pe == null) {
        Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            else { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text(stringResource(R.string.wd_analyzing)) }
        }
        return
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgramIcon(null, 64.dp, icon?.asImageBitmap())
                Spacer(Modifier.width(16.dp))
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text(stringResource(R.string.wd_program_name)) }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.wd_file_name), fileName)
                    InfoRow(stringResource(R.string.wd_architecture), pe.arch.label)
                    InfoRow(stringResource(R.string.wd_kind), when {
                        pe.kind == PeKind.MSI -> stringResource(R.string.wd_kind_msi)
                        pe.installer != InstallerType.NONE -> stringResource(R.string.wd_kind_installer, pe.installer.name.lowercase().replace('_', ' '))
                        pe.subsystem == PeSubsystem.CONSOLE -> stringResource(R.string.wd_kind_console)
                        else -> stringResource(R.string.wd_kind_gui)
                    })
                    InfoRow(stringResource(R.string.wd_dotnet), stringResource(if (pe.isDotNet) R.string.wd_yes else R.string.wd_no))
                    pe.companyName?.let { InfoRow(stringResource(R.string.wd_publisher), it) }
                    pe.fileVersion?.let { InfoRow(stringResource(R.string.wd_version), it) }
                    if (pe.imports.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().clickable { showImports = !showImports }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${stringResource(R.string.wd_dependencies)} (${pe.imports.size})", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(if (showImports) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                        }
                        if (showImports) Text(pe.imports.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SectionTitle(stringResource(R.string.wd_compatibility))
            val notes = pe.compatibilityNotes()
            if (notes.isEmpty()) Text(stringResource(R.string.wd_compat_ok), style = MaterialTheme.typography.bodyMedium)
            notes.forEach { CompatNoteRow(it) }

            if (pe.isRunnable) {
                Spacer(Modifier.height(12.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.GppMaybe, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.wd_unknown_source_title), fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.wd_unknown_source_body), style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.fillMaxWidth().clickable { trusted = !trusted }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = trusted, onCheckedChange = { trusted = it })
                            Text(stringResource(R.string.wd_i_trust))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { addToAppList = !addToAppList }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = addToAppList, onCheckedChange = { addToAppList = it })
                    Text(stringResource(R.string.wd_add_to_app_list))
                }
                Spacer(Modifier.height(12.dp))
                if (adding) {
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.wd_adding, progress))
                } else {
                    Button(
                        enabled = trusted && name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            adding = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching { manager.add(source, pe, name, icon) { progress = it } }
                                }
                                adding = false
                                result.onSuccess { p ->
                                    manager.repository.update(p.id) { it.copy(trustConfirmed = true) }
                                    withContext(Dispatchers.IO) { PendingAdd.clearZipCache(context) }
                                    onAdded(p, addToAppList, icon)
                                }.onFailure { e ->
                                    val reason = when ((e as? ProgramManager.AddException)?.reason) {
                                        ProgramManager.AddException.Reason.NOT_A_PROGRAM -> R.string.wd_reason_not_program
                                        ProgramManager.AddException.Reason.NO_SPACE -> R.string.wd_reason_no_space
                                        ProgramManager.AddException.Reason.ENVIRONMENT_FAILED -> R.string.wd_reason_env
                                        else -> R.string.wd_reason_copy
                                    }
                                    error = context.getString(R.string.wd_add_failed, context.getString(reason))
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.wd_add_to_library)) }
                }
                error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
