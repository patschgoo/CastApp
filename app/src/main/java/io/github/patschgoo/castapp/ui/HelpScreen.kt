package io.github.patschgoo.castapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.support.HelpTopic
import io.github.patschgoo.castapp.support.HelpTopics
import io.github.patschgoo.castapp.ui.theme.LocalCastColors

/** **Bold** between ** pairs, the way the help marks buttons. */
private fun helpText(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
    }
}

/** Help: search, groups and every topic; a topic opens on the same screen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HelpScreen(onBack: () -> Unit, start: String? = null) {
    val context = LocalContext.current
    val topics = remember { HelpTopics.TOPICS.map { (id, res) -> HelpTopic.parse(id, context.getString(res)) } }
    val groups = HelpTopics.GROUPS.map { (id, res) -> id to stringResource(res) }
    var open by rememberSaveable { mutableStateOf(start) }
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    val topic = open?.let { id -> topics.firstOrNull { it.id == id } }
    BackHandler(enabled = topic != null) { open = null }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(topic?.title ?: stringResource(R.string.hlp_title), maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = { if (topic != null) open = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        if (topic != null) {
            Column(
                Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().verticalScroll(rememberScrollState())
                    .readableWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    groups.firstOrNull { it.first == topic.group }?.second.orEmpty().uppercase(),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                )
                Text(helpText(topic.summary), style = MaterialTheme.typography.bodyLarge)
                topic.steps.forEachIndexed { i, s ->
                    Row {
                        Text("${i + 1}.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                        Text(helpText(s), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (topic.notes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.hlp_good_to_know).uppercase(), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    topic.notes.forEach { n ->
                        Row {
                            Text("•  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(helpText(n), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                val see = topic.see.mapNotNull { id -> topics.firstOrNull { it.id == id } }
                if (see.isNotEmpty()) {
                    Text(
                        stringResource(R.string.hlp_see_also).uppercase(), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        see.forEach { t -> FilterChip(selected = false, onClick = { open = t.id }, label = { Text(t.title) }) }
                    }
                }
            }
            return@Scaffold
        }
        val shown = topics.filter { (group.isEmpty() || it.group == group) && (query.isBlank() || it.matches(query)) }
        LazyColumn(
            Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth().readableWidth(),
                    placeholder = { Text(stringResource(R.string.hlp_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                )
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { (id, name) -> FilterChip(selected = group == id, onClick = { group = if (group == id) "" else id }, label = { Text(name) }) }
                }
            }
            if (shown.isEmpty()) item { Text(stringResource(R.string.hlp_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(shown, key = { it.id }) { t ->
                Card(
                    onClick = { open = t.id },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = LocalCastColors.current.card),
                    modifier = Modifier.fillMaxWidth().readableWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(t.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            groups.firstOrNull { it.first == t.group }?.second.orEmpty(),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
