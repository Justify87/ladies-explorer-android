package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.Preference
import de.justify87.ladiesexplorer.core.GlobalResultVisibility
import de.justify87.ladiesexplorer.core.SearchPreview
import de.justify87.ladiesexplorer.core.SearchRequest
import de.justify87.ladiesexplorer.core.SearchResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import de.justify87.ladiesexplorer.core.DiscoveryCursor
import de.justify87.ladiesexplorer.core.DiscoveryPage
import de.justify87.ladiesexplorer.core.SourceFilterCatalog
import de.justify87.ladiesexplorer.core.FrequentFilter
import kotlinx.coroutines.flow.MutableStateFlow

class SearchRunStateTest {
    @Test fun localFilterSearchFindsRenderedMarkerLabelsAndExistingAliases() {
        listOf("", "Ohne KI-Markierung", "ki-markiert", "Markierung",
            "Bilddarstellung und lokale Filter", "Nur mit Bildern", "Nur mit Video",
            "Dislikes ausblenden", "Likes ausblenden", "Fotos", "Natürlich", "FaceApp").forEach {
            assertTrue("Missing local filters for '$it'", matchesLocalFilterQuery(it))
        }
        assertFalse(matchesLocalFilterQuery("Haarfarbe"))
    }

    private fun response(id: Long, partial: Boolean = false) = SearchResponse(
        query = SearchRequest("Leipzig", 20u, "", 18u, 60u, 140u, 200u, "{}"),
        local = defaultLocalVisibility(),
        searchRunId = id,
        city = "Leipzig",
        requestedRadiusKm = 20u,
        serverCount = 1u,
        totalPages = 1u,
        fetchedPages = 1u,
        partial = partial,
        radiusBoundaryStopped = false,
        radiusVerified = !partial,
    )

    private fun card(id: Long) = fixtureCard(id)

    @Test fun profileMatchContextUsesExecutedRunAndNotDraftOrUnrelatedProfile() {
        val run = response(1).copy(local = defaultLocalVisibility().copy(videoOnly = true))
        val old = SearchUiState().acceptRun(run, listOf(card(1)))
        val changed = old.applyDraftChange(old.copy(city = "Dresden", local = old.local.copy(videoOnly = false)))
        val key = executedProfileMatchContext(changed.response, 7L)
        assertEquals(ProfileMatchContext.Run(1L, 7L, run.local), key)
        assertEquals(key, executedProfileMatchContext(old.response, 7L))
        assertFalse(key == executedProfileMatchContext(response(2), 7L))
        assertFalse(key == executedProfileMatchContext(old.response, 8L))
        assertEquals(null, executedProfileMatchContext(null, 7L))
        assertEquals(null, executedProfileMatchContext(run, null))
        assertEquals(null, profileMatchContextForOwner(null, 7L))
        assertEquals(null, profileMatchContextForOwner(key, null))
        assertEquals(ProfileMatchContext.Run(1L, 8L, run.local), profileMatchContextForOwner(key, 8L))
        val saved = ProfileMatchContext.Saved("fixture", 7L)
        assertEquals(ProfileMatchContext.Saved("fixture", 8L), profileMatchContextForOwner(saved, 8L))
    }

    @Test fun effectiveGlobalRulesAreUsedForMatchContextWithoutMutatingExecutedRun() {
        val run = response(1).copy(local = defaultLocalVisibility().copy(hideDislikes = false))
        val global = GlobalResultVisibility(hideLikes = true, hideDislikes = true)
        val match = executedProfileMatchContext(run, 7L, global)
        assertEquals(ProfileMatchContext.Run(1L, 7L, run.local.copy(hideLikes = true, hideDislikes = true)), match)
        assertFalse(run.local.hideLikes)
        assertFalse(run.local.hideDislikes)
    }

