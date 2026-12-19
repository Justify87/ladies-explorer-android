package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.DiscoveryCard
import de.justify87.ladiesexplorer.core.LocalVisibility
import de.justify87.ladiesexplorer.core.SavedSearchDefinition
import de.justify87.ladiesexplorer.core.SearchPageStep
import de.justify87.ladiesexplorer.core.SearchResponse
import de.justify87.ladiesexplorer.core.SearchRequest
import de.justify87.ladiesexplorer.core.SearchSessionClient
import de.justify87.ladiesexplorer.core.SourceFilterCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal fun searchEditable(search: SearchUiState, saved: SavedSearchUiState): Boolean =
    saved.pane == SearchPane.Filters && !saved.busy &&
        search.lastSearchReady && !search.isSearching && !search.actionBusy && !search.profileOpen

// The native projection resolves criteria from the persisted run or saved result, never the draft.
sealed interface ProfileMatchContext {
    data class Run(val runId: Long, val ownerId: Long, val local: LocalVisibility) : ProfileMatchContext
    data class Saved(val savedId: String, val ownerId: Long) : ProfileMatchContext
}

internal fun executedProfileMatchContext(
    response: SearchResponse?, ownerId: Long?,
): ProfileMatchContext? =
    if (response == null || ownerId == null) null
    else ProfileMatchContext.Run(response.searchRunId, ownerId, response.local)

internal fun profileMatchContextForOwner(context: ProfileMatchContext?, ownerId: Long?): ProfileMatchContext? =
    if (ownerId == null) null else when (context) {
        is ProfileMatchContext.Run -> context.copy(ownerId = ownerId)
        is ProfileMatchContext.Saved -> context.copy(ownerId = ownerId)
        null -> null
    }

internal fun ProfileMatchContext?.encode(): String = when (this) {
    is ProfileMatchContext.Run -> JSONObject().apply {
        put("kind", "run")
        put("run_id", runId)
        put("owner_id", ownerId)
        put("local", JSONObject().apply {
            put("video_only", local.videoOnly)
            put("photos_only", local.photosOnly)
            put("image_mode", local.imageMode)
        })
    }.toString()
    is ProfileMatchContext.Saved -> JSONObject().apply {
        put("kind", "saved")
        put("saved_id", savedId)
        put("owner_id", ownerId)
    }.toString()
    null -> "{}"
}

internal fun defaultLocalVisibility() = LocalVisibility(
    videoOnly = false, photosOnly = false, imageMode = "ALL",
)

enum class AvailabilityMode(val label: String, val value: String?) {
    All("Alle", null),
    Now("Jetzt", "jetzt geöffnet"),
    Today("Heute", "heute geöffnet"),
}

private val quickTimes = setOf("jetzt geöffnet", "jetzt-offen", "heute geöffnet", "heute-offen")

internal fun availabilityMode(filters: Map<String, Set<String>>): AvailabilityMode {
    val times = filters["zeiten"].orEmpty()
    return when {
        "jetzt geöffnet" in times || "jetzt-offen" in times -> AvailabilityMode.Now
        "heute geöffnet" in times || "heute-offen" in times -> AvailabilityMode.Today
        else -> AvailabilityMode.All
    }
}

internal fun withAvailability(filters: Map<String, Set<String>>, mode: AvailabilityMode): Map<String, Set<String>> {
    val times = filters["zeiten"].orEmpty().filterNot { it in quickTimes }.toMutableSet()
    mode.value?.let(times::add)
    return if (times.isEmpty()) filters - "zeiten" else filters + ("zeiten" to times.toSet())
}

internal fun decodeSelectedFilters(json: String): Map<String, Set<String>> {
    val selected = JSONObject(json)
    return selected.keys().asSequence().associateWith { key ->
        val array = selected.getJSONArray(key)
        (0 until array.length()).map { array.getString(it) }.toSet()
    }
}

internal fun encodeSelectedFilters(filters: Map<String, Set<String>>): String =
    JSONObject().apply {
        filters.toSortedMap().forEach { (group, values) -> put(group, JSONArray(values.sorted())) }
    }.toString()

internal fun SearchRequest.withAvailabilityMode(mode: AvailabilityMode): SearchRequest =
    copy(filtersJson = encodeSelectedFilters(withAvailability(decodeSelectedFilters(filtersJson), mode)))

internal fun SearchUiState.headerAvailability(): AvailabilityMode =
    response?.query?.let { availabilityMode(decodeSelectedFilters(it.filtersJson)) }
        ?: availabilityMode(selectedFilters)

