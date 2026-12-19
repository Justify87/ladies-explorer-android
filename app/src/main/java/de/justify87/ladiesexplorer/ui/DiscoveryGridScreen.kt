package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.DiscoveryCard
import de.justify87.ladiesexplorer.core.DiscoveryCursor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.justify87.ladiesexplorer.core.Preference

@Composable
internal fun DiscoveryGridScreen(
    discovery: DiscoverUiState,
    search: SearchUiState,
    onLoadMore: (DiscoveryCursor) -> Unit,
    onDecision: (DiscoveryCard, Preference) -> Unit,
    onUndo: () -> Unit,
    onProfile: (DiscoveryCard) -> Unit,
    chrome: @Composable () -> Unit,
    onCancelSearch: () -> Unit,
    modifier: Modifier = Modifier,
    touchGate: ProfileTouchGate? = null,
) {
    val contentInset = shellContentInset()
    val cards = discoveryMembership(discovery, search)
    val active = search.response != null
    val emptyState = discoveryEmptyState(discovery, search)
    val loadingResults = emptyState == DiscoveryEmptyState.Loading
    val enabled = !discovery.busy && !discovery.loading && !search.loading && !search.actionBusy
    val hasUndo = discovery.gridUndo != null
    val canUndo = hasUndo && enabled
    val pageCursor = if (active) null else discovery.nextCursor
    val canPage = pageCursor != null && enabled && !discovery.loadingMore
    val showPage = pageCursor != null && (cards.isNotEmpty() || !loadingResults)
    var anchorKey by rememberSaveable { mutableStateOf<String?>(null) }
    var anchorIndex by rememberSaveable { mutableIntStateOf(0) }
    var anchorOffset by rememberSaveable { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val inlineChrome = maxHeight < 360.dp || (maxHeight < 460.dp && LocalDensity.current.fontScale > 1.3f)
        val showStatus = hasDiscoverySearchStatus(search)
        val keys = buildList {
            if (inlineChrome) add("discovery-chrome")
            if (inlineChrome && hasUndo) add("grid-undo")
            if (showStatus) add("search-status")
            if (discovery.mutationError != null) add("mutation-error")
            if (discovery.error != null) add("error")
            if (cards.isEmpty()) add(if (loadingResults) "loading" else "empty")
            cards.forEach { add(gridAnchorKey(it.listingId)) }
            if (showPage) add("more")
        }
        val presentationContext = Triple(search.response?.searchRunId, discovery.globalVisibility, search.activeProjectionPending)
        val membershipUnknown = search.activeProjectionError != null || (discovery.error != null && cards.isEmpty())
        val listState = remember(presentationContext, membershipUnknown) {
            val (index, offset) = gridRestorePosition(keys, anchorKey, anchorIndex, anchorOffset)
            LazyGridState(index, offset)
        }
        fun currentAnchor(): Triple<String, Int, Int>? {
            val index = listState.firstVisibleItemIndex
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
            return Triple(gridAnchorKey(item.key), index, listState.firstVisibleItemScrollOffset)
        }
        fun saveAnchor(anchor: Triple<String, Int, Int>) {
            anchorKey = anchor.first
            anchorIndex = anchor.second
            anchorOffset = anchor.third
        }
        LaunchedEffect(listState, search.activeProjectionPending, membershipUnknown) {
            // A transient loading/error row must not replace the last valid listing anchor.
            if (!search.activeProjectionPending && !membershipUnknown) {
                snapshotFlow { currentAnchor() }.filterNotNull().collect { saveAnchor(it) }
            }
        }
        LaunchedEffect(listState, pageCursor, canPage, discovery.error) {
            if (pageCursor != null && canPage && discovery.error == null) {
                snapshotFlow {
                    val layout = listState.layoutInfo
                    nearDiscoveryEnd(layout.visibleItemsInfo.lastOrNull()?.index ?: -1, layout.totalItemsCount)
                }.first { it }
                onLoadMore(pageCursor)
            }
        }
        Column(Modifier.fillMaxSize()) {
            if (!inlineChrome) Box(Modifier.fillMaxWidth().padding(horizontal = contentInset)) { chrome() }
            if (!inlineChrome && hasUndo) GridUndoButton(canUndo, onUndo)
            // Context replacement must not retain outgoing images from an invalid membership.
            key(presentationContext, membershipUnknown) {
                LazyVerticalGrid(
                    columns = profileGridCells(),
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = contentInset, vertical = ShellMetrics.small),
                    horizontalArrangement = Arrangement.spacedBy(ShellMetrics.small),
                    verticalArrangement = Arrangement.spacedBy(ShellMetrics.small),
                ) {
                    if (inlineChrome) item(key = "discovery-chrome", span = { GridItemSpan(maxLineSpan) }) { chrome() }
                    if (inlineChrome && hasUndo) item(key = "grid-undo", span = { GridItemSpan(maxLineSpan) }) {
                        GridUndoButton(canUndo, onUndo)
                    }
                    if (showStatus) {
                        item(key = "search-status", span = { GridItemSpan(maxLineSpan) }) {
                            DiscoverySearchRunStatus(search, onCancelSearch)
                        }
                    }
                    discovery.mutationError?.let { message ->
                        item(key = "mutation-error", span = { GridItemSpan(maxLineSpan) }) {
                            Text(message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    discovery.error?.let { message ->
                        item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                            Text(message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (loadingResults && cards.isEmpty()) {
                        item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (cards.isEmpty()) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            Text(if (emptyState == DiscoveryEmptyState.Unknown) "Lokale Treffer unbekannt." else "Keine Treffer.",
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    items(cards, key = { it.listingId }) { card ->
                        ProfileGridCard(
                            name = card.name,
                            age = card.age,
                            thumbnailUrl = card.thumbnailUrl,
                            localPath = card.localPath,
                            preference = card.preference,
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(160), placementSpec = spring(stiffness = 500f), fadeOutSpec = tween(140)),
                            decisionOwner = card,
                            touchGate = touchGate,
                            enabled = enabled,
                            onOpen = {
                                currentAnchor()?.let(::saveAnchor)
                                onProfile(card)
                            },
                            onDecision = { target -> onDecision(card, target) },
                        )
                    }
                    if (showPage) {
                        item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                            if (discovery.loadingMore) {
                                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp))
                                }
                            } else {
                                TextButton(onClick = { pageCursor?.let(onLoadMore) }, enabled = canPage, modifier = Modifier.fillMaxWidth()) {
                                    Text("Weitere Profile")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun profileGridCells(): GridCells =
    GridCells.Adaptive(if (LocalDensity.current.fontScale >= 1.5f) 240.dp else 148.dp)

@Composable
private fun GridUndoButton(enabled: Boolean, onUndo: () -> Unit) {
    TextButton(onClick = onUndo, enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Letzte Entscheidung rückgängig")
    }
}

internal fun gridPreferenceLabel(preference: Preference): String = when (preference) {
    Preference.FAVORITE -> "Favorit"
    Preference.LIKE -> "Gefällt"
    Preference.NONE -> "Unbewertet"
    Preference.DISLIKE -> "Gefällt nicht"
}

@Composable
internal fun ProfileGridCard(
    name: String,
    age: String?,
    thumbnailUrl: String?,
    localPath: String?,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    place: String? = null,
    preference: Preference? = null,
    decisionOwner: Any? = null,
    onDecision: ((Preference) -> Unit)? = null,
    touchGate: ProfileTouchGate? = null,
) {
    if (preference == null || onDecision == null) {
        GridCardContent(name, age, place, thumbnailUrl, localPath, enabled, onOpen, modifier)
        return
    }
    var drag by remember(decisionOwner) { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 16.dp.toPx() }
    val shift by animateFloatAsState((drag * .18f).coerceIn(-limit, limit), label = "grid decision")
    PhotoGestureSurface(owner = decisionOwner, modifier = modifier.fillMaxWidth(),
        galleryEnabled = enabled, onSwipe = onDecision.takeIf { enabled }, onDrag = { drag = it },
        touchGate = touchGate) { hit ->
        val actions = Modifier.semantics {
            contentDescription = name.ifBlank { "Inserat" }
            stateDescription = gridPreferenceLabel(preference)
            if (enabled) customActions = listOf(
                CustomAccessibilityAction("Favorit") { onDecision(Preference.FAVORITE); true },
                CustomAccessibilityAction("Gefällt") { onDecision(Preference.LIKE); true },
                CustomAccessibilityAction("Gefällt nicht") { onDecision(Preference.DISLIKE); true },
                CustomAccessibilityAction("Bewertung entfernen") { onDecision(Preference.NONE); true },
            )
        }
        GridCardContent(name, age, null, thumbnailUrl, localPath, enabled, onOpen,
            Modifier.then(hit.photo), preference, shift, drag,
            decisionOwner = decisionOwner, interaction = Modifier.then(hit.previous).then(actions),
            onDecision = onDecision)
    }
}

@Composable
private fun GridCardContent(
    name: String, age: String?, place: String?, thumbnailUrl: String?, localPath: String?,
    enabled: Boolean, onOpen: () -> Unit, modifier: Modifier, preference: Preference? = null,
    shift: Float = 0f, drag: Float = 0f,
    decisionOwner: Any? = null, interaction: Modifier = Modifier,
    onDecision: ((Preference) -> Unit)? = null,
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Box(
        modifier.fillMaxWidth().heightIn(min = if (largeText) 220.dp else 0.dp)
            .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (preference == null) Modifier.shellFocus()
                .clickable(enabled = enabled, onClickLabel = "$name öffnen", onClick = onOpen) else Modifier),
    ) {
        Spacer(Modifier.fillMaxWidth().aspectRatio(1.03f))
        ProfileImage(thumbnailUrl, localPath, Modifier.matchParentSize().graphicsLayer { translationX = shift },
            description = "$name – Profilbild")
        if (preference != null) {
            if (preference == Preference.DISLIKE)
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .28f)))
            age?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    .background(Color.Black.copy(alpha = .78f), MaterialTheme.shapes.small).padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            GridPreferenceIcon(preference, Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (drag != 0f) {
                Text(if (drag > 0f) "Gefällt" else "Gefällt nicht",
                    modifier = Modifier.align(Alignment.Center)
                        .background(Color.Black.copy(alpha = .82f), MaterialTheme.shapes.small).padding(6.dp),
                    color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            // Revoke presses with their action snapshot without restarting the image request.
            key(decisionOwner) {
                Box(Modifier.matchParentSize().then(interaction).shellFocus()
                    .clickable(enabled = enabled, onClickLabel = "$name öffnen", onClick = onOpen))
                if (onDecision != null) {
                    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly) {
                        GridDecisionButton(Icons.Default.Close, "Nein",
                            selected = preference == Preference.DISLIKE, enabled = enabled,
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer) { onDecision(Preference.DISLIKE) }
                        GridDecisionButton(
                            if (preference == Preference.LIKE) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            "Gefällt", selected = preference == Preference.LIKE, enabled = enabled,
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer) { onDecision(Preference.LIKE) }
                        GridDecisionButton(
                            if (preference == Preference.FAVORITE) Icons.Default.Star else Icons.Default.StarBorder,
                            "Favorit", selected = preference == Preference.FAVORITE, enabled = enabled,
                            container = MaterialTheme.colorScheme.primaryContainer,
                            content = MaterialTheme.colorScheme.onPrimaryContainer) { onDecision(Preference.FAVORITE) }
                    }
                }
            }
        } else {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent, .44f to Color.Black.copy(alpha = .02f),
                1f to Color.Black.copy(alpha = .82f),
            )))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .65f), Color.Black.copy(alpha = .85f))))
                .padding(12.dp)) {
                Text(listOfNotNull(name.ifBlank { "Inserat" }, age?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                place?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun GridDecisionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    container: Color,
    content: Color,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled,
        modifier = Modifier.size(ShellMetrics.touch).shellFocus()) {
        Box(Modifier.size(32.dp).background(
            if (selected) container else Color.Black.copy(alpha = .76f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp),
                tint = if (selected) content else Color.White)
        }
    }
}

@Composable
private fun GridPreferenceIcon(preference: Preference, modifier: Modifier) {
    val (background, foreground, icon) = when (preference) {
        Preference.FAVORITE -> Triple(MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer, Icons.Default.Star)
        Preference.LIKE -> Triple(MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer, Icons.Default.Favorite)
        Preference.DISLIKE -> Triple(MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer, Icons.Default.Close)
        Preference.NONE -> Triple(Color.Black.copy(alpha = .82f),
            Color(0xFFD1D5DB), Icons.Default.FavoriteBorder)
    }
    Box(modifier.size(30.dp).background(background, CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp))
    }
}
