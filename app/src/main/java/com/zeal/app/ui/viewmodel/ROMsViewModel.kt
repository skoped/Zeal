package com.zeal.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeal.app.data.models.DownloadProgress
import com.zeal.app.data.models.ROMImage
import com.zeal.app.data.repository.PickedFile
import com.zeal.app.data.repository.ROMRepository
import com.zeal.app.domain.GsiManifest
import com.zeal.app.domain.GsiManifestParser
import com.zeal.app.domain.ProvisionProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ROMsUiState(
    val roms: List<ROMImage> = emptyList(),
    val downloadProgress: Map<String, DownloadProgress> = emptyMap(),
    val isLoading: Boolean = true,
    val error: String? = null,
)

// The dialog that imports a system.img. removeOriginals is null until the user picks, as either answer has a cost.
data class RawImportUiState(
    val open: Boolean = false,
    val system: PickedFile? = null,
    val vendor: PickedFile? = null,
    val removeOriginals: Boolean? = null,
    val progress: ProvisionProgress? = null,
    val error: String? = null,
) {
    val canStart: Boolean get() = system != null && removeOriginals != null && progress == null
}

// The dialog that packs a GSI system.img (+ optional vendor.img) and a manifest into a .vrom box
data class GsiImportUiState(
    val open: Boolean = false,
    val system: PickedFile? = null,
    val vendor: PickedFile? = null,
    val manifestFile: PickedFile? = null,
    val name: String = "",
    val androidVersion: String = "",
    val apiLevel: String = "",
    val abis: String = "arm64-v8a",
    val description: String = "",
    val progress: ProvisionProgress? = null,
    val error: String? = null,
) {
    val canStart: Boolean get() = system != null && name.isNotBlank() && androidVersion.isNotBlank() &&
        apiLevel.isNotBlank() && abis.isNotBlank() && progress == null
}

@HiltViewModel
class ROMsViewModel @Inject constructor(private val romRepo: ROMRepository) : ViewModel() {
    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    // No grace period on uiState: sources are already-cached hot flows, so a rebuild on resubscribe is cheap
    val uiState: StateFlow<ROMsUiState> = combine(
        romRepo.roms,
        romRepo.downloadProgress,
    ) { roms, progress ->
        ROMsUiState(roms = roms, downloadProgress = progress, isLoading = false)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = ROMsUiState(),
    )

    init {
        fetchManifest()
    }

    fun fetchManifest() {
        viewModelScope.launch {
            romRepo.fetchManifest()
        }
    }

    fun download(rom: ROMImage) {
        viewModelScope.launch {
            romRepo.download(rom, onProgress = {}).onFailure { e ->
                _importError.value = e.message ?: "Could not download ${rom.displayName}"
            }
        }
    }

    fun delete(rom: ROMImage) {
        viewModelScope.launch {
            romRepo.delete(rom)?.let { _importError.value = it }
        }
    }

    fun importLocalRom(uri: Uri) {
        viewModelScope.launch {
            romRepo.importLocalRom(uri).onFailure { e ->
                _importError.value = e.message ?: "Could not import that file"
            }
        }
    }

    private val _rawImport = MutableStateFlow(RawImportUiState())
    val rawImport: StateFlow<RawImportUiState> = _rawImport.asStateFlow()
    private var rawImportJob: Job? = null

    fun openRawImport() {
        _rawImport.value = RawImportUiState(open = true)
    }

    // Also cancels a running import, its partial files are removed
    fun closeRawImport() {
        rawImportJob?.cancel()
        _rawImport.value = RawImportUiState()
    }

    fun pickSystemImage(uri: Uri) {
        viewModelScope.launch {
            val file = romRepo.describe(uri)
            _rawImport.update { it.copy(system = file) }
        }
    }

    fun pickVendorImage(uri: Uri) {
        viewModelScope.launch {
            val file = romRepo.describe(uri)
            _rawImport.update { it.copy(vendor = file) }
        }
    }

    fun clearVendorImage() = _rawImport.update { it.copy(vendor = null) }

    fun setRemoveOriginals(remove: Boolean) = _rawImport.update { it.copy(removeOriginals = remove) }

