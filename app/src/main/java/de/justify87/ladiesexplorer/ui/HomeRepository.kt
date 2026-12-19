package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.CaptureMode
import de.justify87.ladiesexplorer.core.CoreStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class HomeUiState(
    val loading: Boolean = true,
    val schemaVersion: String? = null,
    val personCount: String = "0",
    val sourceProfileCount: String = "0",
    val listingCount: String = "0",
    val debugLoggingEnabled: Boolean = false,
    val httpCaptureMode: CaptureMode = CaptureMode.OFF,
    val httpCaptureEntries: UInt = 0u,
    val httpCaptureBytes: ULong = 0uL,
    val httpCaptureStopped: Boolean = false,
    val httpCaptureError: String? = null,
    val diagnosticAvailable: Boolean = false,
    val diagnosticSizeBytes: Long = 0,
    val diagnosticLastError: String? = null,
    val error: String? = null,
)

/**
 * Startseite, Diagnose und HTTP-Mitschnitt. Lebt app-weit, weil der Ladezustand
 * andere Bereiche sperrt und der Zustand unabhängig von einzelnen ViewModels ist.
 */
class HomeRepository(private val core: CoreStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state
    private var run: Job? = null
    private var refreshPending = false

    fun refresh() {
        if (run != null) {
            refreshPending = true
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val status = core.status()
                val diagnostic = core.diagnosticStatus()
                val capture = core.httpCaptureStatus()
                _state.update {
                    it.copy(
                        schemaVersion = status.schemaVersion.toString(),
                        personCount = status.personCount.toString(),
                        sourceProfileCount = status.sourceProfileCount.toString(),
                        listingCount = status.listingCount.toString(),
                        diagnosticAvailable = diagnostic.available,
                        diagnosticSizeBytes = diagnostic.sizeBytes.toLong(),
                        debugLoggingEnabled = core.isDebugLoggingEnabled(),
                        httpCaptureMode = capture.mode,
                        httpCaptureEntries = capture.entries,
                        httpCaptureBytes = capture.bytes,
                        httpCaptureStopped = capture.stopped,
                        httpCaptureError = capture.lastError,
                        diagnosticLastError = diagnostic.lastWriteError,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                _state.update { it.copy(error = failure.message ?: "Rust-Datenbank nicht verfügbar") }
            } finally {
                run = null
                _state.update { it.copy(loading = false) }
                if (refreshPending) {
                    refreshPending = false
                    refresh()
                }
            }
        }
        run = job
        job.start()
    }

    fun setDebugLoggingEnabled(enabled: Boolean) {
        scope.launch {
            runCatching { core.setDebugLoggingEnabled(enabled) }
                .onSuccess { _state.update { it.copy(debugLoggingEnabled = core.isDebugLoggingEnabled()) } }
                .onFailure { failure -> _state.update { state -> state.copy(error = failure.message) } }
        }
    }

    fun refreshCaptureStatus() {
        scope.launch {
            runCatching { core.httpCaptureStatus() }
                .onSuccess { capture ->
                    _state.update { state -> state.copy(
                        httpCaptureMode = capture.mode,
                        httpCaptureEntries = capture.entries,
                        httpCaptureBytes = capture.bytes,
                        httpCaptureStopped = capture.stopped,
                        httpCaptureError = capture.lastError,
                    ) }
                }
        }
    }

    fun setHttpCaptureMode(mode: CaptureMode) {
        scope.launch {
            runCatching { core.setHttpCaptureMode(mode) }
                .onSuccess { capture ->
                    _state.update { state -> state.copy(
                        httpCaptureMode = capture.mode, httpCaptureEntries = capture.entries,
                        httpCaptureBytes = capture.bytes, httpCaptureStopped = capture.stopped,
                        httpCaptureError = capture.lastError,
                    ) }
                }
                .onFailure { failure ->
                    _state.update { state -> state.copy(error = failure.message) }
                }
        }
    }

    fun clearHttpCapture() {
        scope.launch {
            runCatching { core.clearHttpCapture() }
                .onSuccess { refresh() }
                .onFailure { failure ->
                    _state.update { state -> state.copy(error = failure.message) }
                }
        }
    }

    suspend fun prepareHarSnapshot(): File = core.createHarSnapshot()

    suspend fun prepareDiagnosticSnapshot(): File = core.createDiagnosticSnapshot()
}
