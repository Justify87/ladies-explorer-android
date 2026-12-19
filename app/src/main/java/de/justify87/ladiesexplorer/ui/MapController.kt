package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Kartenzustand: Mitgliedschaft aus Entdecken und Suche, Ortsauflösung und Abbruch.
 * Liest den geteilten Entdecken- und Suchzustand und verlangt bei Fehlern einen
 * Neustart des Entdeckens über [onDiscoveryRetry].
 */
class MapController(
    private val core: CoreStore,
    private val discovery: DiscoveryRepository,
    private val scope: CoroutineScope,
    private val onDiscoveryRetry: () -> Unit,
) {
    internal val state = MutableStateFlow(MapUiState())
    private var mapEpoch = 0L
    private var mapControl: RequestControl? = null
    private var mapRefreshPending = false
    private var mapUserCancelled = false
    private var locationPreparationActive = false

    private fun mapMembership(): MapMembership? =
        currentMapMembership(discovery.discover.value, discovery.search.value)

    internal fun ensure() {
        val membership = mapMembership() ?: return
        val state = state.value
        if (discovery.discover.value.error != null) {
            onDiscoveryRetry()
        } else if (state.membership != membership || state.needsLocationPreparation()) {
            refresh()
        }
    }

    internal fun refresh(allowBackfill: Boolean = true) {
        if (!locationPreparationActive) return
        val membership = mapMembership()
        if (mapControl != null) {
            mapRefreshPending = membership != null
            // A new local observation can change coordinates without changing membership.
            ++mapEpoch
            if (state.value.membership != membership) {
                cancelResolution()
                state.update { it.copy(membership = membership, overview = null, loading = false,
                    error = null) }
            }
            return
        }
        if (membership == null) return
        val epoch = ++mapEpoch
        val discoveryError = discovery.discover.value.error
        if (discoveryError != null) {
            state.update { it.copy(membership = membership, overview = null, loading = false,
                error = discoveryError) }
            return
        }
        val control = RequestControl()
        mapControl = control
        mapUserCancelled = false
        state.update {
            val cached = it.overview.takeIf { _ -> it.membership == membership }
            it.copy(membership = membership, overview = cached, loading = cached == null,
                resolving = true, cancelling = false, error = null)
        }
        scope.launch {
            fun current() = epoch == mapEpoch && mapMembership() == membership
            suspend fun readOverview(failureMessage: String? = null) {
                projectMapOverview(state, ::current, {
                    core.mapOverview(membership.listingIds, membership.runId).also {
                        check(membership.matches(it)) { "Kartenmitgliedschaft hat sich geändert" }
                    }
                }) { state, overview ->
                    state.copy(overview = overview, loading = false, error = failureMessage)
                }
            }
            try {
                // Publish already prepared locations before any remaining backfill.
                readOverview()
                if (allowBackfill && current() && !state.value.cancelling &&
                    (state.value.overview?.pendingLocations ?: 0u) > 0u) {
                    var failureMessage: String? = null
                    try {
                        core.prepareMapLocations(membership.listingIds, membership.runId, control)
                    } catch (cancelled: CancellationException) {
                        control.cancel()
                        throw cancelled
                    } catch (failure: Exception) {
                        if (!state.value.cancelling) {
                            failureMessage = failure.message ?: "Standortaufbereitung fehlgeschlagen"
                        }
                    }
                    if (current()) readOverview(failureMessage)
                }
            } finally {
                if (mapControl === control) {
                    mapControl = null
                    state.update { it.copy(resolving = false, cancelling = false) }
                }
            }
            val nextMembership = mapMembership()
            if (mapRefreshPending || nextMembership != membership) {
                mapRefreshPending = false
                // Cancel stops backfill, not reconciliation of already committed observations.
                refresh(allowBackfill = !mapUserCancelled || nextMembership != membership)
            }
        }
    }

    internal fun cancelRendered() {
        val map = state.value
        if (map.resolving && !map.cancelling) {
            mapUserCancelled = true
            cancelResolution()
        }
    }

    internal fun cancelResolution() {
        val control = mapControl ?: return
        control.cancel()
        state.update { it.copy(cancelling = true) }
    }

    internal fun setLocationPreparationActive(active: Boolean) {
        if (locationPreparationActive == active) return
        locationPreparationActive = active
        if (active) {
            mapUserCancelled = false
            refresh()
        } else {
            ++mapEpoch
            mapRefreshPending = false
            cancelResolution()
        }
    }
}