    fun startRawImport() {
        val request = _rawImport.value
        val system = request.system ?: return
        val removeOriginals = request.removeOriginals ?: return
        if (request.progress != null) return
        _rawImport.update { it.copy(progress = ProvisionProgress(0f, "Checking ${system.name}"), error = null) }
        rawImportJob = viewModelScope.launch {
            val result = romRepo.importRawImages(system, request.vendor, removeOriginals) { progress ->
                _rawImport.update { if (it.progress == null) it else it.copy(progress = progress) }
            }
            result.onSuccess {
                _importError.value = it.message
                _rawImport.value = RawImportUiState()
            }
            result.onFailure { e ->
                _rawImport.update { it.copy(progress = null, error = e.message ?: "Could not import that image") }
            }
        }
    }

    fun clearImportError() {
        _importError.value = null
    }

    private val _gsiImport = MutableStateFlow(GsiImportUiState())
    val gsiImport: StateFlow<GsiImportUiState> = _gsiImport.asStateFlow()
    private var gsiImportJob: Job? = null

    fun openGsiImport() {
        _gsiImport.value = GsiImportUiState(open = true)
    }

    // Also cancels a running pack, its partial files are removed
    fun closeGsiImport() {
        gsiImportJob?.cancel()
        _gsiImport.value = GsiImportUiState()
    }

    fun pickGsiSystem(uri: Uri) {
        viewModelScope.launch {
            val file = romRepo.describe(uri)
            _gsiImport.update { it.copy(system = file) }
        }
    }

    fun pickGsiVendor(uri: Uri) {
        viewModelScope.launch {
            val file = romRepo.describe(uri)
            _gsiImport.update { it.copy(vendor = file) }
        }
    }

    fun clearGsiVendor() = _gsiImport.update { it.copy(vendor = null) }

    // Loads a gsi-manifest.json and fills the fields. A bad manifest shows its error and keeps the fields.
    fun pickGsiManifest(uri: Uri) {
        viewModelScope.launch {
            val file = runCatching { romRepo.describe(uri) }.getOrNull() ?: return@launch
            val parsed = runCatching {
                val text = romRepo.readManifestText(file)
                GsiManifestParser.parse(text)
            }
            parsed.onSuccess { manifest ->
                _gsiImport.update {
                    it.copy(
                        manifestFile = file,
                        name = manifest.name,
                        androidVersion = manifest.androidVersion,
                        apiLevel = manifest.apiLevel.toString(),
                        abis = manifest.abis.joinToString(", "),
                        description = manifest.description,
                        error = null,
                    )
                }
            }
            parsed.onFailure { e ->
                _gsiImport.update { it.copy(manifestFile = file, error = e.message ?: "Could not read ${file.name}") }
            }
        }
    }

    fun setGsiName(value: String) = _gsiImport.update { it.copy(name = value, error = null) }

    fun setGsiAndroidVersion(value: String) = _gsiImport.update { it.copy(androidVersion = value, error = null) }

    fun setGsiApiLevel(value: String) = _gsiImport.update { it.copy(apiLevel = value, error = null) }

    fun setGsiAbis(value: String) = _gsiImport.update { it.copy(abis = value, error = null) }

    fun setGsiDescription(value: String) = _gsiImport.update { it.copy(description = value, error = null) }

    fun startGsiImport() {
        val state = _gsiImport.value
        val system = state.system ?: return
        if (state.progress != null) return
        val manifest = try {
            val api = state.apiLevel.trim().toIntOrNull()
                ?: throw IOException("The manifest field 'apiLevel' must be a whole number, for example 33.")
            GsiManifestParser.validate(
                GsiManifest(
                    name = state.name,
                    androidVersion = state.androidVersion,
                    apiLevel = api,
                    abis = state.abis.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                    description = state.description,
                ),
            )
        } catch (e: Exception) {
            _gsiImport.update { it.copy(error = e.message ?: "Check the manifest fields.") }
            return
        }
        _gsiImport.update { it.copy(progress = ProvisionProgress(0f, "Checking ${system.name}"), error = null) }
        gsiImportJob = viewModelScope.launch {
            val result = romRepo.importGsiBox(manifest, system, state.vendor) { progress ->
                _gsiImport.update { if (it.progress == null) it else it.copy(progress = progress) }
            }
            result.onSuccess { rom ->
                _importError.value = "Packed ${rom.displayName} into a .vrom box."
                _gsiImport.value = GsiImportUiState()
            }
            result.onFailure { e ->
                _gsiImport.update { it.copy(progress = null, error = e.message ?: "Could not pack that GSI box") }
            }
        }
    }
}
