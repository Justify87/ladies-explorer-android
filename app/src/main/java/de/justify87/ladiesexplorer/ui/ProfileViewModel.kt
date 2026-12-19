package de.justify87.ladiesexplorer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Profil: Anzeige, Notizen, Begegnungen, Preislisten, Identität und Profilentscheidungen. */
class ProfileViewModel(private val c: DiscoveryController) : ViewModel() {
    private val core = c.core
    private val home = c.home
    private val _discoverState = c.discoverFlow
    private val _searchUiState = c.searchFlow
    private val map get() = c.map
    private val swipeSession get() = c.swipeSession
    private val savedSearch get() = c.savedSearch

    private val _profileNotes = MutableStateFlow<Map<Long, NoteEditorState>>(emptyMap())
    internal val profileNotes: StateFlow<Map<Long, NoteEditorState>> = _profileNotes
    private val noteReadTickets = NoteReadTickets()
    internal val noteActions = NoteEditorActions(::loadProfileNote, ::editProfileNote)
    internal val encounters: EncounterEditor = EncounterEditor(
        ::isProfileContextCurrent, core::encounters, ::submitEncounter, { !hasProfileEditor },
    )
    internal val prices: PriceEditor = PriceEditor(
        ::isProfileContextCurrent, core::priceOverview, ::submitPrice, { !hasProfileEditor },
    )
    internal val hasProfileEditor get() = encounters.edit != null || prices.edit != null

    private fun <R, V, D, S> submitProfileRecord(
        editor: ProfileRecordEditor<R, V, D, S>,
        edit: ProfileRecordEdit<R, D>,
        failureLabel: String,
        write: suspend () -> Unit,
    ) {
        if (_discoverState.value.loading || !isProfileContextCurrent(edit.token)) {
            editor.failed(edit, "Profilkontext hat sich geändert.")
            return
        }
        c.mutateDiscovery(failureLabel, localRecordOnly = true, write = {
            withContext(NonCancellable) {
                write()
                editor.committed(edit)
            }
        }, onFailure = { message -> editor.failed(edit, message) })
    }

    private fun submitEncounter(edit: EncounterEdit, values: EncounterValues?) =
        submitProfileRecord(encounters, edit, "Begegnung konnte nicht gespeichert werden") {
            val token = edit.token
            when {
                edit.deleting -> core.deleteEncounter(token.listingId, token.ownerId, checkNotNull(edit.expected).encounterId)
                edit.expected == null -> core.createEncounter(token.listingId, token.ownerId, checkNotNull(values))
                else -> core.updateEncounter(token.listingId, token.ownerId, edit.expected.encounterId, checkNotNull(values))
            }
            prices.invalidateAfterCommit(token.ownerId)
        }

    private fun submitPrice(edit: PriceEdit, values: PriceListValues?) =
        submitProfileRecord(prices, edit, "Preisliste konnte nicht gespeichert werden") {
            val token = edit.token
            when {
                edit.deleting -> core.deletePriceList(token.listingId, token.ownerId, checkNotNull(edit.expected).priceListId)
                edit.expected == null -> core.createPriceList(token.listingId, token.ownerId, checkNotNull(values))
                else -> core.updatePriceList(token.listingId, token.ownerId, edit.expected.priceListId, checkNotNull(values))
            }
        }

    internal fun isProfileActionCurrent(token: ProfileIdentityToken): Boolean =
        !hasProfileEditor && isProfileContextCurrent(token)

    private fun isProfileContextCurrent(token: ProfileIdentityToken): Boolean = when (token) {
        is SwipeActionToken -> c.admittedSwipe(token) != null
        is DetailIdentityToken -> !_discoverState.value.busy && !_searchUiState.value.actionBusy &&
            _searchUiState.value.detailIdentityToken() == token
    }

    internal fun chooseProfilePreference(token: ProfileIdentityToken, preference: Preference) =
        chooseProfilePreference(token, preference, null)

    internal fun chooseSwipePreference(token: SwipeActionToken, preference: Preference, presentation: SwipePresentation?) {
        val card = SwipeCardToken(SwipeDeckToken(token.runId, token.session), token.listingId, token.ownerId)
        chooseProfilePreference(token, preference,
            presentationForDecision(_discoverState.value.swipeRestore,
                presentation?.takeIf { it.snapshotId == token.snapshotId }, card))
    }

