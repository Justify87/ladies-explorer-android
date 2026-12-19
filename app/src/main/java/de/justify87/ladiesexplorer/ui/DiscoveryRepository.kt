package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.CoreStore
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Entdecken- und Suchzustand, app-weit geteilt, damit Suche, Karte und Entdecken
 * denselben Stand lesen. Jedes neue `DiscoverViewModel` setzt ihn zurück.
 */
class DiscoveryRepository(private val core: CoreStore) {
    val discover = MutableStateFlow(initialDiscover())
    val search = MutableStateFlow(SearchUiState(defaultReady = false))

    fun reset() {
        discover.value = initialDiscover()
        search.value = SearchUiState(defaultReady = false)
    }

    private fun initialDiscover() = DiscoverUiState(
        replayLikes = core.replayLikes(), globalVisibility = core.globalResultVisibility(),
    )
}
