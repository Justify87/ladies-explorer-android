package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.DiscoveryCard
import de.justify87.ladiesexplorer.core.DiscoveryCursor
import de.justify87.ladiesexplorer.core.DiscoveryPage
import de.justify87.ladiesexplorer.core.DiscoveryVisibility
import de.justify87.ladiesexplorer.core.Preference
import de.justify87.ladiesexplorer.core.SavedPeopleWindow
import de.justify87.ladiesexplorer.core.MapOverview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException

enum class ProfileActionSurface { NONE, GRID, SAVED, SEARCH, SAVED_RESULTS, MAP, SETTINGS }

/** No discovery, search or profile operation blocks a user action. */
internal fun discoveryIdle(discovery: DiscoverUiState, search: SearchUiState): Boolean =
    !discovery.busy && !discovery.loading && !search.loading && !search.actionBusy && !search.profileOpen

data class MapMembership(val runId: Long?, val cards: List<DiscoveryCard>) {
    val listingIds get() = cards.map { it.listingId }

    internal fun matches(overview: MapOverview): Boolean {
        val members = cards.associateBy { it.listingId }
        return overview.totalProfiles == cards.size.toUInt() &&
            overview.profiles.size + overview.unlocatedProfiles.toInt() == cards.size &&
            overview.profiles.distinctBy { it.listingId }.size == overview.profiles.size &&
            overview.profiles.all { profile ->
                members[profile.listingId]?.let { it.personId == profile.personId && it.preference == profile.preference } == true
            }
    }
}

internal fun currentMapMembership(discovery: DiscoverUiState, search: SearchUiState): MapMembership? =
    if (!search.activeProjectionPending && search.activeProjectionError == null && discovery.activeRunId == search.response?.searchRunId)
        MapMembership(discovery.activeRunId, discoveryMembership(discovery, search))
    else null

internal fun MapUiState.needsLocationPreparation(): Boolean =
    !loading && !resolving && (overview == null || overview.pendingLocations > 0u || error != null)

internal fun mapProfileOpenable(map: MapUiState, discovery: DiscoverUiState, search: SearchUiState): Boolean =
    !map.loading && discoveryIdle(discovery, search)

/** Traversal never owns result membership. */
internal fun discoveryMembership(discovery: DiscoverUiState, search: SearchUiState): List<DiscoveryCard> =
    if (search.activeProjectionPending) emptyList()
    else if (search.response != null) search.activeCards else discovery.localCards

internal enum class DiscoveryEmptyState { Loading, Unknown, Empty }

// Only interpret this state when the rendered membership or traversal has no cards.
internal fun discoveryEmptyState(discovery: DiscoverUiState, search: SearchUiState): DiscoveryEmptyState = when {
    discovery.loading || discovery.loadingMore || discovery.busy ||
        search.loading || search.activeProjectionPending -> DiscoveryEmptyState.Loading
    discovery.error != null || search.activeProjectionError != null -> DiscoveryEmptyState.Unknown
    else -> DiscoveryEmptyState.Empty
}

/** A local preference receipt, not a deck visit. */
data class GridUndoReceipt(
    val runId: Long?,
    val listingId: Long,
    val ownerId: Long,
    val before: Preference,
    val after: Preference,
) {
    internal fun step() = SwipeStep(listingId, ownerId, before, after)
}

internal fun gridAnchorKey(key: Any): String = if (key is Long) "listing/$key" else key.toString()

internal fun gridRestorePosition(keys: List<String>, anchor: String?, index: Int, offset: Int): Pair<Int, Int> {
    val match = anchor?.let(keys::indexOf) ?: -1
    return if (match >= 0) match to offset.coerceAtLeast(0)
    else index.coerceIn(0, (keys.size - 1).coerceAtLeast(0)) to 0
}

internal fun nearDiscoveryEnd(lastVisible: Int, totalItems: Int): Boolean =
    lastVisible >= 0 && totalItems > 0 && lastVisible >= (totalItems - 3).coerceAtLeast(0)

/** Always rebuild from the current cursor, including initially empty windows. */
internal suspend fun readDiscoveryWindow(
    minimum: Int,
    read: suspend (DiscoveryCursor?) -> DiscoveryPage,
): DiscoveryPage {
    val cards = mutableListOf<DiscoveryCard>()
    val seenPeople = mutableSetOf<Long>()
    val seenCursors = mutableSetOf<DiscoveryCursor>()
    var cursor: DiscoveryCursor? = null
    do {
        val page = read(cursor)
        cards += page.cards.filter { seenPeople.add(it.personId) }
        cursor = page.nextCursor
        check(cursor == null || seenCursors.add(cursor)) { "Discovery cursor repeated" }
    } while (cursor != null && cards.size < minimum)
    return DiscoveryPage(cards, cursor)
}

internal sealed interface DiscoveryMutationOutcome {
    data object Success : DiscoveryMutationOutcome
    data class WriteFailed(val failure: Exception, val projectionFailure: Exception?) : DiscoveryMutationOutcome
    data class ProjectionFailed(val feedFailed: Boolean, val detailFailed: Boolean = !feedFailed) : DiscoveryMutationOutcome
}

