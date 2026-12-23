package com.windroid.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.windroid.programs.CompatNote
import com.windroid.programs.Severity
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A program's icon, loaded lazily from its PNG (or a neutral placeholder). */
@Composable
fun ProgramIcon(iconFile: File?, size: Dp = 48.dp, bitmap: ImageBitmap? = null) {
    val fromFile = produceState<ImageBitmap?>(null, iconFile?.path, iconFile?.lastModified()) {
        if (iconFile != null && iconFile.isFile) {
            value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(iconFile.path)?.asImageBitmap() }
        }
    }.value
    val loaded = bitmap ?: fromFile
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4.5f)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (loaded != null) Image(loaded, contentDescription = null, modifier = Modifier.size(size * 0.86f))
        else Icon(Icons.Outlined.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        // Read as a heading by TalkBack, so its users can jump between sections.
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp).semantics { heading() },
    )
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StatusLine(icon: ImageVector, text: String, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun compatText(note: CompatNote): String {
    val res = when (note.code) {
        "not_windows_program" -> R.string.wd_compat_not_windows_program
        "dos_program" -> R.string.wd_compat_dos_program
        "win16_program" -> R.string.wd_compat_win16_program
        "dll_not_runnable" -> R.string.wd_compat_dll_not_runnable
        "msi_installer" -> R.string.wd_compat_msi_installer
        "windows_on_arm_binary" -> R.string.wd_compat_windows_on_arm_binary
        "unknown_architecture" -> R.string.wd_compat_unknown_architecture
        "driver_or_native" -> R.string.wd_compat_driver_or_native
        "efi_binary" -> R.string.wd_compat_efi_binary
        "console_program" -> R.string.wd_compat_console_program
        "dotnet_runtime_missing" -> R.string.wd_compat_dotnet_runtime_missing
        "installer" -> R.string.wd_compat_installer
        "uses_vulkan" -> R.string.wd_compat_uses_vulkan
        "uses_direct3d" -> R.string.wd_compat_uses_direct3d
        "uses_opengl" -> R.string.wd_compat_uses_opengl
        "kernel_level_access" -> R.string.wd_compat_kernel_level_access
        else -> null
    }
    val base = if (res != null) stringResource(res) else note.code
    return if (note.detail.isNotEmpty() && note.code == "kernel_level_access") "$base (${note.detail})" else base
}

@Composable
fun CompatNoteRow(note: CompatNote) {
    val (icon, tint) = when (note.severity) {
        Severity.BLOCKER -> Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
        Severity.WARNING -> Icons.Outlined.WarningAmber to androidx.compose.ui.graphics.Color(0xFFB26A00)
        Severity.INFO -> Icons.Outlined.Info to MaterialTheme.colorScheme.primary
    }
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column { Text(compatText(note), style = MaterialTheme.typography.bodyMedium) }
    }
}
