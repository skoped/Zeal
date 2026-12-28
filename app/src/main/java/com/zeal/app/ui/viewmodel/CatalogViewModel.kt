package com.zeal.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeal.app.data.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface CatalogRunState {
    data object Idle : CatalogRunState
    data class Running(val message: String, val fraction: Float?, val retrying: Boolean = false) : CatalogRunState
    data class Cancelled(val message: String) : CatalogRunState
    data class Success(val message: String) : CatalogRunState
    data class Error(val message: String) : CatalogRunState
}

@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
) : ViewModel() {
    private val _runState = MutableStateFlow<CatalogRunState>(CatalogRunState.Idle)
    val runState: StateFlow<CatalogRunState> = _runState.asStateFlow()
    private var job: Job? = null

    fun quickRunLineage() {
        if (job?.isActive == true) return
        val started = viewModelScope.launch {
            _runState.value = CatalogRunState.Running("Checking official Waydroid OTA…", null)
            try {
                catalogRepository.quickRunLineage { update ->
                    _runState.value = CatalogRunState.Running(update.message, update.fraction, update.retrying)
                }.onSuccess { rom ->
                    _runState.value = CatalogRunState.Success("${rom.displayName} is ready in ROMs. Create an instance to boot it.")
                }.onFailure { error ->
                    _runState.value = CatalogRunState.Error(error.message ?: "Quick run failed")
                }
            } catch (e: CancellationException) {
                _runState.value = CatalogRunState.Cancelled("Download cancelled. The partial file is kept. Tap Download again to resume.")
                throw e
            }
        }
        job = started
        started.invokeOnCompletion { if (job === started) job = null }
    }

    fun cancel() {
        job?.cancel()
    }

    fun clearError() {
        if (_runState.value is CatalogRunState.Error) _runState.value = CatalogRunState.Idle
    }
}
