package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.SavedSearchCard
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.justify87.ladiesexplorer.core.SavedSearchInfo
import kotlinx.coroutines.flow.first

internal fun savedDeltaText(info: SavedSearchInfo): String {
    val delta = info.delta ?: return if (info.lastRunAt == null) "Noch nicht ausgeführt" else "Delta nicht verfügbar"
    if (delta.initial == true) return "Vergleichsbasis · ${delta.currentCount} Treffer"
    val diff = listOfNotNull(
        "+${delta.newCount} neu".takeIf { delta.newCount > 0u },
        "${delta.removedCount} nicht mehr dabei".takeIf { delta.removedCount > 0u },
    ).joinToString(" · ")
    return (if (diff.isNotBlank()) diff else if (delta.initial == null) "Vergleichsstatus unbekannt" else "Keine Änderungen") +
        " · ${delta.currentCount} Treffer"
}

@Composable
internal fun SavedSearchDialog(
    state: SavedSearchUiState,
    actionsEnabled: Boolean,
    onName: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dialog = state.dialog ?: return
    val deleting = dialog.kind == SavedDialogKind.Delete
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (dialog.kind) {
            SavedDialogKind.Create -> "Aktuelle Filter speichern"
            SavedDialogKind.Rename -> "Suche umbenennen"
            SavedDialogKind.Delete -> "Suche löschen?"
        }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (deleting) Text(dialog.name)
                else OutlinedTextField(dialog.name, onName, label = { Text("Name") },
                    singleLine = true, enabled = !state.busy)
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (state.operation == SavedOperation.Write) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = onConfirm,
            colors = ButtonDefaults.textButtonColors(contentColor = if (deleting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
            enabled = actionsEnabled && (deleting || dialog.name.isNotBlank() && dialog.name.length <= 100)) {
            Text(if (deleting) "Löschen" else "Speichern")
        } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.blockingNavigation) { Text("Abbrechen") } },
    )
}