/** Reconcile even on conditional-write failure; never replay the write. */
internal suspend fun writeAndProject(
    write: suspend () -> Unit,
    project: suspend () -> Unit,
    afterWrite: suspend () -> Unit = {},
    onWriteFailure: () -> Unit = {},
    recoverWriteFailure: suspend () -> Unit = {},
): DiscoveryMutationOutcome {
    val writeFailure = failureOf(write)
    if (writeFailure != null) {
        onWriteFailure()
        val recoveryFailure = failureOf(recoverWriteFailure)
        val feedFailure = failureOf(project)
        return DiscoveryMutationOutcome.WriteFailed(writeFailure, feedFailure ?: recoveryFailure)
    }
    val detailFailure = failureOf(afterWrite)
    val feedFailure = failureOf(project)
    return if (detailFailure == null && feedFailure == null) DiscoveryMutationOutcome.Success
    else DiscoveryMutationOutcome.ProjectionFailed(feedFailed = feedFailure != null, detailFailed = detailFailure != null)
}

private suspend fun failureOf(action: suspend () -> Unit): Exception? = try {
    action()
    null
} catch (cancel: CancellationException) {
    throw cancel
} catch (failure: Exception) {
    failure
}


/** One failed projection must not suppress a successful sibling. */
internal suspend fun <A, B> readIndependentProjections(
    first: suspend () -> A,
    second: suspend () -> B,
    publishFirst: (Result<A>) -> Unit,
    publishSecond: (Result<B>) -> Unit,
): Boolean {
    val a = projectionResult(first)
    publishFirst(a)
    val b = projectionResult(second)
    publishSecond(b)
    return a.isSuccess && b.isSuccess
}

private suspend fun <T> projectionResult(read: suspend () -> T): Result<T> = try {
    Result.success(read())
} catch (cancel: CancellationException) {
    throw cancel
} catch (failure: Exception) {
    Result.failure(failure)
}

internal data class DiscoveryProjection(
    val runId: Long?,
    val visible: List<DiscoveryCard>,
    val page: DiscoveryPage,
    val visibility: DiscoveryVisibility,
)

internal class DiscoveryProjectionPublisher(
    private val _searchUiState: MutableStateFlow<SearchUiState>,
    private val _discoverState: MutableStateFlow<DiscoverUiState>,
    private val swipeSession: SwipeSession,
    private val currentEpoch: () -> Long,
    private val onLocalWindow: (Int) -> Unit,
    private val discoveryPage: suspend () -> DiscoveryProjection,
    private val savedPage: suspend () -> SavedPeopleWindow,
) {
    private fun publishDiscovery(epoch: Long, projection: DiscoveryProjection, background: Boolean) {
        if (epoch != currentEpoch() || projection.runId != _searchUiState.value.response?.searchRunId ||
            projection.visibility != _discoverState.value.visibility) return
        if (projection.runId == null) onLocalWindow(projection.page.cards.size)
        _searchUiState.update { it.copy(activeCards = projection.visible,
            activeProjectionPending = false, activeProjectionError = null) }
        val next = swipeSession.queue(projection.page.cards, projection.visibility)
        // Validate or discard the receipt after a successful read, outside the retryable StateFlow update.
        val restore = swipeSession.restoredPresentation(next.firstOrNull())
        _discoverState.update {
            val mergeNotice = it.pendingMergeListingId?.let { listing ->
                if (next.firstOrNull()?.listingId == listing) "Personen zusammengeführt."
                else "Personen zusammengeführt. Die bisherige Anzeige ist nicht mehr die nächste zulässige Karte."
            } ?: it.mergeNotice
            it.copy(
                cards = next, localCards = if (projection.runId == null) projection.page.cards else emptyList(),
                swipeSessionId = it.swipeSessionId + if (background &&
                    it.cards.map { card -> card.listingId to card.personId } != next.map { card -> card.listingId to card.personId }) 1 else 0,
                pendingMergeListingId = null, mergeNotice = mergeNotice,
                canUndoSwipe = swipeSession.last != null,
                swipeRestore = restore,
                activeRunId = projection.runId,
                nextCursor = projection.page.nextCursor,
                loadingMore = false, error = null,
            )
        }
    }

    // Partial publication must not release mutation ownership.
    suspend fun project(epoch: Long, background: Boolean = false): Boolean = readIndependentProjections(
        first = discoveryPage,
        second = savedPage,
        publishFirst = { result ->
            if (epoch == currentEpoch()) result.fold(
                onSuccess = { publishDiscovery(epoch, it, background) },
                onFailure = { failure ->
                    _searchUiState.update { it.copy(activeCards = emptyList(), activeProjectionPending = false,
                        activeProjectionError = if (it.response != null) failure.message ?: "Lokale Ergebnisse konnten nicht geladen werden." else null) }
                    _discoverState.update { it.copy(cards = emptyList(), localCards = emptyList(), nextCursor = null,
                        error = failure.message ?: "Entdecken fehlgeschlagen") }
                },
            )
        },
        publishSecond = { result ->
            if (epoch == currentEpoch()) result.fold(
                onSuccess = { page -> _discoverState.update { it.copy(savedPage = page.regular,
                    savedRecent = page.recent, savedError = null) } },
                onFailure = { failure -> _discoverState.update { it.copy(savedPage = null, savedRecent = null,
                    savedError = failure.message ?: "Gespeicherte Personen konnten nicht geladen werden") } },
            )
        },
    )
}

internal suspend fun projectMapOverview(
    state: MutableStateFlow<MapUiState>,
    current: () -> Boolean,
    read: suspend () -> MapOverview,
    accept: (MapUiState, MapOverview) -> MapUiState,
) {
    try {
        val overview = read()
        if (current()) state.update { accept(it, overview) }
    } catch (cancelled: CancellationException) {
        if (current()) state.update { it.copy(loading = false) }
        throw cancelled
    } catch (failure: Exception) {
        if (current()) state.update {
            it.copy(overview = null, loading = false, error = failure.message ?: "Karte konnte nicht geladen werden")
        }
    }
}
