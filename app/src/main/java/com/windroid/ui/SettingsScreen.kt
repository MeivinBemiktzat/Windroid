package com.windroid.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.windroid.core.AppLock
import com.windroid.core.DeviceInfo
import com.windroid.core.Diagnostics
import com.windroid.core.EngineVersions
import com.windroid.core.StorageInfo
import com.windroid.core.formatBytes
import com.windroid.engine.DesktopWallpaper
import com.windroid.engine.EngineIntegrity
import com.windroid.engine.EngineSession
import com.windroid.engine.WindowStyle
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One searchable setting: [keywords] are the visible texts (title, description, options). */
private class SettingItem(val keywords: String, val content: @Composable () -> Unit)
private class SettingSection(val title: String, val description: String?, val items: List<SettingItem>)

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
    onHelp: () -> Unit = {},
    onAbout: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var logs by remember { mutableStateOf(prefs.getBoolean("enable_wine_debug", false)) }
    var touchMoves by remember { mutableStateOf(prefs.getBoolean("move_cursor_to_touchpoint", true)) }
    val appearance by remember { AppearanceStore.state(context) }.collectAsState()
    var confirmReinstall by rememberSaveable { mutableStateOf(false) }
    var showIntegrity by rememberSaveable { mutableStateOf(false) }
    var lockVersion by remember { mutableIntStateOf(0) } // bumps to re-read AppLock after a change
    var pinDialog by rememberSaveable { mutableStateOf<String?>(null) } // "set", "verify-change", "verify-remove"
    var busyText by remember { mutableStateOf<String?>(null) }
    var storageVersion by remember { mutableIntStateOf(0) }
    val storage = produceState<StorageInfo.Usage?>(null, storageVersion) { value = withContext(Dispatchers.IO) { runCatching { StorageInfo.measure(context) }.getOrNull() } }.value

    fun toast(res: Int, vararg args: Any) = Toast.makeText(context, context.getString(res, *args), Toast.LENGTH_SHORT).show()

    val hasPin = remember(lockVersion) { AppLock.hasPin(context) }
    val appLock = remember(lockVersion) { AppLock.appLockEnabled(context) }
    val deviceCred = remember(lockVersion) { AppLock.useDeviceCredential(context) }
    val deviceSecure = remember { AppLock.deviceSecure(context) }
    val relock = remember(lockVersion) { AppLock.relockDelaySec(context) }

    // ---- the sections (built each time so the search sees the current language)
    val sGeneral = SettingSection(stringResource(R.string.wd_language), null, listOf(
        SettingItem(stringResource(R.string.wd_language) + stringResource(R.string.wd_lang_hebrew) + stringResource(R.string.wd_lang_english)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = hebrew, onClick = { onLanguage(true) }, label = { Text(stringResource(R.string.wd_lang_hebrew)) })
                FilterChip(selected = !hebrew, onClick = { onLanguage(false) }, label = { Text(stringResource(R.string.wd_lang_english)) })
            }
        },
    ))

    val themeNames = ThemeChoice.entries.associateWith { stringResource(when (it) { ThemeChoice.LIGHT -> R.string.wd_theme_light; ThemeChoice.DARK -> R.string.wd_theme_dark; ThemeChoice.SYSTEM -> R.string.wd_theme_system }) }
    val accentNames = AccentColor.entries.associateWith { stringResource(accentName(it)) }
    val sAppearance = SettingSection(stringResource(R.string.wd_set_section_appearance), stringResource(R.string.wd_set_section_appearance_desc), listOf(
        SettingItem(stringResource(R.string.wd_theme) + themeNames.values.joinToString()) {
            Label(stringResource(R.string.wd_theme))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChoice.entries.forEach { t -> FilterChip(selected = theme == t, onClick = { onTheme(t) }, label = { Text(themeNames.getValue(t)) }) }
            }
        },
        SettingItem(stringResource(R.string.wd_set_accent) + accentNames.values.joinToString()) {
            Label(stringResource(R.string.wd_set_accent))
            AccentPicker(appearance.accent, accentNames) { a -> AppearanceStore.update(context) { it.copy(accent = a) } }
        },
        SettingItem(stringResource(R.string.wd_set_pure_black) + stringResource(R.string.wd_set_pure_black_desc)) {
            SettingSwitch(Icons.Outlined.DarkMode, stringResource(R.string.wd_set_pure_black), stringResource(R.string.wd_set_pure_black_desc), appearance.pureBlack) { v ->
                AppearanceStore.update(context) { it.copy(pureBlack = v) }
                if (v && theme == ThemeChoice.LIGHT) onTheme(ThemeChoice.DARK)
            }
        },
        SettingItem(stringResource(R.string.wd_set_appearance_reset) + stringResource(R.string.wd_set_appearance_reset_desc)) {
            if (appearance != Appearance()) SettingAction(Icons.Outlined.Refresh, stringResource(R.string.wd_set_appearance_reset), stringResource(R.string.wd_set_appearance_reset_desc)) {
                AppearanceStore.update(context) { Appearance() }
            }
        },
    ))

    val textNames = TextSize.entries.associateWith { stringResource(when (it) { TextSize.NORMAL -> R.string.wd_set_text_normal; TextSize.LARGE -> R.string.wd_set_text_large; TextSize.LARGER -> R.string.wd_set_text_larger }) }
    val sAccess = SettingSection(stringResource(R.string.wd_set_section_access), stringResource(R.string.wd_set_section_access_desc), listOf(
        SettingItem(stringResource(R.string.wd_set_text_size) + textNames.values.joinToString()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.Outlined.TextFields, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.wd_set_text_size), style = MaterialTheme.typography.labelLarge)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextSize.entries.forEach { t -> FilterChip(selected = appearance.textSize == t, onClick = { AppearanceStore.update(context) { it.copy(textSize = t) } }, label = { Text(textNames.getValue(t)) }) }
            }
        },
        SettingItem(stringResource(R.string.wd_set_large_touch) + stringResource(R.string.wd_set_large_touch_desc)) {
            SettingSwitch(Icons.Outlined.TouchApp, stringResource(R.string.wd_set_large_touch), stringResource(R.string.wd_set_large_touch_desc), appearance.largeTouch) { v -> AppearanceStore.update(context) { it.copy(largeTouch = v) } }
        },
        SettingItem(stringResource(R.string.wd_set_high_contrast) + stringResource(R.string.wd_set_high_contrast_desc)) {
            SettingSwitch(Icons.Outlined.Contrast, stringResource(R.string.wd_set_high_contrast), stringResource(R.string.wd_set_high_contrast_desc), appearance.highContrast) { v -> AppearanceStore.update(context) { it.copy(highContrast = v) } }
        },
    ))

    val sDesktop = SettingSection(stringResource(R.string.wd_desktop), null, listOf(
        SettingItem(stringResource(R.string.wd_desktop) + stringResource(R.string.wd_desktop_desc) + stringResource(R.string.wd_wallpaper_own)) { WallpaperPicker() },
        SettingItem(stringResource(R.string.wd_window_colors) + stringResource(R.string.wd_window_frames) + stringResource(R.string.wd_window_style_note)) { WindowStylePicker() },
    ))

    val sControls = SettingSection(stringResource(R.string.wd_controls), null, listOf(
        SettingItem(stringResource(R.string.wd_touch_moves_cursor) + stringResource(R.string.wd_touch_moves_cursor_desc)) {
            SettingSwitch(Icons.Outlined.TouchApp, stringResource(R.string.wd_touch_moves_cursor), stringResource(R.string.wd_touch_moves_cursor_desc), touchMoves) {
                touchMoves = it; prefs.edit().putBoolean("move_cursor_to_touchpoint", it).apply()
            }
        },
    ))

    val delayNames = AppLock.RELOCK_DELAYS.associateWith { sec ->
        when {
            sec < 60 -> stringResource(R.string.wd_set_relock_now)
            sec < 3600 -> stringResource(R.string.wd_set_relock_minutes, sec / 60)
            else -> stringResource(R.string.wd_set_relock_minutes, sec / 60)
        }
    }
    val sLock = SettingSection(stringResource(R.string.wd_set_section_lock), stringResource(R.string.wd_set_section_lock_desc), listOfNotNull(
        SettingItem(stringResource(R.string.wd_set_pin) + stringResource(R.string.wd_set_pin_desc)) {
            SettingAction(Icons.Outlined.Password, stringResource(if (hasPin) R.string.wd_set_pin_change else R.string.wd_set_pin_create),
                stringResource(if (hasPin) R.string.wd_set_pin_on_desc else R.string.wd_set_pin_desc)) { pinDialog = if (hasPin) "verify-change" else "set" }
            if (hasPin) SettingAction(Icons.Outlined.LockOpen, stringResource(R.string.wd_set_pin_remove), stringResource(R.string.wd_set_pin_remove_desc)) { pinDialog = "verify-remove" }
        },
        SettingItem(stringResource(R.string.wd_set_app_lock) + stringResource(R.string.wd_set_app_lock_desc)) {
            SettingSwitch(Icons.Outlined.Lock, stringResource(R.string.wd_set_app_lock), stringResource(if (hasPin) R.string.wd_set_app_lock_desc else R.string.wd_set_needs_pin), appLock, enabled = hasPin) {
                AppLock.setAppLock(context, it); lockVersion++
            }
        },
        if (deviceSecure) SettingItem(stringResource(R.string.wd_set_lock_use_device) + stringResource(R.string.wd_set_device_cred_desc)) {
            SettingSwitch(Icons.Outlined.Fingerprint, stringResource(R.string.wd_set_lock_use_device), stringResource(R.string.wd_set_device_cred_desc), deviceCred, enabled = hasPin) {
                AppLock.setUseDeviceCredential(context, it); lockVersion++
            }
        } else null,
        SettingItem(stringResource(R.string.wd_set_relock) + delayNames.values.joinToString()) {
            Label(stringResource(R.string.wd_set_relock))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLock.RELOCK_DELAYS.forEach { d ->
                    FilterChip(selected = relock == d, enabled = appLock, onClick = { AppLock.setRelockDelaySec(context, d); lockVersion++ }, label = { Text(delayNames.getValue(d)) })
                }
            }
            Text(stringResource(R.string.wd_set_lock_program_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        },
    ))

    val sEngine = SettingSection(stringResource(R.string.wd_runtime), stringResource(R.string.wd_runtime_desc, EngineVersions.wine()), listOf(
        SettingItem(stringResource(R.string.wd_set_engine_versions)) {
            InfoRow("Wine", ltr(EngineVersions.wine()))
            InfoRow("Box64", ltr(EngineVersions.box64(context)))
        },
        SettingItem(stringResource(R.string.wd_set_integrity) + stringResource(R.string.wd_set_integrity_desc)) {
            SettingAction(Icons.Outlined.VerifiedUser, stringResource(R.string.wd_set_integrity), stringResource(R.string.wd_set_integrity_desc)) { showIntegrity = true }
        },
        SettingItem(stringResource(R.string.wd_reinstall_runtime) + stringResource(R.string.wd_set_reinstall_desc)) {
            SettingAction(Icons.Outlined.Refresh, stringResource(R.string.wd_reinstall_runtime), stringResource(R.string.wd_set_reinstall_desc)) { confirmReinstall = true }
        },
        SettingItem(stringResource(R.string.wd_debug_logs) + stringResource(R.string.wd_debug_logs_desc)) {
            SettingSwitch(Icons.Outlined.BugReport, stringResource(R.string.wd_debug_logs), stringResource(R.string.wd_debug_logs_desc) + " " + stringResource(R.string.wd_set_debug_logs_slow), logs) {
                logs = it; prefs.edit().putBoolean("enable_wine_debug", it).apply()
            }
        },
    ))

    val sStorage = SettingSection(stringResource(R.string.wd_set_section_storage), null, listOf(
        SettingItem(stringResource(R.string.wd_set_section_storage) + stringResource(R.string.wd_set_storage_runtime) + stringResource(R.string.wd_set_storage_programs)) {
            if (storage == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
            else {
                InfoRow(stringResource(R.string.wd_set_storage_runtime), formatBytes(storage.runtime))
                InfoRow(stringResource(R.string.wd_set_storage_programs), formatBytes(storage.programs))
                InfoRow(stringResource(R.string.wd_set_storage_temp), formatBytes(storage.temporary))
                InfoRow(stringResource(R.string.wd_set_storage_free), formatBytes(storage.free))
            }
        },
        SettingItem(stringResource(R.string.wd_set_clear_temp) + stringResource(R.string.wd_set_clear_temp_desc)) {
            SettingAction(Icons.Outlined.CleaningServices, stringResource(R.string.wd_set_clear_temp), stringResource(R.string.wd_set_clear_temp_desc)) {
                scope.launch {
                    val running = withContext(Dispatchers.IO) { EngineSession.running(context) }
                    if (running != null) { toast(R.string.wd_set_close_program_first, running.name); return@launch }
                    busyText = context.getString(R.string.wd_working)
                    val freed = withContext(Dispatchers.IO) { StorageInfo.clearTemporary(context) }
                    busyText = null
                    toast(R.string.wd_set_clear_temp_done, formatBytes(freed))
                    storageVersion++
                }
            }
        },
    ))

    val sHelp = SettingSection(stringResource(R.string.wd_set_section_help), null, listOf(
        SettingItem(stringResource(R.string.wd_set_help) + stringResource(R.string.wd_set_help_desc)) {
            SettingAction(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.wd_set_help), stringResource(R.string.wd_set_help_desc), onHelp)
        },
        SettingItem(stringResource(R.string.wd_set_diagnostics_share) + stringResource(R.string.wd_set_diagnostics_desc)) {
            SettingAction(Icons.Outlined.Share, stringResource(R.string.wd_set_diagnostics_share), stringResource(R.string.wd_set_diagnostics_desc)) {
                scope.launch {
                    busyText = context.getString(R.string.wd_set_diagnostics_building)
                    val zip = withContext(Dispatchers.IO) { runCatching { Diagnostics.build(context) }.getOrNull() }
                    busyText = null
                    if (zip == null) toast(R.string.wd_operation_failed)
                    else runCatching { context.startActivity(Diagnostics.shareIntent(context, zip)) }.onFailure { toast(R.string.wd_operation_failed) }
                }
            }
        },
        SettingItem(stringResource(R.string.wd_about) + stringResource(R.string.wd_set_about_desc) + stringResource(R.string.wd_device)) {
            SettingAction(Icons.Outlined.Info, stringResource(R.string.wd_about), stringResource(R.string.wd_set_about_desc), onAbout)
        },
        SettingItem(stringResource(R.string.wd_advanced) + stringResource(R.string.wd_advanced_desc)) {
            SettingAction(Icons.Outlined.Tune, stringResource(R.string.wd_advanced), stringResource(R.string.wd_advanced_desc), onAdvanced)
        },
    ))

    val sections = listOf(sGeneral, sAppearance, sAccess, sDesktop, sControls, sLock, sEngine, sStorage, sHelp)
    val visible = if (query.isBlank()) sections else sections.mapNotNull { s ->
        val items = s.items.filter { HelpTopics.matches(query, s.title, it.keywords) }
        if (items.isEmpty()) null else SettingSection(s.title, s.description, items)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                if (searching) OutlinedTextField(
                    value = query, onValueChange = { query = it.take(40) }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.wd_set_search_hint)) }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                ) else Text(stringResource(R.string.wd_settings))
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
            actions = {
                if (searching) IconButton(onClick = { searching = false; query = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.wd_set_clear_search)) }
                else {
                    IconButton(onClick = { searching = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.wd_set_search_hint)) }
                    IconButton(onClick = onHelp) { Icon(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.wd_set_help)) }
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                busyText?.let { t ->
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text(t, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
                }
                if (visible.isEmpty()) Text(stringResource(R.string.wd_set_search_none), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
                visible.forEach { section ->
                    Spacer(Modifier.height(8.dp))
                    SectionTitle(section.title)
                    section.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
                    section.items.forEach { it.content() }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmReinstall) {
        AlertDialog(
            onDismissRequest = { confirmReinstall = false },
            title = { Text(stringResource(R.string.wd_reinstall_runtime)) },
            text = { Text(stringResource(R.string.wd_set_reinstall_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReinstall = false
                    scope.launch {
                        val running = withContext(Dispatchers.IO) { EngineSession.running(context) }
                        if (running != null) toast(R.string.wd_set_close_program_first, running.name) else onReinstallRuntime()
                    }
                }) { Text(stringResource(R.string.wd_set_reinstall_go)) }
            },
            dismissButton = { TextButton(onClick = { confirmReinstall = false }) { Text(stringResource(R.string.wd_cancel)) } },
        )
    }
    if (showIntegrity) IntegrityDialog(onReinstall = { showIntegrity = false; confirmReinstall = true }) { showIntegrity = false }
    when (pinDialog) {
        "set" -> SetPinDialog(onDismiss = { pinDialog = null }) { pin ->
            AppLock.setPin(context, pin); pinDialog = null; lockVersion++; toast(R.string.wd_set_pin_saved)
        }
        "verify-change" -> PinPromptDialog(stringResource(R.string.wd_set_pin_current), onDismiss = { pinDialog = null }) { pinDialog = "set" }
        "verify-remove" -> PinPromptDialog(stringResource(R.string.wd_set_pin_current), onDismiss = { pinDialog = null }) {
            AppLock.clearPin(context); pinDialog = null; lockVersion++; toast(R.string.wd_set_pin_removed)
        }
    }
}

@Composable
private fun accentName(a: AccentColor): Int = when (a) {
    AccentColor.BLUE -> R.string.wd_set_accent_blue
    AccentColor.TEAL -> R.string.wd_set_accent_teal
    AccentColor.GREEN -> R.string.wd_set_accent_green
    AccentColor.PURPLE -> R.string.wd_set_accent_purple
    AccentColor.ORANGE -> R.string.wd_set_accent_orange
    AccentColor.ROSE -> R.string.wd_set_accent_rose
}

/** Round colour swatches; the selected one has a check mark (and says so to TalkBack). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentPicker(selected: AccentColor, names: Map<AccentColor, String>, onPick: (AccentColor) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        AccentColor.entries.forEach { a ->
            val isSelected = a == selected
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color(a.light))
                    .border(if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                    .clickable(role = Role.RadioButton) { onPick(a) }
                    .semantics { contentDescription = names.getValue(a); this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) { if (isSelected) Icon(Icons.Outlined.Check, null, tint = Color.White) }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

/** A row with a switch; the whole row toggles it, and TalkBack reads title, description and state together. */
@Composable
fun SettingSwitch(icon: ImageVector?, title: String, description: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        leadingContent = icon?.let { { Icon(it, null) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
fun SettingAction(icon: ImageVector, title: String, description: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = description?.let { { Text(it) } },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

/** Engine check: progress, result, and repair of only what is missing or damaged. */
@Composable
private fun IntegrityDialog(onReinstall: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<EngineIntegrity.Report?>(null) }
    var stage by remember { mutableStateOf("checking") } // checking, result, repairing, repaired, failed, running
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val running = withContext(Dispatchers.IO) { EngineSession.running(context) }
        if (running != null) { stage = "running"; return@LaunchedEffect }
        val r = withContext(Dispatchers.IO) { runCatching { EngineIntegrity.check(context) { p -> progress = p } }.getOrNull() }
        report = r
        stage = if (r == null) "failed" else "result"
        if (r != null) withContext(Dispatchers.IO) {
            runCatching {
                java.io.File(context.filesDir, "engine-check.txt").writeText(
                    "checked=${r.checked} markersOk=${r.markersOk}\nmissing:\n" + r.missing.joinToString("\n") + "\ndamaged:\n" + r.damaged.joinToString("\n"))
            }
        }
    }
    val busy = stage == "checking" || stage == "repairing"
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        icon = { Icon(Icons.Outlined.VerifiedUser, null) },
        title = { Text(stringResource(R.string.wd_set_integrity)) },
        text = {
            Column {
                val r = report
                when (stage) {
                    "checking", "repairing" -> {
                        Text(stringResource(if (stage == "checking") R.string.wd_set_integrity_checking else R.string.wd_set_integrity_repairing))
                        Spacer(Modifier.height(10.dp))
                        if (progress <= 0) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    "running" -> Text(stringResource(R.string.wd_set_integrity_running))
                    "failed" -> Text(stringResource(R.string.wd_set_integrity_failed))
                    "repaired" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wd_set_integrity_repaired))
                    }
                    else -> if (r != null) {
                        if (r.ok) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.wd_set_integrity_ok, r.checked))
                        } else {
                            Text(stringResource(R.string.wd_set_integrity_problems, r.missing.size, r.damaged.size, r.checked))
                            if (!r.markersOk) Text(stringResource(R.string.wd_set_integrity_marker), style = MaterialTheme.typography.bodySmall)
                            r.broken.take(6).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)) }
                            if (r.broken.size > 6) Text("…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val r = report
            when {
                stage == "result" && r != null && !r.ok -> TextButton(onClick = {
                    stage = "repairing"; progress = 0
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { EngineIntegrity.repair(context, r) { p -> progress = p } }.getOrDefault(false) }
                        stage = if (ok) "repaired" else "failed"
                    }
                }) { Text(stringResource(R.string.wd_set_integrity_repair)) }
                stage == "failed" -> TextButton(onClick = onReinstall) { Text(stringResource(R.string.wd_reinstall_runtime)) }
                !busy -> TextButton(onClick = onClose) { Text(stringResource(R.string.wd_close)) }
            }
        },
        dismissButton = { if (!busy && stage in setOf("result", "failed") && report?.ok != true) TextButton(onClick = onClose) { Text(stringResource(R.string.wd_close)) } },
    )
}

