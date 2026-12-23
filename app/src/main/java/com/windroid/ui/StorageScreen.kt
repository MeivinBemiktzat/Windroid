package com.windroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.windroid.core.formatBytes
import com.windroid.engine.EngineSession
import com.windroid.programs.Program
import com.windroid.programs.StorageCleaner
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Disk usage of every program and a safe cleanup of temporary files. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    programs: List<Program>,
    storage: Map<String, StorageCleaner.Usage>,
    running: EngineSession.Running?,
    iconFile: (Program) -> java.io.File,
    appCacheSize: suspend () -> Long,
    onMeasure: (() -> Unit) -> Unit,
    onClean: suspend (Set<String>?, Boolean) -> Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var measuring by remember { mutableStateOf(true) }
    var cleaning by remember { mutableStateOf(false) }
    var cacheTick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { onMeasure { measuring = false } }
    val cache by produceState(0L, cacheTick) { value = appCacheSize() }
    val free by produceState(0L, cacheTick, storage) { value = withContext(Dispatchers.IO) { context.filesDir.usableSpace } }

    // Shared environments are counted once.
    val distinct = programs.mapNotNull { p -> storage[p.id]?.let { p.containerId to it } }.distinctBy { it.first }.map { it.second }
    val total = distinct.sumOf { it.total }
    val cleanable = distinct.sumOf { it.cleanable } + cache
    val rows = programs.sortedByDescending { storage[it.id]?.total ?: 0 }

    fun clean(ids: Set<String>?, appCache: Boolean) {
        cleaning = true
        scope.launch {
            val freed = onClean(ids, appCache)
            cleaning = false
            cacheTick++
            snackbar.showSnackbar(
                if (freed > 0) context.getString(R.string.wd_lib_storage_cleaned, formatBytes(freed))
                else context.getString(R.string.wd_lib_storage_nothing),
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wd_lib_storage_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.wd_lib_storage_total, formatBytes(total)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                        Text(stringResource(R.string.wd_lib_storage_free, formatBytes(free)), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.wd_lib_storage_app_cache, formatBytes(cache)), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.wd_lib_storage_cleanable, formatBytes(cleanable)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.wd_lib_storage_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (running != null) Text(stringResource(R.string.wd_lib_storage_running_skip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        if (measuring || cleaning) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (measuring) Text(stringResource(R.string.wd_lib_storage_measuring), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                        } else {
                            Button(onClick = { clean(null, true) }, enabled = cleanable > 0, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.CleaningServices, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.wd_lib_storage_clean_all))
                            }
                        }
                    }
                }
            }
            items(rows, key = { it.id }) { p ->
                val usage = storage[p.id]
                val shared = programs.any { it.id != p.id && it.containerId == p.containerId }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProgramIcon(iconFile(p), 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    usage?.let { formatBytes(it.total) },
                                    usage?.cleanable?.takeIf { it > 0 }?.let { stringResource(R.string.wd_lib_storage_cleanable, formatBytes(it)) },
                                    if (shared) stringResource(R.string.wd_lib_storage_shared) else null,
                                ).joinToString("  ·  ").ifEmpty { "…" },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if ((usage?.cleanable ?: 0) > 0 && running?.programId != p.id) {
                            OutlinedButton(onClick = { clean(setOf(p.id), false) }, enabled = !cleaning) { Text(stringResource(R.string.wd_lib_storage_clean)) }
                        }
                    }
                }
            }
        }
    }
}
