package com.windroid.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.windroid.core.AppLock
import com.windroid.core.Box64Choice
import com.windroid.core.DllMode
import com.windroid.core.DllOverride
import com.windroid.core.ProgramPrefs
import com.windroid.core.TimeLimits
import com.windroid.core.WindowsVersion
import com.windroid.engine.EngineSession
import com.windroid.engine.EnvironmentReset
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LIMIT_CHOICES = listOf(0, 30, 60, 90, 120, 180)

@Composable
private fun windowsName(v: WindowsVersion): String = when (v) {
    WindowsVersion.DEFAULT -> stringResource(R.string.wd_set_winver_default)
    WindowsVersion.WIN11 -> "Windows 11"
    WindowsVersion.WIN10 -> "Windows 10"
    WindowsVersion.WIN81 -> "Windows 8.1"
    WindowsVersion.WIN7 -> "Windows 7"
    WindowsVersion.XP -> "Windows XP"
}

@Composable
private fun dllModeName(m: DllMode): String = stringResource(when (m) {
    DllMode.NATIVE_THEN_BUILTIN -> R.string.wd_set_dll_native_builtin
    DllMode.BUILTIN_THEN_NATIVE -> R.string.wd_set_dll_builtin_native
    DllMode.NATIVE -> R.string.wd_set_dll_native
    DllMode.BUILTIN -> R.string.wd_set_dll_builtin
    DllMode.DISABLED -> R.string.wd_set_dll_disabled
})

@Composable
private fun box64Name(b: Box64Choice): String = stringResource(when (b) {
    Box64Choice.DEFAULT -> R.string.wd_set_box64_fast
    Box64Choice.BALANCED -> R.string.wd_set_box64_balanced
    Box64Choice.COMPATIBLE -> R.string.wd_set_box64_compatible
    Box64Choice.STABLE -> R.string.wd_set_box64_stable
})