/** Thumbnails of the built-in wallpapers plus a plain-colour option; the choice applies to every program. */
@Composable
private fun WallpaperPicker() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(DesktopWallpaper.selected(context)) }
    Text(stringResource(R.string.wd_desktop_desc), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
    var userPicture by remember { mutableStateOf(DesktopWallpaper.userFile(context).takeIf { it.isFile }?.lastModified() ?: 0L) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pickPicture = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { DesktopWallpaper.setUserPicture(context, uri) }
            if (ok) { selected = DesktopWallpaper.USER; userPicture = DesktopWallpaper.userFile(context).lastModified() }
            else android.widget.Toast.makeText(context, R.string.wd_operation_failed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            val isSelected = selected == DesktopWallpaper.USER
            val label = stringResource(R.string.wd_wallpaper_own)
            val thumb = remember(userPicture) {
                if (userPicture == 0L) null else runCatching {
                    android.graphics.BitmapFactory.decodeFile(DesktopWallpaper.userFile(context).path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
                }.getOrNull()
            }
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.width(132.dp).aspectRatio(16f / 9f).clip(shape)
                    .border(if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape)
                    .clickable { pickPicture.launch("image/*") }
                    .semantics { contentDescription = label; this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) Image(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, tint = if (thumb != null) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.primary)
                    Text(label, style = MaterialTheme.typography.labelMedium, color = if (thumb != null) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.primary)
                }
            }
        }
        items(DesktopWallpaper.ALL + DesktopWallpaper.NONE) { id ->
            val isSelected = id == selected
            val label = if (id == DesktopWallpaper.NONE) stringResource(R.string.wd_wallpaper_none)
                        else stringResource(R.string.wd_wallpaper_n, DesktopWallpaper.ALL.indexOf(id) + 1)
            val thumb = remember(id) {
                if (id == DesktopWallpaper.NONE) null
                else runCatching {
                    context.assets.open(DesktopWallpaper.assetPath(context, id)).use {
                        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
                    }?.asImageBitmap()
                }.getOrNull()
            }
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.width(132.dp).aspectRatio(16f / 9f).clip(shape)
                    .border(if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape)
                    .clickable { selected = id; DesktopWallpaper.select(context, id) }
                    .semantics { contentDescription = label; this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) Image(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFF4F6FA)), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = androidx.compose.ui.graphics.Color(0xFF44474E))
                }
                if (isSelected) Icon(Icons.Outlined.CheckCircle, null, tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
        }
    }
}

/** Colours of the windows inside programs (light / dark / like the phone) and the frame style. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WindowStylePicker() {
    val context = LocalContext.current
    var colors by remember { mutableStateOf(WindowStyle.colors(context)) }
    var frames by remember { mutableStateOf(WindowStyle.frames(context)) }
    Text(stringResource(R.string.wd_window_colors), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WindowStyle.Colors.entries.forEach { c ->
            FilterChip(selected = colors == c, onClick = { colors = c; WindowStyle.setColors(context, c) }, label = {
                Text(stringResource(when (c) { WindowStyle.Colors.LIGHT -> R.string.wd_theme_light; WindowStyle.Colors.DARK -> R.string.wd_theme_dark; WindowStyle.Colors.SYSTEM -> R.string.wd_window_colors_phone }))
            })
        }
    }
    Text(stringResource(R.string.wd_window_frames), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WindowStyle.Frames.entries.forEach { f ->
            FilterChip(selected = frames == f, onClick = { frames = f; WindowStyle.setFrames(context, f) }, label = {
                Text(stringResource(if (f == WindowStyle.Frames.MODERN) R.string.wd_window_frames_modern else R.string.wd_window_frames_classic))
            })
        }
    }
    Text(stringResource(R.string.wd_window_style_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
