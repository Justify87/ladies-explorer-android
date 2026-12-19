package de.justify87.ladiesexplorer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import de.justify87.ladiesexplorer.core.Preference
import de.justify87.ladiesexplorer.core.SavedPersonKind
import de.justify87.ladiesexplorer.core.SavedPersonRow
import de.justify87.ladiesexplorer.core.SavedPersonSort
import kotlinx.coroutines.flow.first

private val savedKinds = listOf(
    SavedPersonKind.FAVORITE to "Favoriten",
    SavedPersonKind.LIKE to "Likes",
    SavedPersonKind.DISLIKE to "Dislikes",
)

@Composable
internal fun SavedPeopleScreen(
    state: DiscoverUiState,
    controlsEnabled: Boolean,
    onKind: (SavedPersonKind) -> Unit,
    onSort: (SavedPersonSort) -> Unit,
    onRefresh: () -> Unit,
    onProfile: (SavedPersonRow) -> Unit,
    onPreference: (SavedPersonRow, Preference) -> Unit,
    onLoadMore: (Boolean) -> Unit,
    onCheckAll: () -> Unit,
    onCheckSingle: (SavedPersonRow) -> Unit,
    onCancelCheck: () -> Unit,
    onAcknowledgeFavorites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollMemory = rememberSaveableStateHolder()
    val enabled = !state.loading && !state.busy
    val page = state.savedPage
    val recent = state.savedRecent
    Column(modifier.fillMaxSize().padding(horizontal = shellContentInset())) {
        val controls: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedKinds.forEach { (kind, label) ->
                        ScreenChoice(
                            selected = state.savedKind == kind,
                            onClick = { onKind(kind) },
                            enabled = controlsEnabled,
                            label = { Text(label) },
                        )
                    }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val label = savedKinds.first { it.first == state.savedKind }.second
                    Text(page?.let {
                        val singular = when (state.savedKind) {
                            SavedPersonKind.FAVORITE -> "Favorit"
                            SavedPersonKind.LIKE -> "Like"
                            SavedPersonKind.DISLIKE -> "Dislike"
                        }
                        "${it.total} ${if (it.total == 1u) singular else label}"
                    } ?: label,
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
                    var sortMenu by remember(state.savedKind, state.savedSort, controlsEnabled) { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { sortMenu = true }, enabled = controlsEnabled) {
                            Text(if (state.savedSort == SavedPersonSort.DATE) "Datum" else "Name")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf(SavedPersonSort.DATE to "Datum", SavedPersonSort.NAME to "Name").forEach { (sort, text) ->
                                DropdownMenuItem(text = { Text(text) }, enabled = controlsEnabled,
                                    onClick = { sortMenu = false; onSort(sort) })
                            }
                        }
                    }
                    TextButton(onClick = onRefresh, enabled = controlsEnabled) { Text("Liste neu laden") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCheckAll, enabled = enabled && page != null) {
                        Text("Status aller gespeicherten Anzeigen prüfen")
                    }
                    val progress = state.savedStatusProgress
                    if (progress?.running == true) {
                        TextButton(onClick = onCancelCheck, enabled = !progress.cancelled) {
                            Text(if (progress.cancelled) "Abbruch …" else "Abbrechen")
                        }
                    }
                }
                state.savedStatusProgress?.let { progress ->
                    if (progress.running) {
                        if (progress.total == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(
                            progress = { progress.done.toFloat() / progress.total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text("${progress.done}/${progress.total} geprüft · ${progress.failed} fehlgeschlagen" +
                        if (progress.cancelled) " · Abgebrochen" else "",
                        style = MaterialTheme.typography.bodySmall)
                    progress.lastError?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                state.mutationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                state.savedError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        val selection = "${state.savedKind.name}-${state.savedSort.name}"
        if (page == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                controls()
                if (state.loading) CircularProgressIndicator()
                else if (state.savedError == null) Text("Liste noch nicht geladen.")
            }
            return@Column
        }
        scrollMemory.SaveableStateProvider(selection) {
            val listState = rememberLazyListState()
            var expanded by rememberSaveable { mutableStateOf(false) }
            val canPage = page.hasMore && enabled && !state.savedLoadingMore && !state.savedRecentLoadingMore
            LaunchedEffect(listState, page, canPage, state.savedError) {
                if (canPage && state.savedError == null) {
                    snapshotFlow {
                        val layout = listState.layoutInfo
                        nearDiscoveryEnd(layout.visibleItemsInfo.lastOrNull()?.index ?: -1, layout.totalItemsCount)
                    }.first { it }
                    onLoadMore(false)
                }
            }
            // Keep the list mounted during refresh to preserve root/tab scroll state.
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "saved-controls") { controls() }
                if (!state.loading && page.total == 0u) item {
                    Text("Noch nichts gespeichert.", modifier = Modifier.padding(16.dp))
                }
                if (recent != null && recent.rows.isNotEmpty()) {
                    item(key = "recent-header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Neu & geändert", style = MaterialTheme.typography.titleMedium)
                            TextButton(
                                onClick = onAcknowledgeFavorites,
                                enabled = enabled,
                                modifier = Modifier.heightIn(min = ShellMetrics.touch),
                            ) {
                                Text("Gelesen")
                            }
                        }
                    }
                    items(if (expanded) recent.rows else recent.rows.take(3), key = { it.personId }) { row ->
                        SavedPersonCard(row,
                            enabled, onProfile, onPreference, onCheckSingle)
                    }
                    if (recent.sectionTotal > 3u) item(key = "recent-toggle") {
                        TextButton(onClick = { expanded = !expanded }) {
                            Text(if (expanded) "Weniger anzeigen" else "Alle anzeigen (${recent.sectionTotal})")
                        }
                    }
                    if (expanded && recent.hasMore) item(key = "recent-more") {
                        TextButton(onClick = { onLoadMore(true) },
                            enabled = enabled && !state.savedRecentLoadingMore && !state.savedLoadingMore) {
                            Text(if (state.savedRecentLoadingMore) "Lädt …" else "Weitere Änderungen")
                        }
                    }
                    if (page.rows.isNotEmpty()) item(key = "regular-header") {
                        Text("Weitere Einträge", style = MaterialTheme.typography.titleMedium)
                    }
                }
                items(page.rows, key = { it.personId }) { row ->
                    SavedPersonCard(row,
                        enabled, onProfile, onPreference, onCheckSingle)
                }
                if (state.savedLoadingMore) item { CircularProgressIndicator() }
                else if (page.hasMore) item {
                    TextButton(onClick = { onLoadMore(false) }, enabled = canPage) { Text("Weitere Profile") }
                }
            }
        }
    }
}