    @Test fun filteredMembershipFeedsGridMapAndSwipeWithoutReplayOrResetRestoringHiddenCards() {
        val run = response(1)
        val neutral = card(1)
        val liked = card(2).copy(preference = Preference.FAVORITE)
        val disliked = card(3).copy(preference = Preference.DISLIKE)
        val session = SwipeSession()
        val state = DiscoverUiState(activeRunId = 1L, loading = false)
        // The native read has already applied the effective rules; all three modes use its result.
        for (rows in listOf(listOf(neutral, liked, disliked), listOf(neutral, disliked),
            listOf(neutral, liked), listOf(neutral))) {
            val search = SearchUiState().acceptRun(run, rows)
            assertEquals(rows, discoveryMembership(state, search))
            assertEquals(rows, currentMapMembership(state, search)?.cards)
            session.replayLikes = true
            assertEquals(rows, session.queue(discoveryMembership(state, search), true))
            session.replayLikes = false
            assertEquals(rows.filter { it.preference != Preference.LIKE && it.preference != Preference.FAVORITE },
                session.queue(rows, true))
            session.reset()
            session.replayLikes = true
            assertEquals(rows, session.queue(rows, true))
        }
        // Undo from the authoritative preference write can restore a newly neutral row.
        session.visit(SwipeStep(2, 2, Preference.NONE, Preference.LIKE))
        val step = requireNotNull(session.last)
        assertEquals(listOf(neutral), session.queue(listOf(neutral), true))
        session.undo(step)
        val restored = liked.copy(preference = Preference.NONE)
        assertEquals(listOf(restored, neutral), session.queue(listOf(neutral, restored), true))
    }

    @Test fun visibilityReprojectionWithholdsStaleMembershipAndUnknownCountUntilConfirmed() {
        val run = response(1)
        val row = card(1)
        val before = SearchUiState().acceptRun(run, listOf(row))
        val draft = SearchDraft.from(run.query, run.local)
        val discovery = DiscoverUiState(activeRunId = 1L, loading = true)
        val pending = before.copy(activeProjectionPending = true)
        assertTrue(discoveryMembership(discovery, pending).isEmpty())
        assertEquals(null, currentMapMembership(discovery, pending))
        assertEquals("Lokale Treffer werden aktualisiert", searchCountLabel(pending, draft, false))
        val error = pending.copy(activeCards = emptyList(), activeProjectionPending = false, activeProjectionError = "Fixture")
        assertEquals("Lokale Treffer unbekannt", searchCountLabel(error, draft, false))
        val confirmed = error.acceptRun(run, emptyList())
        assertEquals("0 zuletzt lokal", searchCountLabel(confirmed, draft, false))
        assertEquals(emptyList<de.justify87.ladiesexplorer.core.DiscoveryCard>(), currentMapMembership(discovery, confirmed)?.cards)
    }

    @Test fun emptyDiscoveryWaitsForProjectionPaginationAndMutationAndDistinguishesFailure() {
        val idle = DiscoverUiState(activeRunId = 1L, loading = false)
        val run = SearchUiState().acceptRun(response(1), emptyList())
        assertEquals(DiscoveryEmptyState.Empty, discoveryEmptyState(idle, run))
        assertEquals(DiscoveryEmptyState.Unknown, discoveryEmptyState(idle.copy(error = "local read"), run))
        assertEquals(DiscoveryEmptyState.Unknown, discoveryEmptyState(idle, run.copy(activeProjectionError = "local read")))
        for (state in listOf(idle.copy(loading = true), idle.copy(loadingMore = true), idle.copy(busy = true))) {
            assertEquals(DiscoveryEmptyState.Loading, discoveryEmptyState(state, run))
        }
        assertEquals(DiscoveryEmptyState.Loading, discoveryEmptyState(idle, run.copy(loading = true)))
        assertEquals(DiscoveryEmptyState.Loading, discoveryEmptyState(idle.copy(error = "old failure"),
            run.copy(activeProjectionPending = true)))
        // Source failure alone does not make the last confirmed local result unknown.
        assertEquals(DiscoveryEmptyState.Empty, discoveryEmptyState(idle, run.endRun("source failure")))
        val local = SearchUiState()
        val localState = DiscoverUiState(loading = false)
        assertEquals(DiscoveryEmptyState.Loading, discoveryEmptyState(localState.copy(loadingMore = true), local))
        assertEquals(DiscoveryEmptyState.Unknown, discoveryEmptyState(localState.copy(error = "page failure"), local))
        assertEquals(DiscoveryEmptyState.Empty, discoveryEmptyState(localState, local))
    }

