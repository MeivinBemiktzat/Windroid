package com.windroid.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.windroid.engine.Components
import com.windroid.engine.ProblemDetector
import com.windroid.engine.RunReport
import com.windroid.engine.input.KeyCombo
import com.windroid.programs.LaunchPreset
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Name shown for a Windows component. */
@Composable
fun componentLabel(id: String): String = stringResource(when (id) {
    Components.DOTNET -> R.string.wd_component_dotnet
    "directshow" -> R.string.wd_component_directshow
    "directplay" -> R.string.wd_component_directplay
    "vcrun2005" -> R.string.wd_component_vcrun2005
    else -> R.string.wd_component_other
}, id)

/** What went wrong in the program's last run, with a fix where Windroid has one. */
@Composable
fun ProblemsCard(program: Program, manager: ProgramManager, onSave: (Program) -> Unit, onRun: () -> Unit, onHelp: (String) -> Unit = {}) {
    val context = LocalContext.current
    var problems by remember(program.id) { mutableStateOf(RunReport.load(context, program.id)) }
    if (problems.isEmpty()) return
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<String?>(null) }
    val pickDlls = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                val root = manager.container(program)?.rootDir ?: return@withContext emptyList<String>()
                val tmp = File(context.cacheDir, "dlls").apply { deleteRecursively(); mkdirs() }
                val files = uris.mapNotNull { uri ->
                    val name = queryDisplayName(context, uri)?.takeIf { it.endsWith(".dll", true) } ?: return@mapNotNull null
                    File(tmp, File(name).name).also { f -> context.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } }
                }
                Components.addDlls(root, files).also { tmp.deleteRecursively() }
            }
            info = if (added.isEmpty()) context.getString(R.string.wd_dlls_none_added) else context.getString(R.string.wd_dlls_added, added.joinToString(", "))
            if (added.isNotEmpty()) { RunReport.clear(context, program.id); problems = emptyList() }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.wd_problems_title), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                IconButton(onClick = { RunReport.clear(context, program.id); problems = emptyList() }) { Icon(Icons.Outlined.Close, stringResource(R.string.wd_close)) }
            }
            for (p in problems) {
                Spacer(Modifier.height(8.dp))
                Text(problemText(p), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                val component = p.component
                when {
                    component != null && component !in program.components -> TextButton(onClick = {
                        onSave(program.copy(components = program.components + component))
                        RunReport.clear(context, program.id); problems = emptyList()
                        info = context.getString(R.string.wd_problem_fixed_component)
                    }) { Text(stringResource(R.string.wd_problem_enable, componentLabel(component))) }
                    p.kind == ProblemDetector.Kind.DLL_MISSING -> TextButton(onClick = { pickDlls.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.wd_problem_add_dlls)) }
                    p.kind == ProblemDetector.Kind.CRASHED && program.graphicsMode != com.windroid.programs.GraphicsMode.LITE -> TextButton(onClick = {
                        onSave(program.copy(graphicsMode = com.windroid.programs.GraphicsMode.LITE))
                        RunReport.clear(context, program.id); problems = emptyList()
                        info = context.getString(R.string.wd_problem_fixed_lite)
                    }) { Text(stringResource(R.string.wd_problem_try_lite)) }
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { onHelp(HelpTopics.NOT_OPENING) }) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.wd_set_help_not_opening_link), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
    info?.let { text ->
        AlertDialog(
            onDismissRequest = { info = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { info = null; onRun() }) { Text(stringResource(R.string.wd_run)) } },
            dismissButton = { TextButton(onClick = { info = null }) { Text(stringResource(R.string.wd_close)) } },
        )
    }
}

@Composable
private fun problemText(p: ProblemDetector.Problem): String = when (p.kind) {
    ProblemDetector.Kind.COMPONENT_MISSING -> stringResource(R.string.wd_problem_component, p.dll ?: "", componentLabel(p.component ?: ""))
    ProblemDetector.Kind.DOTNET_MISSING -> stringResource(R.string.wd_problem_dotnet)
    ProblemDetector.Kind.DLL_MISSING -> stringResource(R.string.wd_problem_dll, p.dll ?: "")
    ProblemDetector.Kind.BAD_IMAGE -> stringResource(R.string.wd_problem_bad_image)
    ProblemDetector.Kind.CRASHED -> stringResource(R.string.wd_problem_crashed)
    ProblemDetector.Kind.SKIPPED_WEBVIEW2 -> stringResource(R.string.wd_problem_webview2)
}