internal fun savedPersonActivityLabels(row: SavedPersonRow): List<String> {
    val seen = row.lastSeenAt.take(10)
    val changed = row.latestChangeAt?.takeIf { row.recent }?.take(10)
    return buildList {
        if (changed == seen) {
            add("Gesehen und geändert: $seen")
        } else {
            add("Zuletzt gesehen: $seen")
            changed?.let { add("Geändert: $it") }
        }
        row.statusCheckedAt?.let {
            add("Letzte Statusbeobachtung: ${it.take(16).replace('T', ' ')} UTC")
        }
    }
}

@Composable
private fun SavedPersonCard(
    row: SavedPersonRow,
    enabled: Boolean,
    onProfile: (SavedPersonRow) -> Unit,
    onPreference: (SavedPersonRow, Preference) -> Unit,
    onCheckSingle: (SavedPersonRow) -> Unit,
) {
    val card = row.card
    var menu by remember(row.personId) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(
            Modifier.fillMaxWidth().padding(ShellMetrics.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShellMetrics.small),
        ) {
            Row(
                Modifier.weight(1f).clickable(enabled = enabled && card != null) {
                    if (card != null) onProfile(row)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProfileImage(card?.thumbnailUrl, card?.localPath,
                    Modifier.size(64.dp, 80.dp).clip(MaterialTheme.shapes.medium))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShellMetrics.gap)) {
                    Text(listOfNotNull(row.name, card?.age).joinToString(" · "),
                        style = MaterialTheme.typography.titleSmall)
                    Text(card?.city?.takeIf { it.isNotBlank() } ?: "Ort unbekannt",
                        style = MaterialTheme.typography.bodySmall)
                    Text(statusLabel(row.status) + if (row.listingCount > 1u) " · ${row.listingCount} Anzeigen" else "",
                        style = MaterialTheme.typography.labelSmall)
                    if (row.recent) Text(when (row.latestChangeType) {
                        "NEW_LISTING_FOR_PERSON" -> "Neue Anzeige"
                        "PROFILE_CREATED", "LISTING_FIRST_SNAPSHOT" ->
                            if (row.listingCount == 1u) "Neu" else "Geändert"
                        else -> "Geändert"
                    }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    savedPersonActivityLabels(row).forEach { label ->
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val isFav = row.preference == Preference.FAVORITE
                IconButton(onClick = { onPreference(row, if (isFav) Preference.LIKE else Preference.FAVORITE) }, enabled = enabled) {
                    Icon(if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (isFav) "Favorit entfernen" else "Favorit hinzufügen",
                        tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = enabled) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Weitere Aktionen")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (card != null) DropdownMenuItem(
                            text = { Text("Status prüfen") },
                            onClick = { menu = false; onCheckSingle(row) },
                        )
                        listOf(Preference.FAVORITE to "Favorit", Preference.LIKE to "Gefällt",
                            Preference.DISLIKE to "Nein", Preference.NONE to "Bewertung zurücknehmen").forEach { (target, title) ->
                            DropdownMenuItem(text = { Text(title) }, enabled = row.preference != target,
                                onClick = { menu = false; onPreference(row, target) })
                        }
                    }
                }
            }
        }
    }
}
