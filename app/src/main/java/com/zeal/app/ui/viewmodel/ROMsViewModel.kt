package com.zeal.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeal.app.data.models.ROMImage
import com.zeal.app.data.repository.CatalogRepository
import com.zeal.app.data.repository.DownloadManager
import com.zeal.app.data.repository.PickedFile
import com.zeal.app.data.repository.ROMRepository
import com.zeal.app.domain.DownloadItem
import com.zeal.app.domain.DownloadJobState
import com.zeal.app.domain.GsiManifest
import com.zeal.app.domain.GsiManifestParser
import com.zeal.app.domain.ProvisionProgress
import com.zeal.app.domain.RomArtifact
import com.zeal.app.domain.RomSources
import com.zeal.app.domain.WaydroidRelease
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BrowserDownloadState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    PAUSED,
    INSTALLING,
    FAILED,
    INSTALLED,
}

data class BrowserReleaseUi(
    val release: WaydroidRelease,
    val installedRom: ROMImage? = null,
    val state: BrowserDownloadState = BrowserDownloadState.NOT_DOWNLOADED,
    val fraction: Float = 0f,
    val message: String = "",
    val error: String? = null,
)

data class GsiDownloadUi(
    val artifact: RomArtifact,
    val state: BrowserDownloadState = BrowserDownloadState.NOT_DOWNLOADED,
    val fraction: Float = 0f,
    val message: String = "",
    val error: String? = null,
)

data class ROMsUiState(
    val releases: List<BrowserReleaseUi> = emptyList(),
    val webosReleases: List<BrowserReleaseUi> = emptyList(),
    val webosLoadError: String? = null,
    val yourImages: List<ROMImage> = emptyList(),
    val gsiDownloads: Map<String, GsiDownloadUi> = emptyMap(),
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val autoVendor: Boolean = true,
)

// The dialog that imports a system.img. removeOriginals is null until the user picks, as either answer has a cost.
data class RawImportUiState(
    val open: Boolean = false,
    val system: PickedFile? = null,
    val vendor: PickedFile? = null,
    val removeOriginals: Boolean? = null,
    val autoVendor: Boolean = true,
    val progress: ProvisionProgress? = null,
    val error: String? = null,
) {
    val canStart: Boolean get() = system != null && removeOriginals != null && progress == null
}

data class SavedGsiUi(val artifact: RomArtifact, val file: File, val sizeBytes: Long)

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
    val systemExpectedSha256: String? = null,
    val savedGsis: List<SavedGsiUi> = emptyList(),
    val autoVendor: Boolean = true,
    val progress: ProvisionProgress? = null,
    val error: String? = null,
) {
    val canStart: Boolean get() = system != null && name.isNotBlank() && androidVersion.isNotBlank() &&
        apiLevel.isNotBlank() && abis.isNotBlank() && progress == null
}

