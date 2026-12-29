package com.zeal.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeal.app.data.models.VMInstance
import com.zeal.app.data.models.VMStatus
import com.zeal.app.data.repository.InstanceRepository
import com.zeal.app.domain.VineVMManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(val instances: List<VMInstance> = emptyList(), val isLoading: Boolean = true, val error: String? = null, val notice: String? = null)

@HiltViewModel
class HomeViewModel @Inject constructor(private val instanceRepo: InstanceRepository, private val vmManager: VineVMManager) : ViewModel() {

    private val errorFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        instanceRepo.observeAll(),
        errorFlow,
        vmManager.notice,
    ) { instances, error, notice ->
        HomeUiState(instances = instances, isLoading = false, error = error, notice = notice)
    }
        .stateIn(
            scope = viewModelScope,
            // No grace period: sources are already-cached hot flows, so a rebuild on resubscribe is cheap
            started = SharingStarted.WhileSubscribed(),
            initialValue = HomeUiState(),
        )

    val hostSupports32bit: Boolean get() = vmManager.hostSupports32bit

    fun launchInstance(instance: VMInstance) {
        viewModelScope.launch {
            instanceRepo.updateStatus(instance.id, VMStatus.BOOTING)
            instanceRepo.touchLastUsed(instance.id)
            vmManager.startInstance(instance)
        }
    }

    fun restartInstance(instance: VMInstance) {
        viewModelScope.launch {
            instanceRepo.touchLastUsed(instance.id)
            vmManager.restartInstance(instance)
        }
    }

    fun clearNotice() {
        vmManager.clearNotice()
    }

    fun stopInstance(instance: VMInstance) {
        viewModelScope.launch {
            vmManager.stopInstance(instance)
            instanceRepo.updateStatus(instance.id, VMStatus.STOPPED)
        }
    }

    fun deleteInstance(instance: VMInstance) {
        viewModelScope.launch {
            if (instance.status != VMStatus.STOPPED) {
                vmManager.killInstance(instance.id)
            }
            vmManager.deleteInstanceFiles(instance)
            instanceRepo.delete(instance)
        }
    }

    fun clearError() {
        errorFlow.value = null
    }
}
