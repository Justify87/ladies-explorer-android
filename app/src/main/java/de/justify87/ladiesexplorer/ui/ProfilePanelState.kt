package de.justify87.ladiesexplorer.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import de.justify87.ladiesexplorer.LadiesApplication
import de.justify87.ladiesexplorer.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Reads survive scrolling; replacing the projection cancels them. */
internal class ProfilePanels(
    private val scope: CoroutineScope,
    private val personId: Long?,
    private val readFacts: suspend (Long, String) -> ProfileFacts,
    private val readDetail: suspend (Long) -> PersonDetail,
    private val readComparison: suspend (Long, Long, Long) -> List<SnapshotDifference>,
    seed: PreparedPanelData? = null,
    seedSnapshot: Long? = null,
    seedFilters: String = "",
) {
    private data class FactsKey(val snapshot: Long?, val filters: String)
    private var factsKey: FactsKey? = seed?.let { FactsKey(seedSnapshot, seedFilters) }
    private var detailRequested = seed != null
    private var closed = false
    private var factsRetry: Job? = null
    private var detailRetry: Job? = null
    private var comparisonJob: Job? = null
    var facts by mutableStateOf(seed?.facts)
        private set
    var detail by mutableStateOf(seed?.detail)
        private set
    var factsError by mutableStateOf(seed?.factsError)
        private set
    var detailError by mutableStateOf(seed?.detailError)
        private set
    var comparison by mutableStateOf<List<SnapshotDifference>?>(null)
        private set
    var comparisonError by mutableStateOf<String?>(null)
        private set
    var comparing by mutableStateOf(false)
        private set

    fun retryFacts() {
        val key = factsKey ?: return
        if (closed || factsError == null) return
        factsKey = null
        factsRetry = scope.launch(start = CoroutineStart.UNDISPATCHED) { loadFacts(key.snapshot, key.filters) }
    }

    fun retryDetail() {
        if (closed || detailError == null) return
        detailRequested = false
        detailRetry = scope.launch(start = CoroutineStart.UNDISPATCHED) { loadDetail() }
    }

    suspend fun loadFacts(snapshot: Long?, filters: String) {
        val key = FactsKey(snapshot, filters)
        if (closed || factsKey == key) return
        factsKey = key
        facts = null
        factsError = null
        try {
            val result = if (snapshot != null) readFacts(snapshot, filters)
                else error("Kein gespeicherter Snapshot")
            if (!closed && factsKey == key) facts = result
        } catch (cancel: CancellationException) {
            if (factsKey == key) factsKey = null
            throw cancel
        } catch (failure: Exception) {
            if (!closed && factsKey == key)
                factsError = failure.message ?: "Profilfelder nicht verfügbar"
        }
    }

    suspend fun loadDetail() {
        if (closed || detailRequested) return
        detailRequested = true
        detail = null
        detailError = null
        try {
            val result = readDetail(personId ?: error("Personenzuordnung nicht verfügbar"))
            if (!closed) detail = result
        } catch (cancel: CancellationException) {
            detailRequested = false
            throw cancel
        } catch (failure: Exception) {
            if (!closed)
                detailError = failure.message ?: "Personendaten nicht verfügbar"
        }
    }

    fun compare(from: Long, to: Long) {
        if (closed) return
        val owner = personId ?: return
        comparisonJob?.cancel()
        comparing = true
        comparison = null
        comparisonError = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = readComparison(owner, from, to)
                currentCoroutineContext().ensureActive()
                comparison = result
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) {
                comparisonError = failure.message ?: "Snapshots nicht verfügbar"
            } finally {
                if (comparisonJob === currentCoroutineContext()[Job]) comparing = false
            }
        }
        comparisonJob = job
        job.start()
    }

    fun closeComparison() {
        comparisonJob?.cancel()
        comparisonJob = null
        comparing = false
        comparison = null
        comparisonError = null
    }

    fun close() {
        closed = true
        factsRetry?.cancel()
        detailRetry?.cancel()
        closeComparison()
    }
}

internal class ProfilePanelReads(
    val facts: suspend (Long, String) -> ProfileFacts,
    val detail: suspend (Long) -> PersonDetail,
    val comparison: suspend (Long, Long, Long) -> List<SnapshotDifference>,
)

@Composable
internal fun rememberProfilePanels(
    model: ProfileReadModel?, filters: String, injected: ProfilePanelReads? = null,
    prepared: PreparedPanelData? = null,
): ProfilePanels {
    val reads = injected ?: run {
        val core = (LocalContext.current.applicationContext as LadiesApplication).coreStore
        remember(core) { ProfilePanelReads(core::profileFacts, core::personDetail, core::compareSnapshots) }
    }
    val scope = rememberCoroutineScope()
    val panels = remember(reads, scope, model?.profile?.listingId, model?.profile?.snapshotId,
        model?.identity?.personId, model?.revision, filters, prepared) {
        ProfilePanels(scope, model?.identity?.personId, reads.facts, reads.detail, reads.comparison,
            prepared, model?.profile?.snapshotId, filters)
    }
    DisposableEffect(panels) { onDispose { panels.close() } }
    return panels
}
