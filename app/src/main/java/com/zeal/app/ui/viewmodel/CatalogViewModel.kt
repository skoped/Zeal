package com.zeal.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeal.app.data.repository.CatalogRepository
import com.zeal.app.domain.WaydroidRelease
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogUiState(
    val latest: WaydroidRelease? = null,
    val imageCount: Int = 0,
    val isLoading: Boolean = true,
    val loadError: String? = null,
)

sealed interface CatalogRunState {
    data object Idle : CatalogRunState
    data class Running(
        val message: String,
        val fraction: Float?,
        val retrying: Boolean = false,
        val paused: Boolean = false,
    ) : CatalogRunState
    data class Cancelled(val message: String) : CatalogRunState
    data class Success(val message: String) : CatalogRunState
    data class Error(val message: String) : CatalogRunState
}

@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(CatalogUiState())
    val uiState: StateFlow<CatalogUiState> = _uiState.asStateFlow()

    private val _runState = MutableStateFlow<CatalogRunState>(CatalogRunState.Idle)
    val runState: StateFlow<CatalogRunState> = _runState.asStateFlow()

    private val _autoVendor = MutableStateFlow(true)
    val autoVendor: StateFlow<Boolean> = _autoVendor.asStateFlow()

    private var job: Job? = null
    private var currentRelease: WaydroidRelease? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            catalogRepository.fetchReleases().onSuccess { releases ->
                _uiState.value = CatalogUiState(
                    latest = releases.firstOrNull(),
                    imageCount = releases.size,
                    isLoading = false,
                    loadError = null,
                )
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = error.message ?: "Could not read the official Waydroid OTA manifest.",
                    )
                }
            }
        }
    }

    fun setAutoVendor(value: Boolean) {
        _autoVendor.value = value
    }

    fun quickRunLineage() {
        val release = _uiState.value.latest
        if (release == null) {
            load()
            return
        }
        start(release, _autoVendor.value)
    }

    private fun start(release: WaydroidRelease, includeVendor: Boolean) {
        if (job?.isActive == true) return
        currentRelease = release
        val started = viewModelScope.launch {
            _runState.value = CatalogRunState.Running("Checking the official Waydroid image pair…", null)
            try {
                catalogRepository.installRelease(release, includeVendor) { update ->
                    _runState.value = CatalogRunState.Running(
                        message = update.message,
                        fraction = update.fraction,
                        retrying = update.retrying,
                        paused = update.paused,
                    )
                }.onSuccess { rom ->
                    _runState.value = CatalogRunState.Success("${rom.displayName} is ready in ROMs. Open it to create an instance.")
                }.onFailure { error ->
                    _runState.value = CatalogRunState.Error(error.message ?: "Could not install the Waydroid image.")
                }
            } catch (e: CancellationException) {
                _runState.value = CatalogRunState.Cancelled("Download cancelled. Partial files are kept; tap Download again to resume.")
                throw e
            }
        }
        job = started
        started.invokeOnCompletion { if (job === started) job = null }
    }

    fun pause() {
        currentRelease?.let { catalogRepository.pauseRelease(it) }
        val now = _runState.value
        if (now is CatalogRunState.Running) {
            _runState.value = now.copy(
                message = "Paused. Tap Resume to continue.",
                paused = true,
            )
        }
    }

    fun resume() {
        val release = currentRelease
        if (job?.isActive == true) {
            release?.let { catalogRepository.resumeRelease(it) }
            val now = _runState.value
            if (now is CatalogRunState.Running) {
                _runState.value = now.copy(message = "Resuming download…", paused = false)
            }
        } else if (release != null) {
            start(release, _autoVendor.value)
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun clearError() {
        if (_runState.value is CatalogRunState.Error) _runState.value = CatalogRunState.Idle
    }
}
