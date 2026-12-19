package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SavedPeopleStateTest {
    private fun row(person: Long = 1L, preference: Preference = Preference.NONE, favorite: Boolean = false) =
        SavedPersonRow(person, "Fixture", preference, favorite, null, 0u,
            "2026-11-22", "2026-11-22", "UNKNOWN", null, null, null, false)

    private fun displayed(row: SavedPersonRow) = DiscoverUiState(
        loading = false, actionSurface = ProfileActionSurface.SAVED, actionGeneration = 42,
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
        val favorite = SavedPersonKind.FAVORITE
        val like = SavedPersonKind.LIKE
        val date = SavedPersonSort.DATE
        memory.requestMore(favorite, date, false, 50)
        memory.requestMore(favorite, date, true, 50)
        memory.requestMore(favorite, date, false, 50)
        assertEquals(100u to 100u, memory.limits(favorite, date))
        assertEquals(50u to 100u, memory.limits(like, date))
        assertEquals(50u to 100u, memory.limits(favorite, SavedPersonSort.NAME))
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
}
