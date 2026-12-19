package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SavedPeopleStateTest {
    private fun row(person: Long = 1L, preference: Preference = Preference.NONE) =
        SavedPersonRow(person, "Fixture", preference, null, 0u,
            "2026-11-22", "2026-11-22", "UNKNOWN", null, null, null, false)

    private fun displayed(row: SavedPersonRow) = DiscoverUiState(
        loading = false, actionSurface = ProfileActionSurface.SAVED,
        savedPage = SavedPersonPage(listOf(row), 1u, 1u, 123L, false),
    )

    @Test fun activityLabelsDistinguishSeenChangedAndStatusCheckWithoutRepeatingDates() {
        val seen = row().copy(lastSeenAt = "2026-11-22T08:00:00Z")
        assertEquals(listOf("Zuletzt gesehen: 2026-11-22"), savedPersonActivityLabels(seen))
        val recent = seen.copy(recent = true, latestChangeAt = "2026-11-22T09:00:00Z")
        assertEquals(listOf("Gesehen und geändert: 2026-11-22"), savedPersonActivityLabels(recent))
        assertEquals(listOf("Zuletzt gesehen: 2026-11-22", "Geändert: 2026-11-21",
            "Letzte Statusbeobachtung: 2026-11-24 10:15 UTC"),
            savedPersonActivityLabels(recent.copy(latestChangeAt = "2026-11-21T09:00:00Z",
                statusCheckedAt = "2026-11-24T10:15:00Z")))
        assertEquals(savedPersonActivityLabels(seen), savedPersonActivityLabels(recent.copy(latestChangeAt = null)))
        assertEquals(savedPersonActivityLabels(seen), savedPersonActivityLabels(recent.copy(recent = false)))
    }

    @Test fun independentWindowSizesSurviveTabAndRetry() {
        val memory = SavedWindowMemory()
        val favKind = SavedPersonKind.FAVORITE
        val like = SavedPersonKind.LIKE
        val date = SavedPersonSort.DATE
        memory.requestMore(favKind, date, false, 50)
        memory.requestMore(favKind, date, true, 50)
        memory.requestMore(favKind, date, false, 50)
        assertEquals(100u to 100u, memory.limits(favKind, date))
        assertEquals(50u to 100u, memory.limits(like, date))
        assertEquals(50u to 100u, memory.limits(favKind, SavedPersonSort.NAME))
    }

    @Test fun partialStatusBatchProjectsCommittedWritesAfterCancelAndReadFailure() = runBlocking {
        val visited = mutableListOf<Long>()
        val committed = mutableListOf<Long>()
        var cancelled = false
        var projection = 0
        var savedSearchProjection = 0
        var progress = Triple(0, 0, 0)
        val outcome = writeAndProject(
            write = {
                runSavedStatusBatch(
                    targets = listOf(1L, 2L, 3L, 4L),
                    cancelled = { cancelled },
                    check = {
                        visited += it
                        if (it == 2L) error("timeout")
                        committed += it
                        if (it == 3L) cancelled = true
                    },
                    publish = { total, done, failed, _ -> progress = Triple(total, done, failed) },
                    pause = {},
                )
            },
            afterWrite = { savedSearchProjection++ },
            recoverWriteFailure = { savedSearchProjection++ },
            project = { projection++; error("read failed") },
        )
        assertEquals(listOf(1L, 2L, 3L), visited)
        assertEquals(listOf(1L, 3L), committed)
        assertEquals(Triple(4, 3, 1), progress)
        assertEquals(1, projection)
        assertEquals(1, savedSearchProjection)
        assertEquals(DiscoveryMutationOutcome.ProjectionFailed(true), outcome)
    }

    @Test fun failedStatusTargetReadReconcilesOnceWithoutRepeatingTheRead() = runBlocking {
        val calls = mutableListOf<String>()
        val outcome = writeAndProject(
            write = { calls += "targets"; error("target read failed") },
            afterWrite = { calls += "unexpected success" },
            recoverWriteFailure = { calls += "saved search"; calls += "map" },
            project = { calls += "feed" },
        )
        assertTrue(outcome is DiscoveryMutationOutcome.WriteFailed)
        assertEquals(listOf("targets", "saved search", "map", "feed"), calls)
    }

    @Test(timeout = 15_000) fun favoritesWatchlistRemainsUnreadOnLoadAndClearsOnlyAfterExplicitAcknowledge() = runBlocking {
        val search = MutableStateFlow(SearchUiState())
        val state = MutableStateFlow(DiscoverUiState(savedKind = SavedPersonKind.FAVORITE, savedSort = SavedPersonSort.DATE))
        val recentRow = row(person = 11L, preference = Preference.FAVORITE)
            .copy(recent = true, latestChangeAt = "2026-12-16T10:00:00Z")
        val regularRow = row(person = 22L, preference = Preference.FAVORITE)
            .copy(recent = false, latestChangeAt = "2026-12-01T10:00:00Z")
        var currentRecent = listOf(recentRow)
        var acknowledgements = 0
        var epoch = 1L
        val publisher = DiscoveryProjectionPublisher(
            _searchUiState = search,
            _discoverState = state,
            swipeSession = SwipeSession(),
            currentEpoch = { epoch },
            onLocalWindow = {},
            discoveryPage = {
                DiscoveryProjection(null, emptyList(), DiscoveryPage(emptyList(), null), state.value.visibility)
            },
            savedPage = {
                val recentPage = SavedPersonPage(currentRecent, 2u, currentRecent.size.toUInt(), 123L, false)
                val regularPage = SavedPersonPage(listOf(regularRow), 2u, 1u, 123L, false)
                SavedPeopleWindow(regularPage, recentPage)
            },
        )
        assertTrue(publisher.project(epoch))
        assertEquals(0, acknowledgements)
        assertEquals(listOf(11L), state.value.savedRecent?.rows?.map { it.personId })
        assertTrue(publisher.project(++epoch))
        assertEquals(0, acknowledgements)
        assertEquals(listOf(11L), state.value.savedRecent?.rows?.map { it.personId })

        val outcome = writeAndProject(
            write = {
                acknowledgements++
                currentRecent = emptyList()
            },
            project = { check(publisher.project(++epoch)) },
        )
        assertEquals(DiscoveryMutationOutcome.Success, outcome)
        assertEquals(1, acknowledgements)
        assertTrue(state.value.savedRecent?.rows?.isEmpty() == true)
        assertEquals(listOf(22L), state.value.savedPage?.rows?.map { it.personId })
    }
}