    private fun chooseProfilePreference(token: ProfileIdentityToken, preference: Preference, presentation: SwipePresentation?) =
        mutateRenderedProfile(token, "Entscheidung nicht gespeichert",
            // A successful swipe preserves other owners' projections; failure or source/identity changes revoke them.
            refreshProfileWindow = token !is SwipeActionToken || preference == Preference.NONE,
        ) {
            commitProfilePreference(token, preference, core::setSwipePreference, swipeSession::visit, presentation)
        }

    internal fun toggleProfileFavorite(token: ProfileIdentityToken) =
        mutateRenderedProfile(token, "Favorit konnte nicht geändert werden") {
            core.setListingFavorite(token.listingId, !token.favorite)
        }

    private fun mutateRenderedProfile(
        token: ProfileIdentityToken,
        failureLabel: String,
        refreshProfileWindow: Boolean = true,
        write: suspend () -> Unit,
    ) {
        if (!isProfileActionCurrent(token)) return
        _searchUiState.update { it.copy(actionError = null) }
        suspend fun refreshDetail() {
            if (token is DetailIdentityToken) profileOperations.refreshLocalProfile(token.sessionId, token.listingId)
        }
        c.mutateDiscovery(failureLabel, write = write, afterWrite = { refreshDetail() },
            refreshProfileWindow = refreshProfileWindow,
            recoverWriteFailure = { refreshDetail() },
            onFailure = { message ->
                if (token is DetailIdentityToken) _searchUiState.update {
                    if (it.profileSessionId == token.sessionId) it.copy(actionError = message) else it
                }
            })
    }

    private val profileOperations by lazy {
        StandaloneProfileOperations(
            viewModelScope, _searchUiState, _discoverState, _profileNotes, noteReadTickets,
            StandaloneProfileIo(
                core::loadProfile, core::hasCachedProfile, core::profileProjection, core::archiveProfileMedia,
                { RequestControl() }, { it.cancel() }, core::confirmIdentityMatch,
                { RequestControl() }, { it.cancel() },
            ),
            ProfileProjectionCallbacks(
                epoch = { c.discoveryEpoch }, nextEpoch = { ++c.discoveryEpoch },
                pending = { c.swipeInvalidation.pending }, projectDiscovery = c::projectDiscovery,
                discovery = c::refreshDiscovery, savedSearch = savedSearch::refreshProjection,
                map = { map.refresh() }, home = home::refresh,
                admitSwipe = { c.admittedSwipe(it) != null },
                beginMerge = { c.invalidateSwipeActions() },
                mergeCommitted = ::onIdentityMergeCommitted,
                profileChanged = { c.invalidateSwipeProfilesLocally() },
            ),
        )
    }

    internal fun cancelMediaArchive(session: Long, attempt: Long) = profileOperations.cancelMediaArchive(session, attempt)

    internal fun closeProfile(session: Long) {
        if (!hasProfileEditor) profileOperations.closeProfile(session)
    }

    internal fun setProfilePresentationVisible(visible: Boolean) {
        if (!visible) c.setSwipeVisible(false)
        profileOperations.setPresentationVisible(visible)
    }

    private fun updateNote(personId: Long, transform: (NoteEditorState) -> NoteEditorState) {
        _profileNotes.update { notes ->
            notes.updateNote(personId, transform)
        }
    }

    private suspend fun loadProfileNote(listingId: Long, personId: Long) {
        val ticket = noteReadTickets.invalidate(personId)
        updateNote(personId) { it.copy(loading = true) }
        try {
            val saved = core.personNote(listingId, personId)
            if (noteReadTickets.isCurrent(personId, ticket)) updateNote(personId) { it.loaded(saved) }
        } catch (cancel: CancellationException) {
            if (noteReadTickets.isCurrent(personId, ticket)) updateNote(personId) { it.copy(loading = false) }
            throw cancel
        } catch (failure: Exception) {
            if (noteReadTickets.isCurrent(personId, ticket)) updateNote(personId) {
                it.copy(loading = false, error = failure.message ?: "Notiz nicht verfügbar", readError = true)
            }
        }
    }