    @Test fun draftChangesAndCancellationKeepExecutedResult() {
        val old = SearchUiState().acceptRun(response(1), listOf(card(1)))
        val changed = old.applyDraftChange(old.copy(city = "Dresden", radiusKm = 50u))
        assertEquals(1L, changed.response?.searchRunId)
        assertEquals("Leipzig", changed.response?.city)
        assertEquals("Dresden", changed.city)
        assertEquals(old.activeCards, changed.activeCards)
        val pending = changed.beginRun()
        assertTrue(pending.loading)
        val cancelled = pending.endRun()
        assertFalse(cancelled.loading)
        assertEquals(old.response, cancelled.response)
        assertEquals(old.activeCards, cancelled.activeCards)
        assertEquals(old.response, pending.endRun("source failure").response)
    }

    @Test fun previewTargetUsesSourceDraftAndCurrentEditorSessionOnly() {
        val search = SearchUiState(city = " Dresden ")
        val saved = SavedSearchUiState()
        val normal = searchPreviewTarget(search, saved)!!
        assertEquals("Dresden", normal.draft.city)
        assertEquals(null, normal.editorSession)
        assertEquals(normal, searchPreviewTarget(search.copy(local = search.local.copy(hideLikes = true)), saved))
        assertFalse(normal == searchPreviewTarget(search.copy(radiusKm = 50u), saved))
        assertEquals(null, searchPreviewTarget(search.beginRun(), saved))
        assertEquals(null, searchPreviewTarget(search.copy(profileOpen = true), saved))
        assertEquals(null, searchPreviewTarget(search, saved.copy(overview = true)))
        val editor = SavedEditor("fixture", 7L, "Test", SearchDraft.from(search))
        val editing = saved.copy(editor = editor)
        val editorTarget = searchPreviewTarget(search, editing)!!
        assertEquals(7L, editorTarget.editorSession)
        assertEquals(normal.draft, editorTarget.draft)
        assertFalse(normal == editorTarget)
        assertFalse(editorTarget == searchPreviewTarget(search, editing.copy(editor = editor.copy(session = 8L))))
        assertEquals(null, searchPreviewTarget(search, editing.copy(operation = SavedOperation.Write)))
    }

    @Test fun sourcePreviewAndLastLocalCountAreNeverConfusedWithAnUnknownNewDraft() {
        val state = SearchUiState().acceptRun(response(1), listOf(card(1)))
        val draft = SearchDraft.from(state)
        val preview = state.copy(preview = SearchPreview(20u, true))
        assertEquals("20 laut Quelle", searchCountLabel(preview, draft, true))
        assertEquals("1 zuletzt lokal", searchCountLabel(preview, draft, false))
        assertEquals("1 zuletzt lokal", searchCountLabel(state, draft, true))
        val changed = draft.copy(city = "Dresden")
        assertEquals("Quellzahl unbekannt", searchCountLabel(preview, changed, false))
        assertEquals("Quellzahl unbekannt", searchCountLabel(state, draft, true, allowLastRun = false))
        val unverified = preview.copy(preview = SearchPreview(0u, false))
        assertEquals("Quellzahl unbekannt", searchCountLabel(unverified, changed, true))
        val loading = state.copy(previewLoading = true)
        assertEquals("Quellzahl wird geprüft", searchCountLabel(loading, changed, true))
        val zero = state.copy(preview = SearchPreview(0u, true))
        assertEquals("0 laut Quelle", searchCountLabel(zero, changed, true))
    }

