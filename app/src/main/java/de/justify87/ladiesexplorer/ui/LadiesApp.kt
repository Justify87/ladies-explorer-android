package de.justify87.ladiesexplorer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import de.justify87.ladiesexplorer.core.CaptureMode
import de.justify87.ladiesexplorer.core.GlobalResultVisibility
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle


@Composable
fun LadiesApp(
    discoverVm: DiscoverViewModel,
    searchVm: SearchViewModel,
    savedVm: SavedViewModel,
    profileVm: ProfileViewModel,
    homeRepository: HomeRepository,
    onSaveDiagnostics: () -> Unit,
    onShareDiagnostics: () -> Unit,
    onSaveHar: () -> Unit,
    onShareHar: () -> Unit,
) {
    val home by homeRepository.state.collectAsStateWithLifecycle()
    val search by searchVm.searchUiState.collectAsStateWithLifecycle()
    val saved by searchVm.savedSearch.state.collectAsStateWithLifecycle()
    val discovery by discoverVm.discoverState.collectAsStateWithLifecycle()
    val map by discoverVm.mapState.collectAsStateWithLifecycle()
    val notes by profileVm.profileNotes.collectAsStateWithLifecycle()
    var route by rememberSaveable(stateSaver = listSaver<ShellRoute, String>(
        save = { it.encode() }, restore = { ShellRoute.decode(it) },
    )) { mutableStateOf(ShellRoute()) }
    val stateHolder = rememberSaveableStateHolder()
    val searchStateHolder = rememberSaveableStateHolder()
    var lastPresentedRun by rememberSaveable { mutableStateOf(search.response?.searchRunId) }
    LaunchedEffect(search.response?.searchRunId) {
        val run = search.response?.searchRunId
        if (run != null && run != lastPresentedRun) {
            lastPresentedRun = run
            if (!search.profileOpen && (route.root == RootDestination.Search || route.root == RootDestination.Discover)) {
                route = route.select(if (route.root == RootDestination.Discover) route.discovery
                    else if (route.discovery == DiscoverMode.Grid) DiscoverMode.Grid else DiscoverMode.Swipe)
            }
        }
    }
    // Refresh visible local projections after swipe persistence, without a new source search.
    val listVisible = !search.profileOpen && (route.root == RootDestination.Saved ||
        route.root == RootDestination.Discover && route.discovery == DiscoverMode.Grid)
    val mapVisible = route.mapVisible && !search.profileOpen
    LaunchedEffect(listVisible, mapVisible) {
        discoverVm.controller.setDiscoveryProjectionVisibility(listVisible, mapVisible)
    }
    val savedVisible = !search.profileOpen && route.root == RootDestination.Saved
    LaunchedEffect(savedVisible) {
        if (!savedVisible) savedVm.cancelSavedStatus()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val actionSurface = when {
        search.profileOpen -> ProfileActionSurface.NONE
        route.root == RootDestination.Settings -> ProfileActionSurface.SETTINGS
        route.root == RootDestination.Saved -> ProfileActionSurface.SAVED
        route.root == RootDestination.Discover && route.discovery == DiscoverMode.Grid -> ProfileActionSurface.GRID
        route.root == RootDestination.Discover && route.discovery == DiscoverMode.Map -> ProfileActionSurface.MAP
        route.root == RootDestination.Search && saved.pane == SearchPane.SavedResults -> ProfileActionSurface.SAVED_RESULTS
        route.root == RootDestination.Search && saved.pane == SearchPane.Filters -> ProfileActionSurface.SEARCH
        else -> ProfileActionSurface.NONE
    }
    val currentActionSurface by rememberUpdatedState(actionSurface)
    LaunchedEffect(actionSurface, route.settingsPane, lifecycle) {
        discoverVm.setProfileActionSurface(
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) actionSurface
            else ProfileActionSurface.NONE
        )
    }
    val profileTouchGate = remember { ProfileTouchGate() }
    val windowInfo = LocalWindowInfo.current
    val swipeShell = !search.profileOpen && route.root == RootDestination.Discover && route.discovery == DiscoverMode.Swipe
    val profileTouchEnabled = swipeShell || search.profileOpen ||
        (route.root == RootDestination.Discover && route.discovery == DiscoverMode.Grid)
    DisposableEffect(route, search.profileOpen, search.profileSessionId, discovery.swipeSessionId) {
        onDispose { profileTouchGate.invalidate() }
    }
    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }.collect { focused ->
            if (!focused) profileTouchGate.invalidate()
        }
    }
    val savedSearchRouteVisible = route.root == RootDestination.Search && !search.profileOpen
    val currentSavedSearchRouteVisible by rememberUpdatedState(savedSearchRouteVisible)
    DisposableEffect(lifecycle, discoverVm, searchVm, savedVm, profileVm) {
        fun publishVisibility() {
            val started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            searchVm.savedSearch.setVisible(currentSavedSearchRouteVisible && started)
            discoverVm.setProfileActionSurface(if (started) currentActionSurface else ProfileActionSurface.NONE)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_STOP) publishVisibility()
            if (event == Lifecycle.Event.ON_PAUSE) profileTouchGate.invalidate()
            if (event == Lifecycle.Event.ON_START) {
                profileVm.setProfilePresentationVisible(true)
                discoverVm.setLocationPreparationActive(true)
            }
            if (event == Lifecycle.Event.ON_STOP) {
                profileVm.setProfilePresentationVisible(false)
                discoverVm.setLocationPreparationActive(false)
                savedVm.cancelSavedStatus()
                searchVm.savedSearch.cancelCheck()
            }
        }
        lifecycle.addObserver(observer)
        publishVisibility()
        profileVm.setProfilePresentationVisible(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        discoverVm.setLocationPreparationActive(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        onDispose {
            lifecycle.removeObserver(observer)
            profileTouchGate.invalidate()
            profileVm.setProfilePresentationVisible(false)
            discoverVm.setLocationPreparationActive(false)
            searchVm.savedSearch.setVisible(false)
            discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
        }
    }

    // Root navigation preserves pagination and scroll state.
    fun selectRoot(destination: RootDestination) {
        if (profileVm.hasProfileEditor || route.root == destination || saved.blockingNavigation) return
        profileTouchGate.invalidate()
        if (swipeShell) discoverVm.controller.setSwipeVisible(false)
        discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
        searchVm.clearPreview()
        route = route.select(destination)
        // The explicit entry read also consumes any pending overview invalidation.
        if (destination == RootDestination.Search && saved.result == null) searchVm.refreshSearchDefinitions()
        searchVm.savedSearch.setVisible(destination == RootDestination.Search && !search.profileOpen &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        if (destination == RootDestination.Settings) homeRepository.refresh()
    }

    LaunchedEffect(route, home.httpCaptureMode, search.profileOpen) {
        if (route.root == RootDestination.Settings && route.settingsPane == SettingsPane.Diagnostics &&
            !search.profileOpen && home.httpCaptureMode != CaptureMode.OFF) {
            while (true) {
                delay(2_000)
                homeRepository.refreshCaptureStatus()
            }
        }
    }

    val pane = saved.pane
    LaunchedEffect(savedSearchRouteVisible, lifecycle) {
        searchVm.savedSearch.setVisible(savedSearchRouteVisible &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    val savedResultsOpen = route.root == RootDestination.Search && pane == SearchPane.SavedResults
    val savedEditorOpen = route.root == RootDestination.Search && pane == SearchPane.SavedEditor
    val savedOverviewOpen = route.root == RootDestination.Search && pane == SearchPane.SavedList
    var previousEditorSession by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(saved.editor?.session) {
        val old = previousEditorSession
        if (old != null && old != saved.editor?.session) searchStateHolder.removeState("editor/$old")
        previousEditorSession = saved.editor?.session
    }
    val renderedRoute = route
    val renderedProfileOpen = search.profileOpen
    val renderedProfileSession = search.profileSessionId
    val renderedRetryAction = search.detailRetryAction()
    fun back() {
        if (route != renderedRoute) return
        profileVm.encounters.edit?.let { profileVm.encounters.requestDismiss(it); return }
        profileVm.prices.edit?.let { profileVm.prices.requestDismiss(it); return }
        profileTouchGate.invalidate()
        // A delayed detail Back must never fall through to the root route after closing.
        if (renderedProfileOpen) {
            profileVm.closeProfile(renderedProfileSession)
            return
        }
        if (!search.profileOpen && (savedEditorOpen || savedOverviewOpen || savedResultsOpen)) {
            searchVm.savedSearch.back()
            return
        }
        when (route.backAction(search.profileOpen, savedResultsOpen)) {
            BackAction.CloseProfile -> profileVm.closeProfile(renderedProfileSession)
            BackAction.CloseSavedResults -> searchVm.savedSearch.back()
            BackAction.Navigate -> {
                if (swipeShell) discoverVm.controller.setSwipeVisible(false)
                discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
                searchVm.savedSearch.setVisible(false)
                route = route.back()
            }
            BackAction.System -> Unit
        }
    }
    // On the default swipe route, Back cancels an active touch or delegates to Android.
    BackHandler(enabled = profileVm.hasProfileEditor || savedEditorOpen || savedOverviewOpen ||
        route.backAction(search.profileOpen, savedResultsOpen) != BackAction.System ||
        (profileTouchEnabled && profileTouchGate.active)) { back() }

    EncounterEditorDialog(profileVm.encounters)
    PriceEditorDialog(profileVm.prices)

    Scaffold(
        modifier = if (profileTouchEnabled) Modifier.admitProfileTouches(profileTouchGate) {
            windowInfo.isWindowFocused && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        } else Modifier,
        topBar = {
            if (!search.profileOpen && !swipeShell) {
                val settingsNested = route.root == RootDestination.Settings && route.settingsPane != SettingsPane.Main
                val nested = savedResultsOpen || savedEditorOpen || savedOverviewOpen || settingsNested
                AppHeader(
                    title = when {
                        savedResultsOpen -> saved.searches.firstOrNull { it.searchId == saved.result?.id }?.name
                            ?: "Gespeicherte Ergebnisse"
                        savedEditorOpen -> "Suche bearbeiten"
                        savedOverviewOpen -> "Gespeicherte Suchen"
                        settingsNested -> route.settingsPane.title
                        route.root == RootDestination.Discover -> "Entdecken"
                        else -> "Ladies"
                    },
                    subtitle = if (route.root == RootDestination.Discover) {
                        if (search.response == null) "Lokaler Bestand" else "Aktive Suche"
                    } else route.root.title.takeIf { !nested },
                    onBack = if (nested) ({ back() }) else null,
                    backEnabled = saved.operation != SavedOperation.Write,
                ) {
                    if (route.root == RootDestination.Discover && route.discovery == DiscoverMode.Grid) {
                        ShellIconButton(onClick = discoverVm::refreshRenderedGrid,
                            enabled = discoveryIdle(discovery, search)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Aktualisieren")
                        }
                    } else if (route.root != RootDestination.Search && route.root != RootDestination.Discover) {
                        ShellIconButton(onClick = { selectRoot(RootDestination.Search) },
                            enabled = !saved.blockingNavigation && !profileVm.hasProfileEditor) {
                            Icon(Icons.Default.Search, contentDescription = "Suche öffnen")
                        }
                    }
                    if (route.root == RootDestination.Discover && route.discovery != DiscoverMode.Swipe) {
                        AvailabilityQuickChoice(search.headerAvailability(),
                            discoveryIdle(discovery, search) && search.defaultReady && !search.defaultSaving &&
                                !home.loading && !saved.busy,
                            null, searchVm::runDiscoveryAvailability)
                    }
                    if (route.root == RootDestination.Search && pane == SearchPane.Filters) {
                        ShellIconButton(onClick = { searchVm.savedSearch.open() },
                            enabled = !search.loading && !saved.blockingNavigation && !home.loading && !discovery.busy) {
                            BadgedBox(badge = { if (saved.searches.any { it.unreadNewResults }) Badge() }) {
                                Icon(Icons.Default.Bookmarks, contentDescription = if (saved.searches.any { it.unreadNewResults })
                                    "Gespeicherte Suchen, neue Ergebnisse" else "Gespeicherte Suchen")
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (!search.profileOpen && !swipeShell) RootNavigation(
                active = route.root,
                navigationEnabled = !saved.blockingNavigation && !profileVm.hasProfileEditor,
                unreadSearch = saved.searches.any { it.unreadNewResults },
                onSelect = ::selectRoot,
            )
        },
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            .imePadding()
        if (search.profileOpen) {
            key(search.profileSessionId) {
                ProfileDetailScreen(
                    state = search,
                    notes = notes,
                    noteActions = profileVm.noteActions,
                    encounters = profileVm.encounters, prices = profileVm.prices,
                    onPreference = { profile, preference ->
                        profileVm.chooseDetailPreference(profile, renderedProfileSession, preference)
                    },
                    isProfileCurrent = { profile ->
                        profileVm.isDetailProfileCurrent(profile, renderedProfileSession)
                    },
                    onConfirmIdentity = { profile, target ->
                        profileVm.confirmDetailIdentity(profile, renderedProfileSession, target)
                    },
                    onCancelArchive = profileVm::cancelMediaArchive,
                    onRetryProfile = { renderedRetryAction?.let(profileVm::retryProfileProjection) },
                    onRefreshProfile = { profile ->
                        profileVm.refreshStandaloneProfile(profile, renderedProfileSession)
                    },
                    onBack = { profileVm.closeProfile(renderedProfileSession) },
                    actionsBusy = discovery.busy,
                    touchGate = profileTouchGate,
                    modifier = modifier,
                )
            }
        } else {
            stateHolder.SaveableStateProvider(route.stateKey) {
                when (route.root) {
                    RootDestination.Discover -> Column(modifier = modifier) {
                        if (route.discovery == DiscoverMode.Swipe) {
                            DiscoverScreen(
                                state = discovery,
                                notes = notes,
                                noteActions = profileVm.noteActions,
                                encounters = profileVm.encounters, prices = profileVm.prices,
                                search = search,
                                rootNavigation = {
                                    RootNavigation(active = route.root,
                                        navigationEnabled = !saved.blockingNavigation && !profileVm.hasProfileEditor,
                                        unreadSearch = saved.searches.any { it.unreadNewResults }, onSelect = ::selectRoot)
                                },
                                onSelectMode = { mode ->
                                    if (!profileVm.hasProfileEditor && route.root == RootDestination.Discover && route.discovery == DiscoverMode.Swipe &&
                                        mode != DiscoverMode.Swipe) {
                                        profileTouchGate.invalidate()
                                        discoverVm.controller.setSwipeVisible(false)
                                        discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
                                        route = route.select(mode)
                                    }
                                },
                                availabilityEnabled = !search.loading && !home.loading && !discovery.busy && !saved.busy,
                                onAvailability = searchVm::runSwipeAvailability,
                                onCancelSearch = searchVm::cancelActiveSearch,
                                onRefresh = discoverVm::refreshSwipe,
                                onReset = discoverVm::resetSwipe,
                                onUndo = discoverVm::undoSwipe,
                                onSwipeRestoreConsumed = discoverVm::consumeSwipePresentation,
                                onReplayLikes = discoverVm::setReplayLikes,
                                onSkip = discoverVm::skipCard,
                                onChoose = profileVm::chooseSwipePreference,
                                onSwipeVisibility = discoverVm.controller::setSwipeVisible,
                                onRenderedSwipe = discoverVm.controller::publishRenderedSwipe,
                                onProjectionMismatch = discoverVm::reconcileSwipeProjection,
                                onConfirmIdentity = profileVm::confirmSwipeIdentity,
                                onSnapshotChanged = discoverVm.controller::markSwipeSnapshotChanged,
                                isProfileCurrent = profileVm::isSwipeProfileCurrent,
                                touchGate = profileTouchGate,
                                modifier = Modifier.weight(1f),
                            )
                        } else if (route.discovery == DiscoverMode.Grid) {
                            key(search.response?.searchRunId) {
                                DiscoveryGridScreen(
                                    discovery = discovery,
                                    search = search,
                                    onLoadMore = discoverVm::loadMoreDiscovery,
                                    onDecision = discoverVm::chooseGridPreference,
                                    onUndo = discoverVm::undoGridPreference,
                                    touchGate = profileTouchGate,
                                    onProfile = { card ->
                                        if (route == renderedRoute && discoverVm.openGridProfile(card)) {
                                            profileTouchGate.invalidate()
                                            route = route.openSwipe()
                                        }
                                    },
                                    chrome = {
                                        DiscoverModeSwitcher(DiscoverMode.Grid, { mode ->
                                            profileTouchGate.invalidate()
                                            discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
                                            route = route.select(mode)
                                        }, Modifier)
                                    },
                                    onCancelSearch = searchVm::cancelActiveSearch,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            key(search.response?.searchRunId) {
                                MapScreen(
                                    state = map,
                                    search = search,
                                    onCancelSearch = searchVm::cancelActiveSearch,
                                    onCancel = discoverVm::cancelRenderedMapResolution,
                                    membershipCurrent = map.membership != null &&
                                        map.membership == currentMapMembership(discovery, search),
                                    onProfile = { profile ->
                                        if (route == renderedRoute && discoverVm.openMapProfile(profile)) {
                                            profileTouchGate.invalidate()
                                            route = route.openSwipe()
                                        }
                                    },
                                    onMode = { mode ->
                                        discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
                                        route = route.select(mode)
                                    },
                                    profileEnabled = !discovery.busy && !discovery.loading && !search.loading && !search.actionBusy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    RootDestination.Search -> searchStateHolder.SaveableStateProvider(
                        when (pane) {
                            SearchPane.SavedResults -> "results/${saved.result?.id}"
                            SearchPane.SavedEditor -> "editor/${saved.editor?.session}"
                            else -> pane.name
                        }
                    ) { when (pane) {
                    SearchPane.SavedList -> SavedSearchOverview(
                        state = saved, enabled = !search.loading && !home.loading && !discovery.busy,
                        controller = searchVm.savedSearch, modifier = modifier)
                    SearchPane.SavedResults -> key(saved.result?.id) {
                        SavedSearchResultsScreen(saved, !discovery.busy && !search.loading && !home.loading,
                            onMore = searchVm.savedSearch::more, onRetry = searchVm.savedSearch::retryResults,
                            onAcknowledge = { id, revision -> searchVm.savedSearch.acknowledge(id, revision, fromResults = true) },
                            onOpen = profileVm::openSavedSearchProfile, modifier = modifier)
                    }
                    else -> SearchScreen(
                        search = search, saved = saved,
                        canStartSearch = !home.loading && !discovery.busy,
                        canEditDraft = searchEditable(search, saved),
                        onDraftChange = if (pane == SearchPane.SavedEditor) {
                            searchVm.savedSearch::editDraft
                        } else searchVm::editSearchDraft,
                        onReset = searchVm::resetSearchDraft,
                        onSaveDefault = searchVm::saveSearchDefault,
                        onPreviewStart = searchVm::beginPreview,
                        onPreviewStop = searchVm::endPreview,
                        onSearch = searchVm::submitSearch,
                        onCancelSearch = searchVm::cancelActiveSearch,
                        onSave = searchVm.savedSearch::saveEditor,
                        onName = searchVm.savedSearch::editName,
                        onCancelEdit = searchVm.savedSearch::cancelEditor,
                        onProfile = profileVm::openSearchResultProfile,
                        modifier = modifier,
                    )
                    } }
                    RootDestination.Saved -> SavedPeopleScreen(
                        state = discovery,
                        controlsEnabled = discoveryIdle(discovery, search),
                        onKind = savedVm::selectSavedKind,
                        onSort = savedVm::selectSavedSort,
                        onRefresh = savedVm::refreshRenderedSavedPeople,
                        onProfile = profileVm::openSavedPersonProfile,
                        onPreference = savedVm::choosePreference,
                        onLoadMore = savedVm::loadMoreSavedPeople,
                        onCheckAll = savedVm::checkAllSavedStatus,
                        onCheckSingle = savedVm::checkSingleSavedStatus,
                        onCancelCheck = savedVm::cancelSavedStatus,
                        modifier = modifier,
                    )
                    RootDestination.Settings -> {
                        SettingsScreen(
                            pane = route.settingsPane,
                            onOpenPane = { pane ->
                                if (route == renderedRoute && route.settingsPane == SettingsPane.Main) {
                                    discoverVm.setProfileActionSurface(ProfileActionSurface.NONE)
                                    route = route.openSettings(pane)
                                    if (pane == SettingsPane.Diagnostics) homeRepository.refresh()
                                }
                            },
                            globalVisibility = discovery.globalVisibility,
                            visibilityEnabled = !home.loading && discoveryIdle(discovery, search),
                            onGlobalVisibility = discoverVm::setSettingsGlobalVisibility,
                            state=home,
                            replayLikes = discovery.replayLikes,
                            replayEnabled = !home.loading && discoveryIdle(discovery, search),
                            onReplayLikes = discoverVm::setSettingsReplayLikes,
                            onRefresh=homeRepository::refresh,
                            onSaveDiagnostics=onSaveDiagnostics,
                            onShareDiagnostics=onShareDiagnostics,
                            onDebugLogging=homeRepository::setDebugLoggingEnabled,
                            onCaptureMode=homeRepository::setHttpCaptureMode,
                            onClearHar=homeRepository::clearHttpCapture,
                            onSaveHar=onSaveHar,
                            onShareHar=onShareHar,
                            modifier=modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    pane: SettingsPane,
    onOpenPane: (SettingsPane) -> Unit,
    globalVisibility: GlobalResultVisibility,
    visibilityEnabled: Boolean,
    onGlobalVisibility: (GlobalResultVisibility) -> Unit,
    state: HomeUiState,
    replayLikes: Boolean,
    replayEnabled: Boolean,
    onReplayLikes: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onSaveDiagnostics: () -> Unit,
    onShareDiagnostics: () -> Unit,
    onDebugLogging: (Boolean) -> Unit,
    onCaptureMode: (CaptureMode) -> Unit,
    onClearHar: () -> Unit,
    onSaveHar: () -> Unit,
    onShareHar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState())
            .padding(horizontal = shellContentInset(), vertical = ShellMetrics.section),
        verticalArrangement = Arrangement.spacedBy(ShellMetrics.section),
    ) {
        when (pane) {
            SettingsPane.Main -> {
                for (destination in listOf(SettingsPane.Search, SettingsPane.Discovery, SettingsPane.Diagnostics)) {
                    OutlinedButton(
                        onClick = { onOpenPane(destination) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(destination.title) }
                }
            }
            SettingsPane.Search -> ScreenGroup("Ergebnissichtbarkeit") {
                SettingsToggle("Likes ausblenden", "In allen Entdecken-Ansichten", globalVisibility.hideLikes, visibilityEnabled) {
                    onGlobalVisibility(globalVisibility.copy(hideLikes = it))
                }
                SettingsToggle("Dislikes ausblenden", "In allen Entdecken-Ansichten", globalVisibility.hideDislikes, visibilityEnabled) {
                    onGlobalVisibility(globalVisibility.copy(hideDislikes = it))
                }
                Text("Wirkt zusätzlich zu den Filtern der ausgeführten Suche. Gespeicherte Personen und Suchdefinitionen bleiben unverändert.",
                    style = MaterialTheme.typography.bodySmall)
            }
            SettingsPane.Discovery -> ScreenGroup("Swipe") {
                SettingsToggle("Likes erneut zeigen", "Bereits gelikte Profile im Swipe-Deck, sofern nicht ausgeblendet",
                    replayLikes, replayEnabled, onReplayLikes)
            }
            SettingsPane.Diagnostics -> {
                ScreenGroup("Lokale Datenbasis") {
                    Text("Personen, Inserate und Historie liegen in der Rust-eigenen SQLite-Datenbank.",
                        style = MaterialTheme.typography.bodySmall)
                    if (state.loading) CircularProgressIndicator()
                    state.error?.let { Text("Fehler: $it", color = MaterialTheme.colorScheme.error) }
                    val schema = state.schemaVersion
                    if (schema == null) Text("Datenbankstatus noch nicht bekannt.")
                    else {
                        Text("Datenbankschema: v$schema", style = MaterialTheme.typography.titleSmall)
                        Text("Personen: ${state.personCount} · Quellenprofile: ${state.sourceProfileCount} · Inserate: ${state.listingCount}")
                    }
                    OutlinedButton(onClick = onRefresh, enabled = !state.loading,
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Datenbankstatus aktualisieren") }
                }
                ScreenGroup("Diagnose") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Debug-Details")
                            Text(if (state.debugLoggingEnabled) "DEBUG" else "INFO", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = state.debugLoggingEnabled, onCheckedChange = onDebugLogging,
                            modifier = Modifier.semantics { contentDescription = "Debug-Details" })
                    }
                    Text("Debug-Protokolle können persönliche Inhalte enthalten. Teile sie nur bewusst.",
                        style = MaterialTheme.typography.bodySmall)
                    state.diagnosticLastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text(if (state.diagnosticAvailable) "Log-Datei: ${state.diagnosticSizeBytes} Bytes"
                        else "Noch keine Log-Datei vorhanden.", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSaveDiagnostics, enabled = state.diagnosticAvailable,
                            modifier = Modifier.heightIn(min = 48.dp)) { Text("Debug-Log speichern") }
                        TextButton(onClick = onShareDiagnostics, enabled = state.diagnosticAvailable,
                            modifier = Modifier.heightIn(min = 48.dp)) { Text("Debug-Log teilen") }
                    }
                }
                ScreenGroup("HTTP-Aufzeichnung") {
                    Text("Standardmäßig aus – auch nach jedem Neustart. HTML/JSON können personenbezogene Daten enthalten. HAR-Dateien nur bewusst exportieren und teilen.",
                        style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(CaptureMode.OFF to "Aus", CaptureMode.METADATA to "Metadaten", CaptureMode.TEXT to "Mit Textantworten")
                            .forEach { (mode, label) ->
                                ScreenChoice(selected = state.httpCaptureMode == mode, enabled = true,
                                    onClick = { onCaptureMode(mode) }, label = { Text(label) })
                            }
                    }
                    Text("Aufzeichnung: ${state.httpCaptureEntries} Requests · ${state.httpCaptureBytes} Bytes / 25 MiB",
                        style = MaterialTheme.typography.bodySmall)
                    if (state.httpCaptureStopped) Text("Sitzungslimit erreicht. Export weiter möglich; zum Neustart Aufzeichnung löschen.",
                        color = MaterialTheme.colorScheme.error)
                    state.httpCaptureError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSaveHar, enabled = state.httpCaptureEntries > 0u,
                            modifier = Modifier.heightIn(min = 48.dp)) { Text("HAR speichern") }
                        TextButton(onClick = onShareHar, enabled = state.httpCaptureEntries > 0u,
                            modifier = Modifier.heightIn(min = 48.dp)) { Text("HAR teilen") }
                    }
                    TextButton(onClick = onClearHar, enabled = state.httpCaptureEntries > 0u || state.httpCaptureStopped,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text("Aufzeichnung löschen")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = title })
    }
}