@HiltViewModel
class ROMsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val romRepo: ROMRepository,
    private val catalogRepository: CatalogRepository,
    private val downloadManager: DownloadManager,
) : ViewModel() {
    private data class InstallPhase(
        val releaseId: String,
        val message: String,
        val fraction: Float? = null,
        val paused: Boolean = false,
        val error: String? = null,
        val running: Boolean = true,
    )

    private data class BrowserStatus(
        val loading: Boolean = true,
        val error: String? = null,
        val autoVendor: Boolean = true,
        val phase: InstallPhase? = null,
        val webosReleases: List<WaydroidRelease> = emptyList(),
        val webosError: String? = null,
    )

    private val _releases = MutableStateFlow<List<WaydroidRelease>>(emptyList())
    private val _status = MutableStateFlow(BrowserStatus())

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    val uiState: StateFlow<ROMsUiState> = combine(
        _releases,
        romRepo.roms,
        downloadManager.items,
        _status,
    ) { releases, roms, items, status ->
        val local = roms.filter { it.isLocal }
        val allReleases = releases + status.webosReleases
        val browserAll = allReleases.map { release ->
            val installed = local.firstOrNull { rom ->
                rom.description.contains("[system-sha256=${release.system.sha256}]") &&
                    rom.localPath?.let { File(it).isFile } == true
            }
            val phase = status.phase?.takeIf { it.releaseId == release.id }
            val systemItem = items.firstOrNull { it.id == CatalogRepository.systemItemId(release) }
            val vendorItem = items.firstOrNull { it.id == CatalogRepository.vendorItemId(release) }
            val pairItems = listOfNotNull(systemItem, vendorItem)
            val fullBytes = release.system.sizeBytes + release.vendor.sizeBytes
            val sysDone = if (release.system.sizeBytes > 0) {
                (systemItem?.bytesDone ?: 0L).coerceAtMost(release.system.sizeBytes)
            } else {
                systemItem?.bytesDone ?: 0L
            }
            val venDone = if (release.vendor.sizeBytes > 0) {
                (vendorItem?.bytesDone ?: 0L).coerceAtMost(release.vendor.sizeBytes)
            } else {
                vendorItem?.bytesDone ?: 0L
            }
            val transferFraction = CatalogRepository.downloadFraction(sysDone, venDone, fullBytes)
            val failedItem = pairItems.firstOrNull { it.state == DownloadJobState.FAILED }
            val error = if (installed == null) phase?.error ?: failedItem?.error else null
            val state = when {
                installed != null -> BrowserDownloadState.INSTALLED
                phase?.error != null -> BrowserDownloadState.FAILED
                pairItems.any { it.state == DownloadJobState.PAUSED } -> BrowserDownloadState.PAUSED
                pairItems.any { it.state == DownloadJobState.DOWNLOADING || it.state == DownloadJobState.QUEUED } ->
                    BrowserDownloadState.DOWNLOADING
                phase?.running == true -> BrowserDownloadState.INSTALLING
                failedItem != null -> BrowserDownloadState.FAILED
                else -> BrowserDownloadState.NOT_DOWNLOADED
            }
            val message = when (state) {
                BrowserDownloadState.INSTALLED -> "Installed and ready."
                BrowserDownloadState.DOWNLOADING -> phase?.message ?: "Downloading system and vendor images…"
                BrowserDownloadState.PAUSED -> phase?.message ?: "Paused. Tap Resume to continue."
                BrowserDownloadState.INSTALLING -> phase?.message ?: "Checking and packing the .vrom…"
                BrowserDownloadState.FAILED -> error ?: "Download failed."
                BrowserDownloadState.NOT_DOWNLOADED -> ""
            }
            val fraction = when (state) {
                BrowserDownloadState.INSTALLED -> 1f
                BrowserDownloadState.DOWNLOADING, BrowserDownloadState.PAUSED ->
                    phase?.fraction?.takeIf { it > transferFraction } ?: transferFraction
                BrowserDownloadState.INSTALLING -> phase?.fraction ?: CatalogRepository.DOWNLOAD_SHARE
                else -> 0f
            }
            BrowserReleaseUi(
                release = release,
                installedRom = installed,
                state = state,
                fraction = fraction.coerceIn(0f, 1f),
                message = message,
                error = error,
            )
        }
        val browser = browserAll.filter { it.release.sourceId == "official-mainline" }
        val webosBrowser = browserAll.filter { it.release.sourceId != "official-mainline" }
        val installedTags = allReleases.map { "[system-sha256=${it.system.sha256}]" }
        val gsi = com.zeal.app.domain.RomSources.groups
            .flatMap { it.latest + it.older }
            .associate { artifact ->
                val item = items.firstOrNull { it.id == gsiItemId(artifact) }
                val total = artifact.sizeBytes.coerceAtLeast(1L)
                val state = when (item?.state) {
                    DownloadJobState.DOWNLOADING, DownloadJobState.QUEUED -> BrowserDownloadState.DOWNLOADING
                    DownloadJobState.PAUSED -> BrowserDownloadState.PAUSED
                    DownloadJobState.FAILED -> BrowserDownloadState.FAILED
                    DownloadJobState.DONE -> BrowserDownloadState.INSTALLED
                    null -> BrowserDownloadState.NOT_DOWNLOADED
                }
                val bytes = item?.bytesDone ?: 0L
                val message = when (state) {
                    BrowserDownloadState.DOWNLOADING -> "Downloading ${bytes / (1024 * 1024)} / ${artifact.sizeBytes / (1024 * 1024)} MB"
                    BrowserDownloadState.PAUSED -> "Paused. ${bytes / (1024 * 1024)} MB kept. Tap Resume."
                    BrowserDownloadState.FAILED -> item?.error?.ifBlank { "Download failed" } ?: "Download failed"
                    BrowserDownloadState.INSTALLED -> "SHA-256 check passed. Saved for manual import only."
                    else -> ""
                }
                artifact.id to GsiDownloadUi(
                    artifact = artifact,
                    state = state,
                    fraction = if (item?.state == DownloadJobState.DONE) 1f else (bytes.toFloat() / total).coerceIn(0f, 1f),
                    message = message,
                    error = item?.error?.takeIf { it.isNotBlank() },
                )
            }
        ROMsUiState(
            releases = browser,
            webosReleases = webosBrowser,
            webosLoadError = status.webosError,
            yourImages = local.filter { rom -> installedTags.none { rom.description.contains(it) } },
            gsiDownloads = gsi,
            isLoading = status.loading,
            loadError = status.error,
            autoVendor = status.autoVendor,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = ROMsUiState(),
    )

    private var installJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _status.update { it.copy(loading = true, error = null) }
            catalogRepository.fetchReleases().onSuccess { list ->
                _releases.value = list
                _status.update { it.copy(loading = false, error = null) }
            }.onFailure { error ->
                _status.update {
                    it.copy(
                        loading = false,
                        error = error.message ?: "Could not load the official Waydroid manifests.",
                    )
                }
            }
            catalogRepository.fetchWebosReleases().onSuccess { list ->
                _status.update { it.copy(webosReleases = list, webosError = null) }
            }.onFailure { error ->
                _status.update {
                    it.copy(webosError = error.message ?: "Could not load the webOS-ports Waydroid images.")
                }
            }
        }
    }

    fun setAutoVendor(value: Boolean) = _status.update { it.copy(autoVendor = value) }

    fun download(release: WaydroidRelease) {
        if (installJob?.isActive == true) return
        val includeVendor = _status.value.autoVendor
        _status.update {
            it.copy(phase = InstallPhase(release.id, "Checking the official Waydroid image pair…"))
        }
        val started = viewModelScope.launch {
            try {
                catalogRepository.installRelease(release, includeVendor) { update ->
                    _status.update { state ->
                        val phase = state.phase
                        if (phase?.releaseId != release.id) return@update state
                        state.copy(
                            phase = phase.copy(
                                message = update.message,
                                fraction = update.fraction,
                                paused = update.paused,
                            ),
                        )
                    }
                }.onSuccess { rom ->
                    _status.update { if (it.phase?.releaseId == release.id) it.copy(phase = null) else it }
                    _importError.value = "${rom.displayName} is ready. Open it to create an instance."
                }.onFailure { error ->
                    val message = error.message ?: "Could not install ${release.title}."
                    _status.update { state ->
                        if (state.phase?.releaseId != release.id) return@update state
                        state.copy(phase = InstallPhase(release.id, message, error = message, running = false))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
        installJob = started
        started.invokeOnCompletion { if (installJob === started) installJob = null }
    }

    fun pause(release: WaydroidRelease) {
        catalogRepository.pauseRelease(release)
        _status.update { state ->
            val phase = state.phase
            if (phase?.releaseId == release.id) {
                state.copy(phase = phase.copy(message = "Paused. Tap Resume to continue.", paused = true))
            } else {
                state
            }
        }
    }

    fun resume(release: WaydroidRelease) {
        if (installJob?.isActive == true) {
            catalogRepository.resumeRelease(release)
            _status.update { state ->
                val phase = state.phase
                if (phase?.releaseId == release.id) {
                    state.copy(phase = phase.copy(message = "Resuming download…", paused = false))
                } else {
                    state
                }
            }
        } else {
            download(release)
        }
    }

    fun downloadGsi(artifact: RomArtifact) {
        val dir = File(context.filesDir, "gsi-downloads").apply { mkdirs() }
        downloadManager.enqueue(
            id = gsiItemId(artifact),
            title = artifact.filename,
            kind = "GSI image",
            urls = listOf(artifact.url),
            dest = File(dir, artifact.filename),
            sha256 = artifact.sha256,
            expectedSize = artifact.sizeBytes,
        )
    }

    fun pauseGsi(artifact: RomArtifact) = downloadManager.pause(gsiItemId(artifact))

    fun resumeGsi(artifact: RomArtifact) = downloadManager.resume(gsiItemId(artifact))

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

    fun setRawAutoVendor(value: Boolean) = _rawImport.update { it.copy(autoVendor = value) }

    fun startRawImport() {
        val request = _rawImport.value
        val system = request.system ?: return
        val removeOriginals = request.removeOriginals ?: return
        if (request.progress != null) return
        _rawImport.update { it.copy(progress = ProvisionProgress(0f, "Checking ${system.name}"), error = null) }
        rawImportJob = viewModelScope.launch {
            val result = romRepo.importRawImages(
                system = system,
                vendor = request.vendor,
                removeOriginals = removeOriginals,
                alsoDownloadVendor = request.autoVendor,
            ) { progress ->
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

    private fun catalogArtifacts(): List<RomArtifact> = RomSources.groups.flatMap { it.latest + it.older }

    private fun savedGsis(): List<SavedGsiUi> {
        val dir = File(context.filesDir, "gsi-downloads")
        return catalogArtifacts().mapNotNull { artifact ->
            val file = File(dir, artifact.filename)
            if (file.isFile) SavedGsiUi(artifact, file, file.length()) else null
        }
    }

    private fun prefillFor(
        state: GsiImportUiState,
        artifact: RomArtifact,
        source: PickedFile,
    ): GsiImportUiState {
        val android = artifact.androidLabel.removePrefix("Android").trim().ifBlank { artifact.androidLabel }
        val label = "${artifact.romName} ${artifact.version} ${artifact.variant}".trim()
        return state.copy(
            system = source,
            systemExpectedSha256 = artifact.sha256,
            name = label,
            androidVersion = android,
            apiLevel = artifact.apiLevel.toString(),
            abis = "arm64-v8a",
            description = "$label, downloaded from the Zeal ROM browser. Pairs on paper, boot not tested.",
            error = null,
        )
    }

    fun openGsiImport() {
        _gsiImport.value = GsiImportUiState(open = true, savedGsis = savedGsis())
    }

    fun openGsiImportFor(artifact: RomArtifact) {
        val file = File(File(context.filesDir, "gsi-downloads"), artifact.filename)
        val list = savedGsis()
        if (!file.isFile) {
            _gsiImport.value = GsiImportUiState(
                open = true,
                savedGsis = list,
                error = "${artifact.filename} is not in Zeal storage. Download it again.",
            )
            return
        }
        val source = PickedFile(Uri.fromFile(file), file.name, file.length(), localPath = file.absolutePath)
        _gsiImport.value = prefillFor(GsiImportUiState(open = true, savedGsis = list), artifact, source)
    }

    fun pickSavedGsi(artifact: RomArtifact) {
        val file = File(File(context.filesDir, "gsi-downloads"), artifact.filename)
        val list = savedGsis()
        if (!file.isFile) {
            _gsiImport.update { it.copy(savedGsis = list, error = "${artifact.filename} is not in Zeal storage. Download it again.") }
            return
        }
        val source = PickedFile(Uri.fromFile(file), file.name, file.length(), localPath = file.absolutePath)
        _gsiImport.update { prefillFor(it.copy(savedGsis = list), artifact, source) }
    }

    // Also cancels a running pack, its partial files are removed
    fun closeGsiImport() {
        gsiImportJob?.cancel()
        _gsiImport.value = GsiImportUiState()
    }

    fun pickGsiSystem(uri: Uri) {
        viewModelScope.launch {
            val file = romRepo.describe(uri)
            val known = catalogArtifacts().firstOrNull { it.filename == file.name }
            _gsiImport.update { state ->
                if (known != null) {
                    prefillFor(state, known, file)
                } else {
                    state.copy(system = file, systemExpectedSha256 = null, error = null)
                }
            }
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

    fun setGsiAutoVendor(value: Boolean) = _gsiImport.update { it.copy(autoVendor = value) }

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
        val packsVendor = state.vendor != null || state.autoVendor
        _gsiImport.update { it.copy(progress = ProvisionProgress(0f, "Checking ${system.name}"), error = null) }
        gsiImportJob = viewModelScope.launch {
            val result = romRepo.importGsiBox(
                manifest = manifest,
                system = system,
                vendor = state.vendor,
                alsoDownloadVendor = state.autoVendor,
                expectedSha256 = state.systemExpectedSha256,
            ) { progress ->
                _gsiImport.update { if (it.progress == null) it else it.copy(progress = progress) }
            }
            result.onSuccess { rom ->
                _importError.value = if (packsVendor) {
                    "Packed ${rom.displayName} into a .vrom box. Pairs on paper, boot not tested."
                } else {
                    "Packed ${rom.displayName} into a .vrom box."
                }
                _gsiImport.value = GsiImportUiState()
            }
            result.onFailure { e ->
                _gsiImport.update { it.copy(progress = null, error = e.message ?: "Could not pack that GSI box") }
            }
        }
    }

    companion object {
        fun gsiItemId(artifact: RomArtifact): String = "gsi-${artifact.id}"
    }
}