    @Test fun lastLocalCountRequiresEquivalentSourceAndLocalFilters() {
        val run = response(1).let {
            it.copy(query = it.query.copy(filtersJson = """{"haarfarbe":["Braun","Schwarz"],"figur":["schlank"]}"""))
        }
        val state = SearchUiState().acceptRun(run, listOf(card(1)))
        val draft = SearchDraft.from(state).copy(selectedFilters = mapOf(
            "figur" to setOf("schlank"), "haarfarbe" to setOf("Schwarz", "Braun"),
        ))
        assertEquals("1 zuletzt lokal", searchCountLabel(state, draft, false))
        assertEquals("Quellzahl unbekannt", searchCountLabel(state, draft.toggle("haarfarbe", "Braun"), false))
        assertEquals("Quellzahl unbekannt", searchCountLabel(state, draft.copy(local = draft.local.copy(hideLikes = true)), false))
    }

    @Test fun latePreviewReleaseCannotCancelReplacementWithIdenticalTarget() {
        val target = searchPreviewTarget(SearchUiState(), SavedSearchUiState())!!
        val owner = SearchPreviewOwner()
        val first = SearchPreviewLease(target)
        val replacement = SearchPreviewLease(target)
        owner.replace(first)
        assertTrue(owner.accepts(first))
        owner.replace(replacement)
        assertFalse(owner.accepts(first))
        assertFalse(owner.release(first))
        assertTrue(owner.accepts(replacement))
        assertTrue(owner.release(replacement))
        assertFalse(owner.accepts(replacement))
        owner.replace(first)
        owner.clear()
        assertFalse(owner.accepts(first))
        assertFalse(owner.release(first))
    }

    @Test fun partialRunReplacesPreviousResultsWithoutInventingRadiusVerification() {
        val old = SearchUiState().acceptRun(response(1), listOf(card(1))).beginRun()
        val partial = response(2, partial = true)
        val state = old.acceptRun(partial, listOf(card(2)))
        assertEquals(partial, state.response)
        assertEquals(listOf(card(2)), state.activeCards)
        assertFalse(state.loading)
        assertFalse(state.searchCancelling)
    }

    @Test fun activeGridIsNotTheConsumedSwipeQueue() {
        val rows = listOf(card(1), card(2), card(3).copy(preference = Preference.LIKE))
        val search = SearchUiState().acceptRun(response(1), rows)
        val swipe = SwipeSession().apply {
            visit(SwipeStep(1, 1))
            replayLikes = false
        }
        val discovery = DiscoverUiState(cards = swipe.queue(rows, true), activeRunId = 1)
        assertEquals(listOf(2L), discovery.cards.map { it.listingId })
        assertEquals(rows, discoveryMembership(discovery, search))
        // Neither a draft edit nor a cancelled replacement changes the grid's source.
        assertEquals(rows, discoveryMembership(discovery, search.beginRun().endRun()))
        assertTrue(discoveryMembership(discovery, SearchUiState()).isEmpty())
        val local = discovery.copy(activeRunId = null, localCards = rows)
        assertEquals(rows, discoveryMembership(local, SearchUiState()))
    }

    @Test fun reprojectKeepsLoadedWindowAndUpdatedCursor() = runBlocking {
        val next = DiscoveryCursor("2026-01-01", 2)
        val end = DiscoveryCursor("2026-01-01", 4)
        val seen = mutableListOf<DiscoveryCursor?>()
        val result = readDiscoveryWindow(4) { cursor ->
            seen += cursor
            if (cursor == null) DiscoveryPage(listOf(card(1), card(2)), next)
            else DiscoveryPage(listOf(card(3), card(4).copy(preference = Preference.FAVORITE)), end)
        }
        assertEquals(listOf(null, next), seen)
        assertEquals(listOf(1L, 2L, 3L, 4L), result.cards.map { it.listingId })
        assertEquals(end, result.nextCursor)
        assertEquals(Preference.FAVORITE, result.cards.last().preference)
    }