/** Components, window behaviour, orientation, controller, presets, file types and key buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramExtras(program: Program, manager: ProgramManager, onSave: (Program) -> Unit, onRunPreset: (String) -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }

    SwitchRow(stringResource(R.string.wd_fit_windows), stringResource(R.string.wd_fit_windows_desc), program.fitWindows) { onSave(program.copy(fitWindows = it)) }
    SwitchRow(stringResource(R.string.wd_maximize_window), stringResource(R.string.wd_maximize_window_desc), program.maximizeWindow) { onSave(program.copy(maximizeWindow = it)) }

    Label(stringResource(R.string.wd_orientation))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Program.ORIENTATIONS.forEach { o ->
            FilterChip(selected = program.orientation == o, onClick = { onSave(program.copy(orientation = o)) }, label = {
                Text(stringResource(when (o) {
                    Program.ORIENTATION_PORTRAIT -> R.string.wd_orientation_portrait
                    Program.ORIENTATION_AUTO -> R.string.wd_orientation_auto
                    else -> R.string.wd_orientation_landscape
                }))
            })
        }
    }

    Label(stringResource(R.string.wd_gamepad))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Program.GAMEPAD_MODES.forEach { m ->
            FilterChip(selected = program.gamepadMode == m, onClick = { onSave(program.copy(gamepadMode = m)) }, label = {
                Text(stringResource(when (m) {
                    Program.GAMEPAD_MOUSE -> R.string.wd_gamepad_mouse
                    Program.GAMEPAD_KEYS -> R.string.wd_gamepad_keys
                    else -> R.string.wd_gamepad_xinput
                }))
            })
        }
    }
    Text(stringResource(when (program.gamepadMode) {
        Program.GAMEPAD_MOUSE -> R.string.wd_gamepad_mouse_desc
        Program.GAMEPAD_KEYS -> R.string.wd_gamepad_keys_desc
        else -> R.string.wd_gamepad_xinput_desc
    }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    SectionTitle(stringResource(R.string.wd_components))
    Text(stringResource(R.string.wd_components_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Components.OPTIONAL.forEach { c ->
            FilterChip(selected = c in program.components, onClick = {
                onSave(program.copy(components = if (c in program.components) program.components - c else program.components + c))
            }, label = { Text(componentLabel(c)) })
        }
    }

    SectionTitle(stringResource(R.string.wd_presets))
    Text(stringResource(R.string.wd_presets_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    var editPreset by remember { mutableStateOf<LaunchPreset?>(null) }
    program.presets.forEach { preset ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { editPreset = preset }.padding(vertical = 6.dp)) {
                Text(preset.name, style = MaterialTheme.typography.bodyLarge)
                Text(preset.arguments, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { onRunPreset(preset.id) }) { Icon(Icons.Outlined.PlayArrow, stringResource(R.string.wd_run)) }
            IconButton(onClick = {
                if (!ProgramLauncher.pinPreset(context, manager, program, preset)) message = context.getString(R.string.pin_shortcut_not_supported)
            }) { Icon(Icons.Outlined.AddToHomeScreen, stringResource(R.string.wd_pin_home)) }
        }
    }
    OutlinedButton(onClick = { editPreset = LaunchPreset(Program.newId(), "", "") }) {
        Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_preset_add))
    }

    SectionTitle(stringResource(R.string.wd_file_types))
    Text(stringResource(R.string.wd_file_types_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TagEditor(
        items = program.fileTypes, placeholder = stringResource(R.string.wd_file_types_hint),
        normalize = { it.trim().trimStart('.', '*').lowercase().takeIf { t -> t.matches(Regex("[a-z0-9]{1,10}")) } },
        onChange = { onSave(program.copy(fileTypes = it)) },
    )

    SectionTitle(stringResource(R.string.wd_key_buttons))
    Text(stringResource(R.string.wd_key_buttons_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TagEditor(
        items = program.keyButtons, placeholder = stringResource(R.string.wd_key_buttons_hint),
        normalize = { KeyCombo.parse(it)?.label },
        suggestions = KeyCombo.COMMON,
        onChange = { onSave(program.copy(keyButtons = it)) },
    )

    editPreset?.let { preset ->
        var name by remember(preset.id) { mutableStateOf(preset.name) }
        var args by remember(preset.id) { mutableStateOf(preset.arguments) }
        val exists = program.presets.any { it.id == preset.id }
        AlertDialog(
            onDismissRequest = { editPreset = null },
            title = { Text(stringResource(R.string.wd_preset)) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.wd_preset_name)) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(args, { args = it.take(500) }, singleLine = true, label = { Text(stringResource(R.string.wd_arguments)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val updated = LaunchPreset(preset.id, name.trim(), args.trim())
                    onSave(program.copy(presets = if (exists) program.presets.map { if (it.id == preset.id) updated else it } else program.presets + updated))
                    editPreset = null
                }) { Text(stringResource(R.string.wd_ok)) }
            },
            dismissButton = {
                if (exists) TextButton(onClick = { onSave(program.copy(presets = program.presets.filter { it.id != preset.id })); editPreset = null }) {
                    Text(stringResource(R.string.wd_delete), color = MaterialTheme.colorScheme.error)
                } else TextButton(onClick = { editPreset = null }) { Text(stringResource(R.string.wd_cancel)) }
            },
        )
    }
    message?.let { text ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.wd_ok)) } })
    }
}

@Composable
private fun Label(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Removable chips plus a text field that adds one more (with optional ready-made suggestions). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagEditor(items: List<String>, placeholder: String, normalize: (String) -> String?, onChange: (List<String>) -> Unit, suggestions: List<String> = emptyList()) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    fun add(value: String) {
        val n = normalize(value)
        if (n == null) { invalid = true; return }
        invalid = false
        text = ""
        if (n !in items && items.size < 24) onChange(items + n)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            InputChip(selected = false, onClick = { onChange(items - item) }, label = { Text(item) },
                trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.wd_delete), Modifier.padding(0.dp)) })
        }
    }
    OutlinedTextField(
        value = text, onValueChange = { text = it.take(30); invalid = false }, singleLine = true,
        isError = invalid, placeholder = { Text(placeholder) }, modifier = Modifier.fillMaxWidth(),
        supportingText = if (invalid) { { Text(stringResource(R.string.wd_invalid_value)) } } else null,
        trailingIcon = { if (text.isNotBlank()) TextButton(onClick = { add(text) }) { Text(stringResource(R.string.wd_add)) } },
    )
    val left = suggestions.filter { normalize(it) !in items }
    if (left.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        left.take(12).forEach { s -> AssistChip(onClick = { add(s) }, label = { Text(s) }) }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: android.net.Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}.getOrNull()