internal suspend fun loadLastSearchDraft(
    state: MutableStateFlow<SearchUiState>,
    readLast: suspend () -> SavedSearchDefinition?,
    canApply: () -> Boolean,
): Boolean {
    try {
        val definition = readLast() ?: return false
        if (!canApply()) return false
        val draft = SearchDraft.from(definition.query, definition.local)
        state.update { draft.applyTo(it) }
        return true
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        // CoreStore records diagnostics; a missing or unreadable last search keeps defaults.
        return false
    } finally {
        state.update { it.copy(lastSearchReady = true) }
    }
}

internal suspend fun persistLastSearch(
    query: SearchRequest,
    local: LocalVisibility,
    saveLast: suspend (SearchRequest, LocalVisibility) -> SavedSearchDefinition,
) {
    try {
        saveLast(query, local)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        // CoreStore records diagnostics; failing to persist must not fail an accepted search run.
    }
}

internal suspend fun refreshSearchFilters(
    state: MutableStateFlow<SearchUiState>,
    current: () -> Boolean,
    readCatalog: suspend () -> SourceFilterCatalog,
) {
    try {
        val catalog = state.value.filterCatalog ?: readCatalog()
        if (current()) state.update {
            it.copy(filterCatalog = catalog, filterError = null)
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (failure: Exception) {
        if (current()) state.update {
            it.copy(filterError = failure.message ?: "Filter konnten nicht geladen werden")
        }
    }
}

internal fun searchProgressLabel(state: SearchUiState): String? = when {
    state.searchCancelling -> "Wird beendet …"
    state.loadingPages && state.totalPages > 0u ->
        "Seite ${state.currentPage} von ${state.totalPages}"
    state.loadingPages && state.currentPage > 0u ->
        "Seite ${state.currentPage} …"
    state.loading -> "Suche läuft …"
    else -> null
}

internal fun searchPartialLabel(response: SearchResponse?): String? {
    if (response == null || (!response.partial && response.radiusVerified)) return null
    val pages = if (response.totalPages > 0u) {
        "Teilergebnis (${response.fetchedPages} von ${response.totalPages} Seiten)"
    } else {
        "Teilergebnis (${response.fetchedPages} Seiten)"
    }
    return if (!response.radiusVerified) "$pages · Radius nicht bestätigt" else pages
}

internal fun SearchUiState.beginRun(attemptId: Long = searchAttemptId + 1): SearchUiState = copy(
    searchAttemptId = attemptId, loading = true, loadingPages = false, searchCancelling = false,
    currentPage = 0u, totalPages = 0u, error = null, profileRead = null, profileOpen = false,
    profileRetryFromArchive = false, profileSourceRetryAllowed = false, retryProfileListingId = null,
)

internal fun SearchUiState.endRun(errorMessage: String? = null): SearchUiState =
    copy(loading = false, loadingPages = false, searchCancelling = false,
        currentPage = 0u, totalPages = 0u, error = errorMessage)

internal fun SearchUiState.acceptRun(
    run: SearchResponse,
    cards: List<DiscoveryCard>,
): SearchUiState = copy(loading = false, loadingPages = false, searchCancelling = false,
    currentPage = run.fetchedPages, totalPages = run.totalPages, error = null, response = run,
    activeCards = cards, activeProjectionPending = false, activeProjectionError = null)

internal fun SearchUiState.acceptPageStep(
    step: SearchPageStep,
    cards: List<DiscoveryCard>?,
    openDiscovery: Boolean = false,
): SearchUiState = copy(
    loading = false,
    loadingPages = step.hasMore,
    searchCancelling = if (step.hasMore) searchCancelling else false,
    currentPage = step.currentPage,
    totalPages = step.totalPages,
    openDiscoveryEvent = if (openDiscovery) openDiscoveryEvent + 1 else openDiscoveryEvent,
    error = null,
    response = step.response,
    activeCards = cards ?: activeCards,
    activeProjectionPending = if (cards != null) false else activeProjectionPending,
    activeProjectionError = if (cards != null) null else activeProjectionError,
)

internal suspend fun runPagedSearch(
    session: SearchSessionClient,
    accepted: () -> Boolean,
    onFirstPage: suspend (SearchPageStep) -> Unit,
    onNextPage: suspend (SearchPageStep) -> Unit,
    onPartial: suspend (SearchPageStep) -> Unit,
    onFirstPageError: suspend (Exception) -> Unit,
    onPageError: suspend (Exception) -> Unit,
): Boolean {
    var firstCommitted = false
    var completed = false
    try {
        val first = session.fetchFirstPage()
        firstCommitted = true
        if (!accepted()) {
            val partial = withContext(NonCancellable) { session.finishPartial() }
            completed = true
            withContext(NonCancellable) { onPartial(partial) }
            return true
        }
        onFirstPage(first)
        var step = first
        while (step.hasMore) {
            if (!accepted()) {
                val partial = withContext(NonCancellable) { session.finishPartial() }
                completed = true
                withContext(NonCancellable) { onPartial(partial) }
                return true
            }
            step = session.fetchNextPage()
            if (step.hasMore && !accepted()) {
                val partial = withContext(NonCancellable) { session.finishPartial() }
                completed = true
                withContext(NonCancellable) { onPartial(partial) }
                return true
            }
            onNextPage(step)
        }
        completed = true
        return true
    } catch (cancellation: CancellationException) {
        if (firstCommitted && !completed) {
            val partial = withContext(NonCancellable) { session.finishPartial() }
            completed = true
            withContext(NonCancellable) { onPartial(partial) }
        }
        throw cancellation
    } catch (failure: Exception) {
        if (firstCommitted && !completed) {
            val partial = withContext(NonCancellable) { session.finishPartial() }
            completed = true
            withContext(NonCancellable) { onPartial(partial) }
            onPageError(failure)
            return true
        }
        onFirstPageError(failure)
        return false
    } finally {
        session.close()
    }
}

internal fun SearchUiState.applyDraftChange(next: SearchUiState): SearchUiState =
    next.copy(response = response, activeCards = activeCards, error = null,
        activeProjectionPending = activeProjectionPending, activeProjectionError = activeProjectionError)

internal data class SearchDraft(
    val city: String = "Leipzig",
    val radiusKm: UInt = 20u,
    val category: String = "",
    val ageMin: UInt = 18u,
    val ageMax: UInt = 60u,
    val heightMin: UInt = 140u,
    val heightMax: UInt = 200u,
    val selectedFilters: Map<String, Set<String>> = emptyMap(),
    val local: LocalVisibility = defaultLocalVisibility(),
) {
    fun request() = SearchRequest(city.trim(), radiusKm, category, ageMin, ageMax,
        heightMin, heightMax, encodeSelectedFilters(selectedFilters))

    fun applyTo(state: SearchUiState): SearchUiState = state.copy(
        city = city, radiusKm = radiusKm, category = category, ageMin = ageMin, ageMax = ageMax,
        heightMin = heightMin, heightMax = heightMax,
        selectedFilters = selectedFilters, local = local,
    )

    fun availability(mode: AvailabilityMode) = copy(selectedFilters = withAvailability(selectedFilters, mode))

    fun toggle(group: String, value: String): SearchDraft {
        if (group == "zeiten" && value in quickTimes) {
            val mode = if (value.startsWith("jetzt")) AvailabilityMode.Now else AvailabilityMode.Today
            return availability(if (availabilityMode(selectedFilters) == mode) AvailabilityMode.All else mode)
        }
        val selected = selectedFilters[group].orEmpty().toMutableSet()
        if (!selected.add(value)) selected.remove(value)
        return copy(selectedFilters = if (selected.isEmpty()) selectedFilters - group
            else selectedFilters + (group to selected.toSet()))
    }

    companion object {
        fun from(state: SearchUiState) = SearchDraft(state.city, state.radiusKm, state.category,
            state.ageMin, state.ageMax, state.heightMin, state.heightMax,
            state.selectedFilters, state.local)

        fun from(query: SearchRequest, local: LocalVisibility) = SearchDraft(query.city, query.radiusKm,
            query.category, query.ageMin, query.ageMax, query.heightMin, query.heightMax,
            decodeSelectedFilters(query.filtersJson), local)
    }
}

internal data class DetailRetryAction(
    val session: Long,
    val listingId: Long,
    val sourceAllowed: Boolean,
    val attempt: Long,
)

internal fun SearchUiState.detailRetryAction(): DetailRetryAction? {
    if (!profileOpen) return null
    val listing = retryProfileListingId ?: return null
    return DetailRetryAction(profileSessionId, listing, profileSourceRetryAllowed, profileRetryAttempt)
}

/** A stale or failed local projection invalidates every rendered capability before recovery. */
internal fun SearchUiState.invalidateMergedProfile(listingId: Long): SearchUiState = copy(
    profileRead = null, profileRetryFromArchive = profileFromArchive,
    mediaArchive = null, mediaWarning = null, retryProfileListingId = listingId, profileSourceRetryAllowed = false,
)