    private val noteSaves = mutableMapOf<Long, Job>()
    private val NOTE_AUTOSAVE_MS = 800L

    /** Debounced autosave; a newer input replaces the pending write and survives closing the profile. */
    private fun editProfileNote(listingId: Long, personId: Long, text: String) {
        if (_profileNotes.value[personId]?.canEdit() != true) return
        updateNote(personId) { it.copy(draft = it.draft?.edit(text), error = null) }
        noteSaves[personId]?.cancel()
        noteSaves[personId] = viewModelScope.launch {
            delay(NOTE_AUTOSAVE_MS)
            saveProfileNote(listingId, personId)
        }
    }

    private suspend fun saveProfileNote(listingId: Long, personId: Long) {
        val text = _profileNotes.value[personId]?.draft?.text ?: return
        val note = text.takeUnless { it.isBlank() }
        noteReadTickets.invalidate(personId)
        try {
            withContext(NonCancellable) { core.savePersonNote(listingId, personId, note) }
            updateNote(personId) { it.copy(draft = it.draft?.copy(saved = note), error = null) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            updateNote(personId) {
                it.copy(error = "Notiz konnte nicht gespeichert werden: ${failure.message.orEmpty()}")
            }
        }
    }

    internal fun openSavedPersonProfile(row: SavedPersonRow) {
        row.card?.let { loadProfile(it.listingId, row.personId) }
    }

    internal fun openSearchResultProfile(card: DiscoveryCard) {
        if (savedSearch.state.value.pane != SearchPane.Filters) return
        loadProfile(card.listingId, card.personId,
            executedProfileMatchContext(_searchUiState.value.response, card.personId, _discoverState.value.globalVisibility))
    }

    internal fun openSavedSearchProfile(card: SavedSearchCard) {
        val window = savedSearch.state.value.result
        if (window == null || !window.ready || _discoverState.value.actionSurface != ProfileActionSurface.SAVED_RESULTS) return
        val listing = card.listingId ?: return
        val person = card.personId ?: return
        loadProfile(listing, person, ProfileMatchContext.Saved(window.id, person))
    }

    private fun loadProfile(listingId: Long, personId: Long, matchContext: ProfileMatchContext? = null) {
        if (hasProfileEditor || _discoverState.value.busy || _searchUiState.value.loading || savedSearch.state.value.blockingNavigation) return
        c.invalidateSwipeActions()
        c.cancelSearchWork()
        profileOperations.loadProfile(listingId, personId, matchContext) { savedSearch.setVisible(false) }
    }

    internal fun confirmIdentity(token: ProfileIdentityToken, targetPersonId: Long) {
        if (hasProfileEditor) {
            if (isProfileContextCurrent(token)) _discoverState.update { it.copy(mutationError = "Profilentwurf zuerst speichern oder verwerfen.") }
            return
        }
        profileOperations.confirmIdentity(token, targetPersonId)
    }

    private fun onIdentityMergeCommitted(token: ProfileIdentityToken, target: Long) {
        val current = _discoverState.value
        val preferred = if (token is SwipeActionToken) token.listingId else current.cards.firstOrNull()?.listingId
        swipeSession.reconcileMerge(token.ownerId, target, preferred)
        // Recover merged listings locally; other cards may not yet have snapshots.
        c.invalidateSwipeProfilesLocally(token.listingId)
        map.state.update { it.copy(overview = null) }
        _discoverState.update {
            it.copy(pendingMergeListingId = if (token is SwipeActionToken) token.listingId else null,
                canUndoSwipe = swipeSession.last != null)
        }
    }

    internal fun refreshStandaloneProfile(token: ProfileIdentityToken) {
        if (token is DetailIdentityToken && isProfileActionCurrent(token)) profileOperations.refreshProfile(token)
    }

    internal fun retryProfileProjection(action: DetailRetryAction) = profileOperations.retryProfileProjection(action)

    init {
        c.profileEditorOpen = { hasProfileEditor }
        c.invalidateProfileRequest = { profileOperations.invalidateProfileRequest() }
    }

    override fun onCleared() {
        profileOperations.invalidateProfileRequest()
        super.onCleared()
    }
}