/**
 * Per-program: lock and daily time (guarded by the PIN when one is set), advanced engine settings
 * (applied at the next start by engine/ProgramTweaks), and the two resets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramAdvancedSection(program: Program, manager: ProgramManager, onSave: (Program) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prefs by remember(program.id) { mutableStateOf(ProgramPrefs.load(context, program.id)) }
    fun update(change: (ProgramPrefs) -> ProgramPrefs) {
        val next = change(prefs)
        prefs = next
        scope.launch(Dispatchers.IO) { ProgramPrefs.save(context, program.id, next) }
    }
    val guard = rememberPinGuard()
    var usageVersion by remember { mutableIntStateOf(0) }
    val usedMs = produceState(0L, program.id, usageVersion) { value = withContext(Dispatchers.IO) { TimeLimits.usedTodayMillis(context, program.id) } }.value
    var askNewPin by remember { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(!prefs.isDefault && (prefs.windowsVersion != WindowsVersion.DEFAULT || prefs.envVars.isNotEmpty() || prefs.dllOverrides.isNotEmpty() || prefs.cpuCores > 0 || prefs.box64 != Box64Choice.DEFAULT)) }
    var editEnv by remember { mutableStateOf(false) }
    var confirmResetSettings by remember { mutableStateOf(false) }
    var confirmResetEnv by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }

    // ---- lock and daily time
    SectionTitle(stringResource(R.string.wd_set_prog_family))
    Text(stringResource(R.string.wd_set_prog_family_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SettingSwitch(Icons.Outlined.Lock, stringResource(R.string.wd_set_prog_lock), stringResource(R.string.wd_set_prog_lock_desc), prefs.locked) { on ->
        when {
            !AppLock.hasPin(context) && on -> askNewPin = true
            on -> update { it.copy(locked = true) }
            else -> guard.protect { update { it.copy(locked = false) } }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Icon(Icons.Outlined.Timer, null); Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.wd_set_prog_limit), style = MaterialTheme.typography.labelLarge)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LIMIT_CHOICES.forEach { m ->
            FilterChip(selected = prefs.dailyLimitMinutes == m, onClick = {
                if (prefs.dailyLimitMinutes != m) guard.protect { update { it.copy(dailyLimitMinutes = m) } }
            }, label = { Text(if (m == 0) stringResource(R.string.wd_set_prog_limit_none) else stringResource(R.string.wd_set_minutes_short, TimeLimits.formatMinutes(m))) })
        }
    }
    val usedMinutes = (usedMs / 60_000).toInt()
    val left = TimeLimits.remaining(prefs.dailyLimitMinutes, usedMs)
    Text(
        if (left == null) stringResource(R.string.wd_set_prog_used_today, TimeLimits.formatMinutes(usedMinutes))
        else stringResource(R.string.wd_set_prog_used_left, TimeLimits.formatMinutes(usedMinutes), TimeLimits.formatMinutes(left)),
        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp),
        color = if (left == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    if (usedMs > 0) TextButton(onClick = { guard.protect { TimeLimits.resetToday(context, program.id); usageVersion++ } }) {
        Text(stringResource(R.string.wd_set_prog_reset_today))
    }

    // ---- advanced
    Spacer(Modifier.height(8.dp))
    val stateText = stringResource(if (showAdvanced) R.string.wd_set_expanded else R.string.wd_set_collapsed)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { showAdvanced = !showAdvanced }.semantics { stateDescription = stateText }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle(stringResource(R.string.wd_set_prog_advanced), Modifier.weight(1f))
        Icon(if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
    }
    if (showAdvanced) {
        Text(stringResource(R.string.wd_set_prog_advanced_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SubLabel(stringResource(R.string.wd_set_winver))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WindowsVersion.entries.forEach { v -> FilterChip(selected = prefs.windowsVersion == v, onClick = { update { it.copy(windowsVersion = v) } }, label = { Text(windowsName(v)) }) }
        }
        Hint(stringResource(R.string.wd_set_winver_desc))

        SubLabel(stringResource(R.string.wd_set_box64))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box64Choice.entries.forEach { b -> FilterChip(selected = prefs.box64 == b, onClick = { update { it.copy(box64 = b) } }, label = { Text(box64Name(b)) }) }
        }
        Hint(stringResource(R.string.wd_set_box64_desc))

        val total = Runtime.getRuntime().availableProcessors()
        SubLabel(stringResource(R.string.wd_set_cpu))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(0) + listOf(1, 2, 4, 6).filter { it < total }).forEach { n ->
                FilterChip(selected = prefs.cpuCores == n || (n == 0 && prefs.cpuCores >= total), onClick = { update { it.copy(cpuCores = n) } },
                    label = { Text(if (n == 0) stringResource(R.string.wd_set_cpu_all, total) else n.toString()) })
            }
        }
        Hint(stringResource(R.string.wd_set_cpu_desc))

        SubLabel(stringResource(R.string.wd_set_env))
        if (prefs.envVars.isEmpty()) Hint(stringResource(R.string.wd_set_env_none))
        else prefs.envVars.forEach { (k, v) -> Text("$k=$v", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)) }
        OutlinedButton(onClick = { editEnv = true }) { Text(stringResource(R.string.wd_set_env_edit)) }

        SubLabel(stringResource(R.string.wd_set_dll))
        Hint(stringResource(R.string.wd_set_dll_desc))
        DllOverridesEditor(prefs.dllOverrides) { list -> update { it.copy(dllOverrides = list) } }

        Hint(stringResource(R.string.wd_set_next_start))
    }

    // ---- resets
    SectionTitle(stringResource(R.string.wd_set_prog_reset_section))
    SettingAction(Icons.Outlined.SettingsBackupRestore, stringResource(R.string.wd_set_prog_reset_settings), stringResource(R.string.wd_set_prog_reset_settings_desc)) { confirmResetSettings = true }
    SettingAction(Icons.Outlined.RestartAlt, stringResource(R.string.wd_set_prog_reset_env), stringResource(R.string.wd_set_prog_reset_env_desc)) { confirmResetEnv = true }
    if (working) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))

    if (askNewPin) SetPinDialog(onDismiss = { askNewPin = false }) { pin ->
        AppLock.setPin(context, pin); askNewPin = false
        update { it.copy(locked = true) }
        Toast.makeText(context, R.string.wd_set_pin_saved, Toast.LENGTH_SHORT).show()
    }
    if (editEnv) EnvVarsDialog(prefs.envVars, onDismiss = { editEnv = false }) { vars -> update { it.copy(envVars = vars) }; editEnv = false }
    if (confirmResetSettings) AlertDialog(
        onDismissRequest = { confirmResetSettings = false },
        title = { Text(stringResource(R.string.wd_set_prog_reset_settings)) },
        text = { Text(stringResource(R.string.wd_set_prog_reset_settings_confirm)) },
        confirmButton = {
            TextButton(onClick = {
                confirmResetSettings = false
                guard.protect {
                    // Keeps the lock and the time limit (family settings), the presets, file types and components.
                    update { ProgramPrefs(locked = it.locked, dailyLimitMinutes = it.dailyLimitMinutes) }
                    onSave(program.copy(
                        arguments = "", screenSize = "native", graphicsMode = com.windroid.programs.GraphicsMode.AUTO, hebrewLocale = true,
                        fitWindows = true, maximizeWindow = true, orientation = Program.ORIENTATION_LANDSCAPE, gamepadMode = Program.GAMEPAD_XINPUT,
                        keyButtons = emptyList(),
                    ))
                    Toast.makeText(context, R.string.wd_set_prog_reset_done, Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.wd_set_reset)) }
        },
        dismissButton = { TextButton(onClick = { confirmResetSettings = false }) { Text(stringResource(R.string.wd_cancel)) } },
    )
    if (confirmResetEnv) AlertDialog(
        onDismissRequest = { confirmResetEnv = false },
        title = { Text(stringResource(R.string.wd_set_prog_reset_env)) },
        text = { Text(stringResource(R.string.wd_set_prog_reset_env_confirm, program.name)) },
        confirmButton = {
            TextButton(onClick = {
                confirmResetEnv = false
                guard.protect {
                    scope.launch {
                        val running = withContext(Dispatchers.IO) { EngineSession.running(context) }
                        if (running != null) {
                            Toast.makeText(context, context.getString(R.string.wd_set_close_program_first, running.name), Toast.LENGTH_LONG).show(); return@launch
                        }
                        working = true
                        val ok = withContext(Dispatchers.IO) { manager.container(program)?.let { runCatching { EnvironmentReset.reset(context, it) }.getOrDefault(false) } ?: false }
                        working = false
                        Toast.makeText(context, if (ok) R.string.wd_set_prog_reset_env_done else R.string.wd_operation_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }) { Text(stringResource(R.string.wd_set_reset), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmResetEnv = false }) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

@Composable
private fun SubLabel(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** NAME=value lines; lines that cannot be used are pointed out instead of being dropped silently. */
@Composable
private fun EnvVarsDialog(current: List<Pair<String, String>>, onDismiss: () -> Unit, onSave: (List<Pair<String, String>>) -> Unit) {
    var text by rememberSaveable { mutableStateOf(ProgramPrefs.formatEnvLines(current)) }
    val (vars, bad) = remember(text) { ProgramPrefs.parseEnvLines(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wd_set_env)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.wd_set_env_help), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(4000) }, minLines = 4,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                    placeholder = { Text("DXVK_HUD=fps", style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)) },
                    isError = bad.isNotEmpty(),
                    supportingText = if (bad.isNotEmpty()) { { Text(stringResource(R.string.wd_set_env_bad_lines, bad.joinToString(", "))) } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = bad.isEmpty(), onClick = { onSave(vars) }) { Text(stringResource(R.string.wd_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

/** One row per DLL (name + how it loads), and a field to add another. */
@Composable
private fun DllOverridesEditor(list: List<DllOverride>, onChange: (List<DllOverride>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    list.forEach { o ->
        var menu by remember(o.name) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(o.name + ".dll", style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr), modifier = Modifier.weight(1f))
            androidx.compose.foundation.layout.Box {
                TextButton(onClick = { menu = true }) { Text(dllModeName(o.mode)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DllMode.entries.forEach { m ->
                        DropdownMenuItem(text = { Text(dllModeName(m)) }, onClick = {
                            menu = false
                            onChange(list.map { if (it.name == o.name) it.copy(mode = m) else it })
                        })
                    }
                }
            }
            IconButton(onClick = { onChange(list.filter { it.name != o.name }) }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.wd_delete)) }
        }
    }
    fun add() {
        val n = ProgramPrefs.normalizeDllName(name)
        if (n == null) { invalid = true; return }
        if (list.none { it.name == n } && list.size < 40) onChange(list + DllOverride(n, DllMode.NATIVE_THEN_BUILTIN))
        name = ""; invalid = false
    }
    OutlinedTextField(
        value = name, onValueChange = { name = it.take(64); invalid = false }, singleLine = true,
        placeholder = { Text("d3d9.dll") }, isError = invalid,
        supportingText = if (invalid) { { Text(stringResource(R.string.wd_invalid_value)) } } else null,
        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
        trailingIcon = { if (name.isNotBlank()) IconButton(onClick = ::add) { Icon(Icons.Outlined.Add, stringResource(R.string.wd_add)) } },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Under the Run button: "locked" and today's time left, when the program has them. */
@Composable
fun ProgramGateStatus(program: Program) {
    val context = LocalContext.current
    val info = produceState<Pair<Boolean, Int?>?>(null, program.id, program.lastLaunchedAt) {
        value = withContext(Dispatchers.IO) { (ProgramPrefs.load(context, program.id).locked && AppLock.hasPin(context)) to TimeLimits.remainingMinutes(context, program.id) }
    }.value ?: return
    val (locked, left) = info
    if (!locked && left == null) return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        if (locked) {
            Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.wd_set_prog_locked_short), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
        }
        if (left != null) {
            Icon(Icons.Outlined.Timer, null, tint = if (left == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.wd_set_prog_left_today, TimeLimits.formatMinutes(left)), style = MaterialTheme.typography.bodySmall,
                color = if (left == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
