package com.windroid.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import com.windroid.engine.WindowStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.windroid.engine.DesktopWallpaper
import androidx.compose.foundation.background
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
    var touchMoves by remember { mutableStateOf(prefs.getBoolean("move_cursor_to_touchpoint", true)) }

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
                SectionTitle(stringResource(R.string.wd_desktop))
                WallpaperPicker()
                WindowStylePicker()
                SectionTitle(stringResource(R.string.wd_controls))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.wd_touch_moves_cursor)) },
                    supportingContent = { Text(stringResource(R.string.wd_touch_moves_cursor_desc)) },
                    leadingContent = { Icon(Icons.Outlined.TouchApp, null) },
                    trailingContent = { Switch(checked = touchMoves, onCheckedChange = { touchMoves = it; prefs.edit().putBoolean("move_cursor_to_touchpoint", it).apply() }) },
                )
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
