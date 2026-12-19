package de.justify87.ladiesexplorer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.justify87.ladiesexplorer.LadiesApplication
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import de.justify87.ladiesexplorer.core.*

@Composable
internal fun ProfileDetailScreen(
    state: SearchUiState,
    notes: Map<Long, NoteEditorState>,
    noteActions: NoteEditorActions,
    onPreference: (ProfileReadModel, Preference) -> Unit,
    isProfileCurrent: (ProfileReadModel) -> Boolean,
    onConfirmIdentity: (ProfileReadModel, Long) -> Unit,
    onCancelArchive: (Long, Long) -> Unit,
    onRetryProfile: () -> Unit,
    onRefreshProfile: (ProfileReadModel) -> Unit,
    onBack: () -> Unit,
    actionsBusy: Boolean,
    touchGate: ProfileTouchGate? = null,
    modifier: Modifier = Modifier,
    encounters: EncounterEditor? = null,
    prices: PriceEditor? = null,
) {
    val raw = state.profileRead
    val owner = raw?.let { it.profile.listingId to it.identity.personId }
    val filters = profileMatchContextForOwner(state.profileMatchContext, raw?.identity?.personId).encode()
    val context = LocalContext.current
    val app = context.applicationContext as LadiesApplication
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val started = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val preparation = remember(state.profileSessionId, started) {
        ProfilePreparationWindow(diagnostic = { app.coreStore.diagnostic("PREPARE", DiagnosticLevel.INFO, it) })
    }
    var heroSize by remember(state.profileSessionId) { mutableStateOf(IntSize.Zero) }
    val latestRaw by rememberUpdatedState(raw)
    val latestFilters by rememberUpdatedState(filters)
    SideEffect { preparation.retain(setOfNotNull(owner)) }
    DisposableEffect(preparation) { onDispose { preparation.clear() } }
    LaunchedEffect(preparation) {
        if (!started) return@LaunchedEffect
        try {
            var retainedPins = emptySet<String>()
            while (isActive) {
                val (pins, model) = snapshotFlow {
                    val wantedPins = preparation.pinnedVideos()
                    val candidate = latestRaw?.takeIf { heroSize.width > 0 && heroSize.height > 0 &&
                        !preparation.ready(it, latestFilters, heroSize) }
                    (wantedPins to candidate).takeIf { wantedPins != retainedPins || candidate != null }
                }.first { it != null } ?: continue
                app.galleryVideoFiles.retainPins(preparation, pins)
                retainedPins = pins
                if (model == null) continue
                val size = heroSize
                val currentFilters = latestFilters
                preparation.step(model, currentFilters, size,
                    { app.coreStore.prepareProfilePanels(model, currentFilters) },
                    { medium, remaining -> prepareProfileMedium(context, medium, size, remaining, preparation, model, "detail") },
                    accept = { latestRaw == model && size == heroSize && currentFilters == latestFilters })
                retainedPins = preparation.pinnedVideos()
                app.galleryVideoFiles.retainPins(preparation, retainedPins)
            }
        } finally {
            withContext(NonCancellable) { app.galleryVideoFiles.retainPins(preparation, emptySet()) }
        }
    }
    val prepared = preparation.displayed(owner)
    val displayed = prepared?.model
    val profile = displayed?.profile
    val projectionCurrent = displayed != null && displayed == raw && prepared.filters == filters
    val renderedProfile = raw.takeIf { projectionCurrent && !state.loading }
    val busy = actionsBusy || state.actionBusy || renderedProfile == null
    val detailListState = rememberLazyListState()
    val heroVisible by remember(detailListState) { derivedStateOf { profileHeroVisible(detailListState, "media") } }
    var photoRequest by remember { mutableIntStateOf(0) }
    val identity = displayed?.let { heroIdentity(it.profile, it.identity, it.fromArchive,
        it.media.any { medium -> medium.kind == "VIDEO" } || it.identity.hasVideo,
        it.person.preference) }
    var selectedMedia by remember(state.profileSessionId, owner) { mutableStateOf<ProfileMediaItem?>(null) }
    var fullImage by remember(state.profileSessionId, owner) { mutableStateOf<ProfileMediaItem?>(null) }
    var galleryMenu by remember(state.profileSessionId, owner, renderedProfile, selectedMedia?.presentationKey()) { mutableStateOf(false) }
    val latestSelected by rememberUpdatedState(selectedMedia)
    fullImage?.takeIf { item -> displayed?.media?.any { it.presentationKey() == item.presentationKey() } == true }
        ?.let { ProfileImageDialog(it) { fullImage = null } }
    var info by remember(state.profileSessionId, owner) { mutableStateOf(false) }
    if (info && identity != null) IdentityInfoDialog(identity) { info = false }
    val notices = buildList {
        if (state.loading || (raw != null && displayed == null)) add(ProfileNotice("Profil wird geladen", "Profil wird vorbereitet …"))
        if (prepared?.hasMediaFailures == true) add(ProfileNotice("Medienhinweis", "Einige Medien konnten nicht vorbereitet werden.", warning = true))
        state.error?.let { add(ProfileNotice("Profilfehler", it, warning = true)) }
        state.actionError?.let { add(ProfileNotice("Aktionsfehler", it, warning = true)) }
        if (state.retryProfileListingId != null) add(ProfileNotice("Profil erneut laden", "Profil konnte nicht vollständig geladen werden.",
            if (state.profileSourceRetryAllowed) "Online abrufen" else "Erneut laden",
            !state.actionBusy && !actionsBusy, onRetryProfile, warning = true))
        if (state.archiving) add(ProfileNotice("Medienarchiv", "Medien werden lokal archiviert", "Stoppen", true,
            { onCancelArchive(state.profileSessionId, state.profileArchiveAttempt) }))
        state.mediaWarning?.let { add(ProfileNotice("Archivhinweis", it, warning = true)) }
        if (actionsBusy || state.actionBusy) add(ProfileNotice("Wird verarbeitet", "Profilaktion wird verarbeitet."))
    }
    ProfileShell(modifier, detailListState, "media", hasRail = false, notices = notices,
        noticeOwner = listOf(state.profileSessionId, renderedProfile, state.retryProfileListingId, state.profileArchiveAttempt),
        header = { presentation, compactNotice, onNotice ->
            Row(Modifier.fillMaxSize().padding(start = ShellMetrics.gap, end = shellContentInset()),
                verticalAlignment = Alignment.CenterVertically) {
                ShellIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                val shown = identity.takeIf { presentation.identityInHeader }
                ProfileShellTitle(shown?.title ?: "Profil", shown?.compactSubtitle ?: "Profilansicht",
                    shown?.decisions.orEmpty(), presentation.budget.shortHeader, Modifier.weight(1f),
                    onClick = if (identity == null) null else ({ if (presentation.reading) photoRequest++ else info = true }))
                if (compactNotice != null) ProfileStatusButton(compactNotice, onNotice)
                if (presentation.photoShortcut && profile != null) ShellIconButton(onClick = { photoRequest++ }) {
                    Icon(Icons.Default.KeyboardArrowUp, "Zum Foto")
                }
                if (identity != null) Box {
                    ShellIconButton(onClick = { galleryMenu = true }) { Icon(Icons.Default.MoreVert, "Profilaktionen") }
                    DropdownMenu(expanded = galleryMenu, onDismissRequest = { galleryMenu = false }) {
                        DropdownMenuItem(text = { Text("Profil aktualisieren") }, enabled = !busy && !state.loading && !state.archiving,
                            onClick = { galleryMenu = false; renderedProfile?.takeIf(isProfileCurrent)?.let(onRefreshProfile) })
                        DropdownMenuItem(text = { Text("Vollständige Profilinformationen") },
                            onClick = { galleryMenu = false; info = true })
                        selectedMedia?.takeIf { it.kind == "IMAGE" }?.let { item ->
                            DropdownMenuItem(text = { Text("Bild groß anzeigen") }, enabled = !busy,
                                onClick = { galleryMenu = false; if (latestSelected == item && renderedProfile?.let(isProfileCurrent) == true) fullImage = item })
                        }
                        displayed.identity.profileUrl?.let { url ->
                            DropdownMenuItem(text = { Text("Originalprofil öffnen") }, enabled = !busy,
                                onClick = { galleryMenu = false; if (renderedProfile?.let(isProfileCurrent) == true) openExternal(context, url) })
                        }
                    }
                }
            }
        },
    ) { presentation ->
        SideEffect { heroSize = presentation.heroViewport }
        ProfileFlow(state = detailListState, model = displayed, filters = filters,
            profile = renderedProfile, actionsBusy = busy, notes = notes, noteActions = noteActions,
            isProfileCurrent = isProfileCurrent, onConfirmIdentity = onConfirmIdentity,
            modifier = Modifier.fillMaxSize(), paddedDetails = true, photoRequest = photoRequest,
            onGallerySelection = { selectedMedia = it }, encounters = encounters, prices = prices,
            preparedPanels = prepared?.panelsFor(filters, projectionCurrent),
            afterHeading = {
                if (profile != null) item(key = "actions") {
                    ProfileActionRail(displayed.person, busy) { preference ->
                        renderedProfile?.let { onPreference(it, preference) }
                    }
                }
                state.mediaArchive?.takeIf { it.failed > 0u || it.deferred > 0u }?.let { report ->
                    item(key = "archive-report") {
                        Text("Archiv: ${report.failed} fehlgeschlagen · ${report.deferred} zurückgestellt",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }) {
            if (raw != null) {
                item(key = "media") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = shellContentInset())) {
                        ProfileMediaHero(displayed?.media.orEmpty(), height = presentation.heroHeight,
                            selection = mediaSelection,
                            projectionAvailable = displayed != null,
                            preparedMedia = prepared?.media.orEmpty(), preparing = displayed == null,
                            onMediaRecovered = { key -> prepared?.let { preparation.recovered(it, key) } },
                            mediaRevision = prepared?.publicationToken,
                            presentationOwner = owner,
                            videoPlaybackEnabled = started && !state.actionBusy && !actionsBusy,
                            profile = renderedProfile, actionsEnabled = !busy,
                            isCurrent = { renderedProfile?.let(isProfileCurrent) == true },
                            preference = displayed?.person?.preference,
                            onFavorite = {
                                renderedProfile?.let {
                                    onPreference(it, if (it.person.preference == Preference.FAVORITE) Preference.LIKE else Preference.FAVORITE)
                                }
                            },
                            compact = presentation.budget.compactGallery,
                            touchGate = touchGate,
                            playbackVisible = heroVisible)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IdentityConfirmationDialog(
    target: Long,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Personen zusammenführen?") },
        text = {
            Text("Das Inserat wird mit Person #$target zusammengeführt. Die Entscheidung verändert Zuordnungen und die gemeinsame Historie. Bitte nur bei sicherer Identität bestätigen.")
        },
        confirmButton = { Button(enabled = enabled, onClick = onConfirm) { Text("Zusammenführen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
