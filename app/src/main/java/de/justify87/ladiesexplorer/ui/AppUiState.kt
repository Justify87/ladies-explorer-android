package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.*

data class SavedStatusProgress(
    val total: Int = 0,
    val done: Int = 0,
    val failed: Int = 0,
    val running: Boolean = true,
    val cancelled: Boolean = false,
    val lastError: String? = null,
    val attemptId: Long = 0L,
)

data class DiscoverUiState(
    val cards: List<DiscoveryCard> = emptyList(),
    val localCards: List<DiscoveryCard> = emptyList(),
    val savedKind: SavedPersonKind = SavedPersonKind.FAVORITE,
    val savedSort: SavedPersonSort = SavedPersonSort.DATE,
    val savedPage: SavedPersonPage? = null,
    val savedRecent: SavedPersonPage? = null,
    val savedError: String? = null,
    val actionSurface: ProfileActionSurface = ProfileActionSurface.NONE,
    val mutationError: String? = null,
    val nextCursor: DiscoveryCursor? = null,
    val activeRunId: Long? = null,
    val swipeSessionId: Long = 0L,
    val swipeProfileRevision: Long = 0L,
    val swipeExternalRevision: Long = 0L,
    val localProfileReloadIds: Set<Long> = emptySet(),
    val localProfileStrictIds: Set<Long> = emptySet(),
    val pendingMergeListingId: Long? = null,
    val mergeNotice: String? = null,
    val visibility: DiscoveryVisibility = DiscoveryVisibility.UNRATED,
    val canUndoSwipe: Boolean = false,
    val gridUndo: GridUndoReceipt? = null,
    val swipeRestore: SwipePresentation? = null,
    val swipePresentationRevision: Long = 0L,
    val loadingMore: Boolean = false,
    val savedLoadingMore: Boolean = false,
    val savedRecentLoadingMore: Boolean = false,
    val savedStatusProgress: SavedStatusProgress? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
)

data class MapUiState(
    val overview: MapOverview? = null,
    val loading: Boolean = false,
    val resolving: Boolean = false,
    val cancelling: Boolean = false,
    val membership: MapMembership? = null,
    val error: String? = null,
)

data class SearchUiState(
    val city: String = "Leipzig",
    val radiusKm: UInt = 20u,
    val category: String = "",
    val ageMin: UInt = 18u,
    val ageMax: UInt = 60u,
    val heightMin: UInt = 140u,
    val heightMax: UInt = 200u,
    val selectedFilters: Map<String, Set<String>> = emptyMap(),
    val filterCatalog: SourceFilterCatalog? = null,
    val local: LocalVisibility = defaultLocalVisibility(),
    val filterError: String? = null,
    val lastSearchReady: Boolean = true,
    val activeCards: List<DiscoveryCard> = emptyList(),
    val activeProjectionPending: Boolean = false,
    val activeProjectionError: String? = null,
    val loading: Boolean = false,
    val loadingPages: Boolean = false,
    val searchCancelling: Boolean = false,
    val currentPage: UInt = 0u,
    val totalPages: UInt = 0u,
    val openDiscoveryEvent: Long = 0L,
    val searchAttemptId: Long = 0L,
    val response: SearchResponse? = null,
    val profileOpen: Boolean = false,
    val profileSessionId: Long = 0L,
    val profileRead: ProfileReadModel? = null,
    val profileMatchContext: ProfileMatchContext? = null,
    val profileRetryFromArchive: Boolean = false,
    val profileSourceRetryAllowed: Boolean = false,
    val actionBusy: Boolean = false,
    val actionError: String? = null,
    val retryProfileListingId: Long? = null,
    val profileRetryAttempt: Long = 0L,
    val mediaArchive: MediaArchiveReport? = null,
    val archiving: Boolean = false,
    val profileArchiveAttempt: Long = 0L,
    val mediaWarning: String? = null,
    val error: String? = null,
) {
    val isSearching get() = loading || loadingPages
    val profile get() = profileRead?.profile
    val profileFromArchive get() = profileRead?.fromArchive ?: profileRetryFromArchive
    val identityCandidates get() = profileRead?.candidates.orEmpty()
}
