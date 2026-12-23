package com.windroid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.windroid.core.DeviceInfo
import com.windroid.core.Diagnostics
import com.windroid.core.EngineVersions
import com.windroid.core.formatBytes
import com.windroid.engine.RuntimeInstaller
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Left-to-right isolate: versions like "0.24.3-alpha.1" keep their order inside Hebrew text. */
fun ltr(text: String) = "\u2066$text\u2069"

fun copyToClipboard(context: Context, label: String, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ shows its own confirmation.
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.wd_set_copied, Toast.LENGTH_SHORT).show()
}

/** Version of the app and of the engine, the device, and the licences (offline). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(device: DeviceInfo, onBack: () -> Unit) {
    val context = LocalContext.current
    var licence by rememberSaveable { mutableStateOf<String?>(null) }
    val legal = produceState<Map<String, String>>(emptyMap()) {
        value = withContext(Dispatchers.IO) {
            listOf("NOTICE.md", "LICENSE").associateWith { n -> runCatching { context.assets.open("legal/$n").bufferedReader().use { it.readText() } }.getOrDefault("") }
        }
    }.value
    val summary = produceState("") { value = withContext(Dispatchers.IO) { Diagnostics.deviceSummary(context, device) } }.value

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.wd_about)) },
            navigationIcon = { IconButton(onClick = { if (licence != null) licence = null else onBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
        )
    }) { padding ->
        androidx.activity.compose.BackHandler(enabled = licence != null) { licence = null }
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                val shown = licence
                if (shown != null) {
                    SelectionContainer {
                        Text(legal[shown].orEmpty().ifEmpty { stringResource(R.string.wd_set_about_licence_missing) },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr))
                    }
                    return@Column
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.DesktopWindows, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text("Windroid", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(ltr(EngineVersions.app()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.wd_about_body, EngineVersions.app()), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                }
                SectionTitle(stringResource(R.string.wd_set_about_versions))
                AboutCard {
                    InfoRow(stringResource(R.string.wd_set_about_app_version), ltr("${EngineVersions.app()} (${EngineVersions.appCode()})"))
                    InfoRow("Wine", ltr(EngineVersions.wine()))
                    InfoRow("Box64", ltr(EngineVersions.box64(context)))
                    InfoRow(stringResource(R.string.wd_set_about_runtime_version), EngineVersions.runtime(context))
                    InfoRow(stringResource(R.string.wd_set_about_additions_version), RuntimeInstaller.OVERLAY_VERSION.toString())
                }
                SectionTitle(stringResource(R.string.wd_device))
                AboutCard {
                    InfoRow(stringResource(R.string.wd_set_about_model), ltr("${Build.MANUFACTURER} ${Build.MODEL}"))
                    InfoRow("Android", ltr("${Build.VERSION.RELEASE} (API ${device.sdkInt})"))
                    InfoRow("ABI", ltr(device.abis.joinToString()))
                    InfoRow(stringResource(R.string.wd_set_about_ram), formatBytes(device.totalRamBytes))
                    InfoRow(stringResource(R.string.wd_set_about_cores), device.cpuCores.toString())
                    InfoRow("Vulkan", stringResource(if (device.hasVulkan) R.string.wd_yes else R.string.wd_no))
                    InfoRow(stringResource(R.string.wd_set_about_free_storage), formatBytes(context.filesDir.usableSpace))
                    InfoRow(stringResource(R.string.wd_set_about_supported), stringResource(if (device.supportsEngine) R.string.wd_yes else R.string.wd_no))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { copyToClipboard(context, "Windroid", summary) }, enabled = summary.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.ContentCopy, null); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.wd_set_about_copy))
                }
                SectionTitle(stringResource(R.string.wd_set_about_licences))
                Text(stringResource(R.string.wd_set_about_licences_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { licence = "NOTICE.md" }) { Text(stringResource(R.string.wd_set_about_notice)) }
                TextButton(onClick = { licence = "LICENSE" }) { Text(stringResource(R.string.wd_set_about_license)) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun AboutCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
    }
}
