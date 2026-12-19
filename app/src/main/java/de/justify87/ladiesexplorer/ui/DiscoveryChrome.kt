package de.justify87.ladiesexplorer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.justify87.ladiesexplorer.core.DiscoveryVisibility

@Composable
internal fun AvailabilityQuickChoice(availability: AvailabilityMode, enabled: Boolean,
    owner: Any?, onAvailability: (AvailabilityMode) -> Unit, modifier: Modifier = Modifier) {
    var opened by remember(owner, enabled) { mutableStateOf(false) }
    val latestOwner by rememberUpdatedState(owner)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestAction by rememberUpdatedState(onAvailability)
    DisposableEffect(Unit) { onDispose { opened = false } }
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val labelWidth = with(LocalDensity.current) {
        AvailabilityMode.entries.maxOf { measurer.measure(AnnotatedString(it.label + " ▾"), style).size.width }.toDp()
    }
    Box(modifier) {
        TextButton(onClick = { opened = true }, enabled = enabled,
            modifier = Modifier.sizeIn(minWidth = maxOf(ShellMetrics.touch, labelWidth + ShellMetrics.small * 2),
                minHeight = ShellMetrics.touch).shellFocus(),
            contentPadding = PaddingValues(horizontal = ShellMetrics.small)) {
            Text(availability.label + " ▾", style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = opened && enabled, onDismissRequest = { opened = false }) {
            AvailabilityMode.entries.forEach { mode ->
                DropdownMenuItem(text = { Text(if (mode == availability) "✓ ${mode.label}" else mode.label) },
                    modifier = Modifier.semantics { selected = mode == availability },
                    onClick = {
                        if (opened && latestEnabled && latestOwner == owner) {
                            opened = false
                            latestAction(mode)
                        }
                    })
            }
        }
    }
}

@Composable
internal fun DiscoverModeSwitcher(active: DiscoverMode, onSelect: (DiscoverMode) -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = shellContentInset())) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), color = scheme.surfaceContainer, shape = MaterialTheme.shapes.small) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            DiscoverMode.entries.forEach { mode ->
                val selected = mode == active
                Surface(Modifier.weight(1f).heightIn(min = ShellMetrics.touch).fillMaxHeight().shellFocus()
                    .selectable(selected = selected, role = Role.Tab, onClick = { if (!selected) onSelect(mode) }),
                    color = Color.Transparent,
                    shape = MaterialTheme.shapes.small) {
                    Box(Modifier.fillMaxSize().padding(ShellMetrics.gap), contentAlignment = Alignment.Center) {
                        Surface(Modifier.fillMaxSize(), color = if (selected) scheme.primaryContainer else Color.Transparent,
                            shape = MaterialTheme.shapes.extraSmall) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(mode.title, Modifier.padding(ShellMetrics.gap),
                                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun DiscoveryVisibility.label(): String = when (this) {
    DiscoveryVisibility.UNRATED -> "Unbewertete"
    DiscoveryVisibility.LIKED_OR_FAVORITE -> "Gefällt/Favorit"
    DiscoveryVisibility.ALL -> "Alle"
}

@Composable
internal fun DiscoveryVisibilitySwitch(
    active: DiscoveryVisibility,
    enabled: Boolean = true,
    onSelect: (DiscoveryVisibility) -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = shellContentInset()),
) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), color = scheme.surfaceContainer, shape = MaterialTheme.shapes.small) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            DiscoveryVisibility.entries.forEach { visibility ->
                val selected = visibility == active
                Surface(Modifier.weight(1f).heightIn(min = ShellMetrics.touch).fillMaxHeight().shellFocus()
                    .selectable(selected = selected, enabled = enabled, role = Role.Tab,
                        onClick = { if (!selected) onSelect(visibility) }),
                    color = Color.Transparent,
                    shape = MaterialTheme.shapes.small) {
                    Box(Modifier.fillMaxSize().padding(ShellMetrics.gap), contentAlignment = Alignment.Center) {
                        Surface(Modifier.fillMaxSize(), color = if (selected) scheme.primaryContainer else Color.Transparent,
                            shape = MaterialTheme.shapes.extraSmall) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(visibility.label(), Modifier.padding(ShellMetrics.gap),
                                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) scheme.onPrimaryContainer
                                    else if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscoveryHeaderControls(
    visibility: DiscoveryVisibility,
    visibilityEnabled: Boolean,
    onVisibility: (DiscoveryVisibility) -> Unit,
    mode: DiscoverMode,
    onMode: (DiscoverMode) -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = shellContentInset()),
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ShellMetrics.gap)) {
        DiscoveryVisibilitySwitch(visibility, visibilityEnabled, onVisibility, Modifier)
        DiscoverModeSwitcher(mode, onMode, Modifier)
    }
}

internal fun hasDiscoverySearchStatus(state: SearchUiState): Boolean =
    state.isSearching || state.error != null || state.response?.let { it.partial || !it.radiusVerified } == true

@Composable
internal fun DiscoverySearchRunStatus(state: SearchUiState, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val active = state.response
        if (!state.loadingPages) {
            searchPartialLabel(active)?.let { label ->
                Text(label, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium)
            }
        } else if (active != null && !active.radiusVerified) {
            Text("Radius nicht bestätigt", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium)
        }
        if (state.isSearching) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(searchProgressLabel(state) ?: "Suche läuft …",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onCancel, enabled = !state.searchCancelling,
                    modifier = Modifier.heightIn(min = ShellMetrics.touch)) {
                    Text(if (state.searchCancelling) "Wird beendet …" else "Abbrechen")
                }
            }
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}
