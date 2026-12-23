package com.windroid.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.R

/** Offline help: short guides, searchable. Topic ids are used by links from other screens. */
object HelpTopics {
    const val ADD = "add"
    const val INSTALLERS = "installers"
    const val HEBREW = "hebrew"
    const val TOOLS = "tools"
    const val GESTURES = "gestures"
    const val NOT_OPENING = "not_opening"
    const val DOS_DOTNET = "dos_dotnet"
    const val DISPLAY = "display"
    const val FILES = "files"
    const val LOCK = "lock"
    const val ENGINE = "engine"
    const val SPEED = "speed"
    const val FAQ = "faq"

    data class Topic(val id: String, val title: Int, val body: Int)

    val ALL = listOf(
        Topic(ADD, R.string.wd_set_help_t_add, R.string.wd_set_help_b_add),
        Topic(INSTALLERS, R.string.wd_set_help_t_installers, R.string.wd_set_help_b_installers),
        Topic(NOT_OPENING, R.string.wd_set_help_t_not_opening, R.string.wd_set_help_b_not_opening),
        Topic(HEBREW, R.string.wd_set_help_t_hebrew, R.string.wd_set_help_b_hebrew),
        Topic(TOOLS, R.string.wd_set_help_t_tools, R.string.wd_set_help_b_tools),
        Topic(GESTURES, R.string.wd_set_help_t_gestures, R.string.wd_set_help_b_gestures),
        Topic(DOS_DOTNET, R.string.wd_set_help_t_dos_dotnet, R.string.wd_set_help_b_dos_dotnet),
        Topic(DISPLAY, R.string.wd_set_help_t_display, R.string.wd_set_help_b_display),
        Topic(FILES, R.string.wd_set_help_t_files, R.string.wd_set_help_b_files),
        Topic(SPEED, R.string.wd_set_help_t_speed, R.string.wd_set_help_b_speed),
        Topic(LOCK, R.string.wd_set_help_t_lock, R.string.wd_set_help_b_lock),
        Topic(ENGINE, R.string.wd_set_help_t_engine, R.string.wd_set_help_b_engine),
        Topic(FAQ, R.string.wd_set_help_t_faq, R.string.wd_set_help_b_faq),
    )

    /** Case-insensitive match of every word of [query] in the title or the text. */
    fun matches(query: String, title: String, body: String): Boolean {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = (title + "\n" + body).lowercase()
        return words.all { hay.contains(it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(initialTopic: String?, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf(initialTopic ?: "") }
    val topics = HelpTopics.ALL.map { Triple(it, stringResource(it.title), stringResource(it.body)) }
    val shown = topics.filter { (_, t, b) -> HelpTopics.matches(query, t, b) }
    val listState = rememberLazyListState()
    LaunchedEffect(initialTopic) {
        val i = topics.indexOfFirst { it.first.id == initialTopic }
        if (i >= 0) listState.scrollToItem(i + 1)
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.wd_set_help)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
        )
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), state = listState,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(60) }, singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.wd_set_clear_search)) } },
                    placeholder = { Text(stringResource(R.string.wd_set_help_search)) },
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                )
            }
            if (shown.isEmpty()) item {
                Text(stringResource(R.string.wd_set_help_none), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            }
            items(shown, key = { it.first.id }) { (topic, title, body) ->
                // While searching, every match is open so the answer is visible at once.
                val expanded = open == topic.id || query.isNotBlank()
                val stateText = stringResource(if (expanded) R.string.wd_set_expanded else R.string.wd_set_collapsed)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().animateContentSize(),
                ) {
                    Column(Modifier.clickable { open = if (open == topic.id) "" else topic.id }.semantics { stateDescription = stateText }.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).semantics { heading() })
                            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                        }
                        if (expanded) {
                            Spacer(Modifier.height(10.dp))
                            Text(body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
