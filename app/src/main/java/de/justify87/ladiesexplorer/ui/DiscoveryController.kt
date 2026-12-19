package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Entdecken-Pipeline: Epoche, Schreib- und Projektionsablauf, Swipe-Zulassung sowie die
 * davon abhängigen Karten- und „Meine Suchen“-Controller. Bereichs-ViewModels teilen sich
 * eine Instanz; Profil und Suche melden sich über die `internal var`-Haken an.
 */
class DiscoveryController(
    internal val core: CoreStore,
    internal val home: HomeRepository,
    private val discovery: DiscoveryRepository,
    private val scope: CoroutineScope,
) {
    internal val discoverFlow = discovery.discover
    internal val searchFlow = discovery.search
    private val _discoverState = discoverFlow
    private val _searchUiState = searchFlow

    internal var profileEditorOpen: () -> Boolean = { false }
    internal var onSourceSearchFinished: () -> Unit = {}
    internal var invalidateProfileRequest: () -> Unit = {}
    internal var cancelSearchWork: () -> Unit = {}
    internal val hasProfileEditor get() = profileEditorOpen()

    internal var discoveryEpoch = 0L
    internal var swipeVisible = false
    internal var renderedSwipe: ProfileReadModel? = null
    internal var localWindow = 0
    internal val savedWindows = SavedWindowMemory()
    internal val swipeSession = SwipeSession()

    internal val map = MapController(core, discovery, scope) { refreshDiscovery() }

    internal val savedSearch = SavedSearchController(
        scope = scope,
        store = SavedSearchStore(core),
        canOperate = { !hasProfileEditor && _searchUiState.value.defaultReady && !_searchUiState.value.defaultSaving && !_searchUiState.value.loading && !home.state.value.loading && !_discoverState.value.busy && !_searchUiState.value.profileOpen },
        ordinaryDraft = { SearchDraft.from(_searchUiState.value) },
        onSourceFinished = { onSourceSearchFinished() },
    )

    internal val discoveryPublisher by lazy {
        DiscoveryProjectionPublisher(
            _searchUiState, _discoverState, swipeSession, { discoveryEpoch },
            { localWindow = maxOf(localWindow, it) }, ::discoveryPage, ::savedPage,
        )
    }

    internal val swipeInvalidation by lazy {
        SwipeProjectionInvalidation(savedSearch::refreshProjection,
            { refreshDiscoveryAfter(null, background = swipeVisible) }, map::ensure)
    }

    @JvmName("applySwipeVisible")
    internal fun setSwipeVisible(visible: Boolean) {
        if (swipeVisible == visible) return
        swipeVisible = visible
        renderedSwipe = null
        _discoverState.update {
            val window = swipeReadWindow(it.cards).map { card -> card.listingId }.toSet()
            it.copy(swipeSessionId = it.swipeSessionId + 1,
                localProfileReloadIds = if (visible) it.localProfileReloadIds else window,
                localProfileStrictIds = it.localProfileStrictIds.intersect(window))
        }
    }

    internal fun publishRenderedSwipe(profile: ProfileReadModel?) {
        renderedSwipe = profile?.takeIf {
            swipeVisible && currentSwipeProfileCard(_discoverState.value, _searchUiState.value.loading, it) != null &&
                !_searchUiState.value.profileOpen
        }
    }

    internal fun admittedSwipe(profile: ProfileReadModel): DiscoveryCard? =
        if (!swipeVisible || renderedSwipe != profile || _searchUiState.value.profileOpen) null
        else currentSwipeProfileCard(_discoverState.value, _searchUiState.value.loading, profile)

    internal fun admittedDeck(): Boolean =
        !hasProfileEditor && swipeVisible && !_searchUiState.value.profileOpen &&
            !_discoverState.value.busy && !_discoverState.value.loading && !_searchUiState.value.loading

    internal fun admittedTraversal(listingId: Long, ownerId: Long): DiscoveryCard? =
        if (!admittedDeck()) null
        else _discoverState.value.cards.firstOrNull()?.takeIf { it.listingId == listingId && it.personId == ownerId }

    internal fun invalidateSwipeProfilesLocally(strictListing: Long? = null) {
        renderedSwipe = null
        _discoverState.update {
            val window = swipeReadWindow(it.cards).map { card -> card.listingId }.toSet()
            val strict = it.localProfileStrictIds.intersect(window) + listOfNotNull(strictListing)
            it.copy(swipeSessionId = it.swipeSessionId + 1, swipeProfileRevision = it.swipeProfileRevision + 1,
                localProfileReloadIds = window + strict, localProfileStrictIds = strict)
        }
    }

    internal fun invalidateSwipeActions(invalidateProfiles: Boolean = false, clearMergeNotice: Boolean = true) {
        renderedSwipe = null
        _discoverState.update { it.copy(swipeSessionId = it.swipeSessionId + 1,
            swipeProfileRevision = it.swipeProfileRevision + if (invalidateProfiles) 1 else 0,
            localProfileReloadIds = if (invalidateProfiles) emptySet() else it.localProfileReloadIds,
            localProfileStrictIds = if (invalidateProfiles) emptySet() else it.localProfileStrictIds,
            mergeNotice = if (clearMergeNotice) null else it.mergeNotice,
            pendingMergeListingId = if (clearMergeNotice) null else it.pendingMergeListingId) }
    }

    internal suspend fun discoveryPage(): DiscoveryProjection {
        val active = _searchUiState.value.response
        val visibility = _discoverState.value.visibility
        if (active == null) {
            return DiscoveryProjection(null, emptyList(), readDiscoveryWindow(localWindow) { cursor ->
                core.discoveryCards(cursor = cursor, visibility = visibility)
            }, visibility)
        }
        val visible = core.activeSearchCards(active.searchRunId, active.local, visibility)
        return DiscoveryProjection(active.searchRunId, visible, DiscoveryPage(visible, null), visibility)
    }

    internal suspend fun savedPage(): SavedPeopleWindow {
        val state = _discoverState.value
        return core.savedPeopleWindow(state.savedKind, state.savedSort,
            savedWindows.limits(state.savedKind, state.savedSort))
    }

    internal suspend fun projectDiscovery(epoch: Long): Boolean {
        val result = discoveryPublisher.project(epoch)
        if (epoch == discoveryEpoch) map.refresh()
        return result
    }

    fun markSwipeSnapshotChanged(oldWindow: Boolean) {
        // A late completion revokes replacement data without recursively cancelling its native work.
        renderedSwipe = null
        if (oldWindow) _discoverState.update {
            it.copy(swipeSessionId = it.swipeSessionId + 1, swipeExternalRevision = it.swipeExternalRevision + 1)
        }
        swipeInvalidation.sourceCompleted()
    }

    fun setDiscoveryProjectionVisibility(listVisible: Boolean, mapVisible: Boolean) {
        swipeInvalidation.setVisibility(listVisible, mapVisible)
    }

    fun refreshDiscovery() = refreshDiscoveryAfter(null)


    internal fun refreshDiscoveryAfter(message: String?, background: Boolean = false) {
        if (!swipeInvalidation.beginDiscovery(_discoverState.value.busy)) return
        val epoch = ++discoveryEpoch
        if (!background) _discoverState.update {
            it.copy(loading = true, loadingMore = false, savedLoadingMore = false, savedRecentLoadingMore = false)
        }
        scope.launch {
            try {
                if (background) {
                    discoveryPublisher.project(epoch, background = true)
                    if (epoch == discoveryEpoch) map.refresh()
                } else projectDiscovery(epoch)
                if (epoch == discoveryEpoch && message != null) _discoverState.update { it.copy(mutationError = message) }
            } finally {
                if (epoch == discoveryEpoch) _discoverState.update { it.copy(loading = false) }
            }
        }
    }

    /** A committed write and failed projection are distinct outcomes. */
    internal fun mutateDiscovery(
        failureLabel: String,
        write: suspend () -> Unit,
        afterWrite: suspend () -> Unit = {},
        onWriteFailure: () -> Unit = {},
        onFailure: (String) -> Unit = {},
        refreshProfileWindow: Boolean = true,
        recoverWriteFailure: suspend () -> Unit = {},
        localRecordOnly: Boolean = false,
        retainGridUndo: Boolean = false,
    ) {
        invalidateSwipeActions(clearMergeNotice = !localRecordOnly)
        val epoch = ++discoveryEpoch
        _discoverState.update { it.copy(busy = true, loading = false, mutationError = null,
            gridUndo = if (retainGridUndo) it.gridUndo else null,
            loadingMore = false, savedLoadingMore = false, savedRecentLoadingMore = false) }
        scope.launch {
            var message: String? = null
            var retryProjection = false
            try {
                val outcome = writeAndProject(
                    write = write,
                    project = {
                        if (!localRecordOnly) check(projectDiscovery(epoch)) { "Ansicht konnte nicht vollständig aktualisiert werden." }
                    },
                    afterWrite = {
                        // Revision can change without a membership change.
                        if (!localRecordOnly) {
                            savedSearch.refreshProjection()
                            if (refreshProfileWindow) invalidateSwipeProfilesLocally()
                        }
                        afterWrite()
                    },
                    onWriteFailure = onWriteFailure,
                    recoverWriteFailure = {
                        if (!localRecordOnly) {
                            invalidateSwipeProfilesLocally()
                            savedSearch.refreshProjection()
                        }
                        recoverWriteFailure()
                    },
                )
                when (outcome) {
                    is DiscoveryMutationOutcome.WriteFailed -> {
                        message = outcome.failure.message ?: failureLabel
                        retryProjection = outcome.projectionFailure != null
                    }
                    is DiscoveryMutationOutcome.ProjectionFailed -> {
                        // Feed recovery is independent; report detail failure at mutation level.
                        if (outcome.detailFailed) message = "Änderung gespeichert; Profil konnte nicht vollständig aktualisiert werden."
                        retryProjection = outcome.feedFailed
                    }
                    DiscoveryMutationOutcome.Success -> Unit
                }
            } finally {
                if (epoch == discoveryEpoch) {
                    _discoverState.update { it.copy(busy = false, mutationError = message,
                        canUndoSwipe = swipeSession.last != null) }
                    message?.let(onFailure)
                    if (retryProjection || swipeInvalidation.pending) refreshDiscoveryAfter(message)
                }
            }
        }
    }
}