    @Test fun gridDecisionAndUndoUseExpectedPreferenceWithoutDeckVisit() = runBlocking {
        val old = card(2).copy(preference = Preference.FAVORITE)
        var stored = old
        val swipe = SwipeSession().apply { visit(SwipeStep(1, 1)) }
        val step = swipe.last
        var search = SearchUiState().acceptRun(response(1), listOf(card(1), old))
        var discovery = DiscoverUiState(cards = swipe.queue(search.activeCards, true), activeRunId = 1)
        val project: suspend () -> Unit = {
            search = search.copy(activeCards = listOf(card(1), stored))
            discovery = discovery.copy(cards = swipe.queue(search.activeCards, true))
        }
        val write: suspend (Long, Preference?, Preference) -> Preference = { listing, expected, target ->
            check(listing == stored.listingId && expected == stored.preference)
            val before = stored.preference
            stored = stored.copy(preference = target)
            before
        }
        for (target in listOf(Preference.LIKE, Preference.DISLIKE, Preference.FAVORITE)) {
            val result = writeAndProject(
                write = { write(old.listingId, Preference.FAVORITE, target) },
                project = project,
            )
            assertEquals(DiscoveryMutationOutcome.Success, result)
            assertEquals(target, discoveryMembership(discovery, search).last().preference)
            assertEquals(step, swipe.last)
            val receipt = GridUndoReceipt(1L, old.listingId, old.personId, Preference.FAVORITE, target)
            val undo = writeAndProject(write = {
                undoSwipeStep(receipt.step(), write, { old.personId }, {})
            }, project = project)
            assertEquals(DiscoveryMutationOutcome.Success, undo)
            assertEquals(old, discoveryMembership(discovery, search).last())
            assertEquals(step, swipe.last)
        }
        val failed = writeAndProject(
            write = { write(old.listingId, Preference.LIKE, Preference.LIKE) },
            project = project,
        )
        assertTrue(failed is DiscoveryMutationOutcome.WriteFailed)
        assertEquals(old, discoveryMembership(discovery, search).last())
        assertEquals(step, swipe.last)
    }

    @Test fun reprojectStopsAtEndEvenWhenRequestedWindowIsLarger() = runBlocking {
        var calls = 0
        val result = readDiscoveryWindow(500) {
            calls++
            DiscoveryPage(listOf(card(1)), null)
        }
        assertEquals(1, calls)
        assertEquals(null, result.nextCursor)
        assertEquals(1, result.cards.size)
    }

    @Test fun paginationDoesNotFireBeforeLayoutOrUntilNearEnd() {
        assertFalse(nearDiscoveryEnd(-1, 0))
        assertFalse(nearDiscoveryEnd(1, 50))
        assertTrue(nearDiscoveryEnd(47, 50))
    }

    @Test fun staticCatalogIsReusedWhileUsageCountsRefreshAndErrorsRecover() = runBlocking {
        val state = MutableStateFlow(SearchUiState())
        val catalog = SourceFilterCatalog(emptyList(), emptyList())
        var catalogReads = 0
        var frequentReads = 0
        var fail = true
        var current = true
        suspend fun refresh() = refreshSearchFilters(state, { current },
            readCatalog = { catalogReads++; catalog },
            readFrequent = {
                frequentReads++
                if (fail) error("usage failed")
                listOf(FrequentFilter("category", "fixture", frequentReads.toUInt()))
            })
        refresh()
        assertEquals(null, state.value.filterCatalog)
        assertEquals("usage failed", state.value.filterError)
        fail = false
        refresh()
        assertEquals(catalog, state.value.filterCatalog)
        assertEquals(null, state.value.filterError)
        refresh()
        assertEquals(2, catalogReads)
        assertEquals(3, frequentReads)
        assertEquals(3u, state.value.frequentFilters.single().count)
        fail = true
        refresh()
        assertEquals(catalog, state.value.filterCatalog)
        assertEquals("usage failed", state.value.filterError)
        fail = false
        current = false
        refresh()
        assertEquals("usage failed", state.value.filterError)
        assertEquals(3u, state.value.frequentFilters.single().count)
        current = true
        refresh()
        assertEquals(2, catalogReads)
        assertEquals(6, frequentReads)
        assertEquals(6u, state.value.frequentFilters.single().count)
        assertEquals(null, state.value.filterError)
    }

}
