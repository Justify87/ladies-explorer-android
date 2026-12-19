package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.Preference
import de.justify87.ladiesexplorer.core.DiscoveryVisibility
import de.justify87.ladiesexplorer.core.SavedSearchDefinition
import de.justify87.ladiesexplorer.core.SearchPageStep
import de.justify87.ladiesexplorer.core.SearchRequest
import de.justify87.ladiesexplorer.core.SearchResponse
import de.justify87.ladiesexplorer.core.SearchSessionClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import de.justify87.ladiesexplorer.core.DiscoveryCursor
import de.justify87.ladiesexplorer.core.DiscoveryPage
import de.justify87.ladiesexplorer.core.SourceFilterCatalog
import kotlinx.coroutines.flow.MutableStateFlow

class SearchRunStateTest {
    @Test fun localFilterSearchFindsRenderedMarkerLabelsAndRejectsNaturalAlias() {
        listOf("", "Ohne KI-Markierung", "ki-markiert", "Markierung",
            "Bilddarstellung und lokale Filter", "Nur mit Bildern", "Nur mit Video",
            "Fotos", "FaceApp").forEach {
            assertTrue("Missing local filters for '$it'", matchesLocalFilterQuery(it))
        }
        assertFalse(matchesLocalFilterQuery("Natürlich"))
        assertFalse(matchesLocalFilterQuery("Haarfarbe"))
        assertFalse(matchesLocalFilterQuery("Likes ausblenden"))
        assertFalse(matchesLocalFilterQuery("Dislikes ausblenden"))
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

    @Test fun profileMatchContextEncodesWithoutObsoleteVisibilityFlags() {
        val run = response(1).copy(local = defaultLocalVisibility().copy(videoOnly = true))
        val encoded = executedProfileMatchContext(run, 7L).encode()
        assertTrue(encoded.contains("\"video_only\":true"))
        assertFalse(encoded.contains("hide_likes"))
        assertFalse(encoded.contains("hide_dislikes"))
    }

    @Test fun filteredMembershipFeedsGridMapAndSwipeAcrossAllThreeVisibilityModes() {
        val run = response(1)
        val neutral = card(1)
        val liked = card(2).copy(preference = Preference.LIKE)
        val favorite = card(3).copy(preference = Preference.FAVORITE)
        val disliked = card(4).copy(preference = Preference.DISLIKE)
        val allCards = listOf(neutral, liked, favorite, disliked)
        val session = SwipeSession()
        val state = DiscoverUiState(activeRunId = 1L, loading = false)
        for ((visibility, expectedIds) in listOf(
            DiscoveryVisibility.UNRATED to listOf(1L),
            DiscoveryVisibility.LIKED_OR_FAVORITE to listOf(2L, 3L),
            DiscoveryVisibility.ALL to listOf(1L, 2L, 3L),
        )) {
            val expected = allCards.filter { it.listingId in expectedIds }
            val search = SearchUiState().acceptRun(run, expected)
            assertEquals(expected, discoveryMembership(state, search))
            assertEquals(expected, currentMapMembership(state, search)?.cards)
            assertEquals(expected, session.queue(allCards, visibility))
            session.reset()
        }
        // Undo from the authoritative preference write can restore a newly neutral row.
        session.visit(SwipeStep(2, 2, Preference.NONE, Preference.LIKE))
        val step = requireNotNull(session.last)
        assertEquals(listOf(neutral), session.queue(listOf(neutral), DiscoveryVisibility.UNRATED))
        session.undo(step)
        val restored = liked.copy(preference = Preference.NONE)
        assertEquals(listOf(restored, neutral), session.queue(listOf(neutral, restored), DiscoveryVisibility.UNRATED))
    }

    @Test fun visibilityReprojectionWithholdsStaleMembershipUntilConfirmed() {
        val run = response(1)
        val row = card(1)
        val before = SearchUiState().acceptRun(run, listOf(row))
        val discovery = DiscoverUiState(activeRunId = 1L, loading = true)
        val pending = before.copy(activeProjectionPending = true)
        assertTrue(discoveryMembership(discovery, pending).isEmpty())
        assertEquals(null, currentMapMembership(discovery, pending))
        val error = pending.copy(activeCards = emptyList(), activeProjectionPending = false, activeProjectionError = "Fixture")
        assertEquals(null, currentMapMembership(discovery, error))
        val confirmed = error.acceptRun(run, emptyList())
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
        }
        val discovery = DiscoverUiState(cards = swipe.queue(rows, DiscoveryVisibility.UNRATED), activeRunId = 1)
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
        var discovery = DiscoverUiState(cards = swipe.queue(search.activeCards, DiscoveryVisibility.ALL), activeRunId = 1)
        val project: suspend () -> Unit = {
            search = search.copy(activeCards = listOf(card(1), stored))
            discovery = discovery.copy(cards = swipe.queue(search.activeCards, DiscoveryVisibility.ALL))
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

    @Test fun staticCatalogIsReusedAndErrorsRecover() = runBlocking {
        val state = MutableStateFlow(SearchUiState())
        val catalog = SourceFilterCatalog(emptyList(), emptyList())
        var catalogReads = 0
        var fail = true
        var current = true
        suspend fun refresh() = refreshSearchFilters(state, { current },
            readCatalog = {
                catalogReads++
                if (fail) error("catalog failed")
                catalog
            })
        refresh()
        assertEquals(null, state.value.filterCatalog)
        assertEquals("catalog failed", state.value.filterError)
        fail = false
        current = false
        refresh()
        assertEquals(null, state.value.filterCatalog)
        assertEquals("catalog failed", state.value.filterError)
        current = true
        refresh()
        assertEquals(catalog, state.value.filterCatalog)
        assertEquals(null, state.value.filterError)
        refresh()
        assertEquals(3, catalogReads)
    }

    @Test fun lastSearchLoadsWhenAllowedAndAlwaysMarksStateReady() = runBlocking {
        val saved = SavedSearchDefinition(
            query = SearchRequest("Dresden", 50u, "", 21u, 45u, 150u, 185u, """{"figur":["schlank"]}"""),
            local = defaultLocalVisibility().copy(videoOnly = true),
        )
        val fresh = MutableStateFlow(SearchUiState(lastSearchReady = false))
        assertTrue(loadLastSearchDraft(fresh, { saved }, { true }))
        assertTrue(fresh.value.lastSearchReady)
        assertEquals("Dresden", fresh.value.city)
        assertEquals(50u, fresh.value.radiusKm)
        assertEquals(setOf("schlank"), fresh.value.selectedFilters["figur"])
        assertTrue(fresh.value.local.videoOnly)

        val edited = MutableStateFlow(SearchUiState(city = "Berlin", lastSearchReady = false))
        assertFalse(loadLastSearchDraft(edited, { saved }, { false }))
        assertTrue(edited.value.lastSearchReady)
        assertEquals("Berlin", edited.value.city)

        val failed = MutableStateFlow(SearchUiState(city = "Leipzig", lastSearchReady = false))
        assertFalse(loadLastSearchDraft(failed, { error("io") }, { true }))
        assertTrue(failed.value.lastSearchReady)
        assertEquals("Leipzig", failed.value.city)
    }

    @Test fun persistLastSearchForwardsDefinitionSuppressesIoErrorAndRethrowsCancellation() = runBlocking {
        val query = SearchRequest("Dresden", 30u, "", 18u, 60u, 140u, 200u, "{}")
        val local = defaultLocalVisibility()
        var recorded: SavedSearchDefinition? = null
        persistLastSearch(query, local) { q, l ->
            SavedSearchDefinition(q, l).also { recorded = it }
        }
        assertEquals(SavedSearchDefinition(query, local), recorded)
        persistLastSearch(query, local) { _, _ -> error("disk full") }
        var cancelled = false
        try {
            persistLastSearch(query, local) { _, _ -> throw CancellationException("cancelled") }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test fun searchEditableTracksLastSearchReadyAndActivePane() {
        val ready = SearchUiState(lastSearchReady = true)
        val saved = SavedSearchUiState()
        assertTrue(searchEditable(ready, saved))
        assertFalse(searchEditable(ready.copy(lastSearchReady = false), saved))
        assertFalse(searchEditable(ready.beginRun(), saved))
        assertFalse(searchEditable(ready, saved.copy(overview = true)))
    }

    private fun pageStep(
        id: Long,
        currentPage: UInt,
        totalPages: UInt,
        hasMore: Boolean,
        partial: Boolean = false,
    ) = SearchPageStep(
        response = response(id, partial = partial).copy(
            serverCount = 3u,
            totalPages = totalPages,
            fetchedPages = currentPage,
            radiusVerified = true,
        ),
        currentPage = currentPage,
        totalPages = totalPages,
        hasMore = hasMore,
    )

    @Test fun pagedSearchOpensDiscoveryAfterPageOneTracksProgressAndKeepsOrder() = runBlocking {
        val pages = ArrayDeque(listOf(
            pageStep(2L, 1u, 3u, hasMore = true) to listOf(card(1)),
            pageStep(2L, 2u, 3u, hasMore = true) to listOf(card(1), card(2)),
            pageStep(2L, 3u, 3u, hasMore = false) to listOf(card(1), card(2), card(3)),
        ))
        var closed = false
        var currentCards = emptyList<de.justify87.ladiesexplorer.core.DiscoveryCard>()
        val session = object : SearchSessionClient {
            override suspend fun fetchFirstPage(): SearchPageStep =
                pages.removeFirst().let { (step, cards) -> currentCards = cards; step }
            override suspend fun fetchNextPage(): SearchPageStep =
                pages.removeFirst().let { (step, cards) -> currentCards = cards; step }
            override suspend fun finishPartial(): SearchPageStep = error("unexpected finishPartial")
            override fun close() { closed = true }
        }
        val swipe = SwipeSession()
        var state = SearchUiState().beginRun()
        val progress = mutableListOf<String?>()
        val events = mutableListOf<Long>()
        val ok = runPagedSearch(
            session = session,
            accepted = { true },
            onFirstPage = { step ->
                swipe.reset()
                state = state.acceptPageStep(step, currentCards, openDiscovery = true)
                progress += searchProgressLabel(state)
                events += state.openDiscoveryEvent
                assertEquals(listOf(1L), swipe.queue(state.activeCards, DiscoveryVisibility.UNRATED).map { it.listingId })
                // Simulate the user swiping card 1 while pages 2 and 3 load.
                swipe.visit(SwipeStep(1L, 1L))
            },
            onNextPage = { step ->
                state = state.acceptPageStep(step, currentCards)
                progress += searchProgressLabel(state)
                events += state.openDiscoveryEvent
                val expectedTail = if (step.currentPage == 2u) listOf(2L) else listOf(2L, 3L)
                assertEquals(expectedTail, swipe.queue(state.activeCards, DiscoveryVisibility.UNRATED).map { it.listingId })
            },
            onPartial = { error("unexpected partial") },
            onFirstPageError = { error("unexpected error") },
            onPageError = { error("unexpected page error") },
        )
        assertTrue(ok)
        assertTrue(closed)
        assertEquals(listOf("Seite 1 von 3", "Seite 2 von 3", null), progress)
        assertEquals("Seite 3 von 3", searchProgressLabel(state.copy(loadingPages = true)))
        assertEquals(listOf(1L, 1L, 1L), events)
        assertEquals(listOf(1L, 2L, 3L), state.activeCards.map { it.listingId })
        assertFalse(state.isSearching)
        assertEquals(null, searchPartialLabel(state.response))
    }

    @Test fun pagedSearchCancelAfterSecondPageKeepsPartialVisibleAndFormatsLabel() = runBlocking {
        var accepted = true
        var finishCalls = 0
        var closed = false
        var currentCards = listOf(card(1))
        val session = object : SearchSessionClient {
            override suspend fun fetchFirstPage(): SearchPageStep = pageStep(5L, 1u, 3u, hasMore = true)
            override suspend fun fetchNextPage(): SearchPageStep {
                currentCards = listOf(card(1), card(2))
                accepted = false
                return pageStep(5L, 2u, 3u, hasMore = true)
            }
            override suspend fun finishPartial(): SearchPageStep {
                finishCalls++
                return pageStep(5L, 2u, 3u, hasMore = false, partial = true)
            }
            override fun close() { closed = true }
        }
        var state = SearchUiState().beginRun()
        val seenLabels = mutableListOf<String?>()
        val ok = runPagedSearch(
            session = session,
            accepted = { accepted },
            onFirstPage = { step ->
                state = state.acceptPageStep(step, currentCards, openDiscovery = true)
                seenLabels += searchProgressLabel(state)
            },
            onNextPage = { error("cancelled page must finalize partial") },
            onPartial = { step ->
                state = state.acceptPageStep(step, currentCards)
            },
            onFirstPageError = { error("unexpected error") },
            onPageError = { error("unexpected page error") },
        )
        assertTrue(ok)
        assertTrue(closed)
        assertEquals(1, finishCalls)
        assertEquals(listOf("Seite 1 von 3"), seenLabels)
        assertEquals(listOf(1L, 2L), state.activeCards.map { it.listingId })
        assertFalse(state.isSearching)
        assertEquals(true, state.response?.partial)
        assertEquals("Teilergebnis (2 von 3 Seiten)", searchPartialLabel(state.response))
    }

    @Test fun pagedSearchFirstPageErrorPreservesPreviousResult() = runBlocking {
        var finishCalls = 0
        var closed = false
        val session = object : SearchSessionClient {
            override suspend fun fetchFirstPage(): SearchPageStep = error("boom")
            override suspend fun fetchNextPage(): SearchPageStep = error("unexpected")
            override suspend fun finishPartial(): SearchPageStep {
                finishCalls++
                error("must not finalize")
            }
            override fun close() { closed = true }
        }
        val previous = response(1L)
        var state = SearchUiState().acceptRun(previous, listOf(card(1))).beginRun()
        val ok = runPagedSearch(
            session = session,
            accepted = { true },
            onFirstPage = { error("unexpected") },
            onNextPage = { error("unexpected") },
            onPartial = { error("unexpected") },
            onFirstPageError = { err -> state = state.endRun(err.message) },
            onPageError = { error("unexpected") },
        )
        assertFalse(ok)
        assertTrue(closed)
        assertEquals(0, finishCalls)
        assertEquals(previous, state.response)
        assertEquals(listOf(1L), state.activeCards.map { it.listingId })
        assertEquals("boom", state.error)
        assertFalse(state.isSearching)
    }
}
