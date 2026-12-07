package com.windroid.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.windroid.core.DeviceInfo
import com.windroid.core.formatBytes
import com.windroid.engine.RuntimeInstaller
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First run: explains what Windroid is and installs the bundled engine (offline). */
@Composable
fun SetupScreen(device: DeviceInfo, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf("intro") }
    var progress by remember { mutableIntStateOf(0) }
    val free = remember { RuntimeInstaller.freeSpace(context) }

    fun start() {
        phase = "installing"
        scope.launch {
            val ok = withContext(Dispatchers.IO) { RuntimeInstaller.install(context) { p -> progress = p } }
            if (ok) onDone() else phase = "failed"
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.DesktopWindows, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.wd_setup_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.wd_setup_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
            Spacer(Modifier.height(20.dp))
            if (!device.supportsEngine) {
                Text(stringResource(R.string.wd_device_unsupported, device.primaryAbi), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                return@Column
            }
            Text(
                stringResource(R.string.wd_setup_space, formatBytes(RuntimeInstaller.REQUIRED_SPACE_BYTES), formatBytes(free)),
                style = MaterialTheme.typography.bodyMedium,
                color = if (free < RuntimeInstaller.REQUIRED_SPACE_BYTES) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            AnimatedContent(targetState = phase, label = "setup") { state ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                    when (state) {
                        "intro" -> Button(onClick = ::start) { Text(stringResource(R.string.wd_setup_start)) }
                        "installing" -> {
                            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(10.dp))
                            Text(stringResource(R.string.wd_setup_installing, progress))
                        }
                        else -> {
                            Text(stringResource(R.string.wd_setup_failed), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = ::start) { Text(stringResource(R.string.wd_retry)) }
                        }
                    }
                }
            }
        }
    }
}