@Composable
internal fun SavedSearchOverview(
    state: SavedSearchUiState,
    enabled: Boolean,
    controller: SavedSearchController,
    modifier: Modifier = Modifier,
) {
    val actions = enabled && !state.busy && state.listAvailable
    SavedSearchDialog(
        state = state,
        actionsEnabled = actions,
        onName = controller::dialogName,
        onConfirm = controller::confirmDialog,
        onDismiss = controller::dismissDialog,
    )
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = shellContentInset(), vertical = ShellMetrics.inset),
        verticalArrangement = Arrangement.spacedBy(ShellMetrics.small)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { controller.showCreateDialog() }, enabled = actions) { Text("Filter speichern") }
                TextButton(onClick = controller::refresh, enabled = !state.busy) { Text("Aktualisieren") }
            }
        }
        if (state.busy) item {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            when (state.operation) {
                SavedOperation.Check -> TextButton(onClick = controller::cancelCheck) { Text("Prüfung abbrechen") }
                SavedOperation.Cancelling -> Text("Prüfung wird beendet …")
                SavedOperation.Write -> Text("Änderung wird gespeichert …")
                else -> Text("Lädt …")
            }
        }
        if (state.dialog == null) state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (state.listAvailable && state.searches.isEmpty() && !state.busy) item { Text("Noch keine gespeicherte Suche.") }
        items(state.searches, key = { it.searchId }) { saved ->
            ScreenGroup {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(saved.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (saved.unreadNewResults) Text("Neu", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge)
                }
                Text(if (saved.definitionSupported) "${saved.city} · ${saved.radiusKm} km"
                    else "Importierte Definition nicht ausführbar", style = MaterialTheme.typography.bodySmall)
                Text(savedDeltaText(saved), color = MaterialTheme.colorScheme.primary)
                saved.lastRunAt?.let { Text("Letzter vollständiger Lauf: ${it.take(16)}", style = MaterialTheme.typography.labelSmall) }
                if (saved.localFilterSummary.isNotBlank()) Text(saved.localFilterSummary, style = MaterialTheme.typography.bodySmall)
                saved.lastError?.let { Text("Letzte Prüfung unvollständig/fehlgeschlagen: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { controller.openResults(saved) }, enabled = actions,
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Öffnen") }
                    OutlinedButton(onClick = { controller.check(saved) }, enabled = actions && saved.definitionSupported,
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Prüfen") }
                    TextButton(onClick = { controller.openEditor(saved) }, enabled = actions && saved.definitionSupported) { Text("Ändern") }
                    TextButton(onClick = { controller.showDialog(SavedDialogKind.Rename, saved) }, enabled = actions) { Text("Umbenennen") }
                    TextButton(onClick = { controller.showDialog(SavedDialogKind.Delete, saved) }, enabled = actions,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Löschen") }
                    if (saved.unreadNewResults) TextButton(
                        onClick = { controller.acknowledge(saved.searchId, saved.revision, fromResults = false) },
                        enabled = actions,
                        modifier = Modifier.heightIn(min = ShellMetrics.touch),
                    ) { Text("Gelesen") }
                }
            }
        }
    }
}

@Composable
internal fun SavedSearchResultsScreen(
    state: SavedSearchUiState,
    enabled: Boolean,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    onAcknowledge: (String, Long) -> Unit,
    onOpen: (SavedSearchCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val result = state.result ?: return
    // Restore the saved scroll position against loaded results, not an empty grid.
    val grid = rememberLazyGridState()
    if (!result.ready || state.resultDirty) {
        Column(modifier.fillMaxSize().padding(horizontal = shellContentInset(), vertical = ShellMetrics.section),
            verticalArrangement = Arrangement.spacedBy(ShellMetrics.small)) {
            if (state.busy || state.resultDirty) CircularProgressIndicator()
            else {
                Text(state.error ?: "Ergebnisse konnten nicht geladen werden", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { onRetry() }, enabled = enabled) { Text("Erneut versuchen") }
            }
        }
        return
    }
    val canPage = enabled && !state.busy && result.hasMore
    LaunchedEffect(grid, result, canPage, state.windowError) {
        if (canPage && state.windowError == null) {
            snapshotFlow {
                val layout = grid.layoutInfo
                nearDiscoveryEnd(layout.visibleItemsInfo.lastOrNull()?.index ?: -1, layout.totalItemsCount)
            }.first { it }
            onMore()
        }
    }
    val info = state.searches.firstOrNull { it.searchId == result.id }
    LazyVerticalGrid(columns = profileGridCells(), state = grid, modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = shellContentInset(), vertical = ShellMetrics.inset), horizontalArrangement = Arrangement.spacedBy(ShellMetrics.small),
        verticalArrangement = Arrangement.spacedBy(ShellMetrics.small)) {
        item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
            ScreenGroup {
                Text(info?.let(::savedDeltaText) ?: "${result.cards.size} geladene Treffer", style = MaterialTheme.typography.titleSmall)
                Text("${result.cards.size} geladen · aktuelle lokale Profildaten", style = MaterialTheme.typography.bodySmall)
                info?.lastError?.let { Text("Letzte Prüfung fehlgeschlagen: $it", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { onRetry() }, enabled = enabled && !state.busy) { Text("Aktualisieren") }
                if (info?.unreadNewResults == true && result.revision != null) TextButton(
                    onClick = { onAcknowledge(result.id, result.revision) },
                    enabled = enabled && !state.busy,
                    modifier = Modifier.heightIn(min = ShellMetrics.touch),
                ) { Text("Gelesen") }
            }
        }
        state.error?.let { error ->
            item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                Column { Text(error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { onRetry() }, enabled = enabled && !state.busy) { Text("Erneut versuchen") } }
            }
        }
        if (result.cards.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
            Text("Keine gespeicherten Treffer. Suche in der Übersicht prüfen.")
        }
        items(result.cards, key = { "result/${it.resultKey}" }) { card ->
            val listing = card.listingId
            val person = card.personId
            Column {
                ProfileGridCard(card.name, card.age, card.thumbnailUrl, card.localPath,
                    enabled && !state.busy && listing != null && person != null,
                    onOpen = {
                        if (listing != null && person != null) {
                            onOpen(card)
                        }
                    }, place = card.city)
                if (listing == null || person == null) Text("Kein lokales Profil",
                    style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
        if (state.busy || result.hasMore) item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
            if (state.busy) Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else TextButton(onClick = { onMore() }, enabled = canPage) { Text("Weitere Treffer") }
        }
    }
}
