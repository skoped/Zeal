package com.zeal.app.data.repository

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.zeal.app.data.models.DownloadProgress
import com.zeal.app.data.models.ROMDownloadState
import com.zeal.app.data.models.ROMImage
import com.zeal.app.domain.CatalogArchive
import com.zeal.app.domain.DownloadMirrors
import com.zeal.app.domain.GsiBoxImporter
import com.zeal.app.domain.OtaManifest
import com.zeal.app.domain.WaydroidOta
import com.zeal.app.domain.GsiManifest
import com.zeal.app.domain.GsiManifestParser
import com.zeal.app.domain.GsiVendorChoice
import com.zeal.app.domain.GsiVendorChooser
import com.zeal.app.domain.ImageSource
import com.zeal.app.domain.XzImages
import com.zeal.app.domain.ProvisionProgress
import com.zeal.app.domain.RawRomStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class PickedFile(val uri: Uri, val name: String, val size: Long?, val localPath: String? = null)

data class RawImportResult(val rom: ROMImage, val message: String)

@Singleton
class ROMRepository @Inject constructor(@ApplicationContext private val context: Context, private val httpClient: OkHttpClient, private val downloadManager: DownloadManager) {
    private val romsDir = File(context.filesDir, "roms").also { it.mkdirs() }
    private val localRomsFile = File(romsDir, "local_roms.json")
    private val rawRoms = RawRomStore(romsDir, File(context.filesDir, "instances")) { StatFs(romsDir.path).availableBytes }
        .also { it.removeUnfinished() }
    private val gsiImporter = GsiBoxImporter()
    private val json = Json { ignoreUnknownKeys = true }
    private val verifyCache = ConcurrentHashMap<String, Boolean>()

    private val _manifestRoms = MutableStateFlow<List<ROMImage>>(emptyList())
    private val _localRoms = MutableStateFlow(loadLocalRoms())
    val roms: Flow<List<ROMImage>> = combine(_manifestRoms, _localRoms) { manifest, local -> manifest + local }

    private val _downloadProgress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val downloadProgress: Flow<Map<String, DownloadProgress>> = _downloadProgress.asStateFlow()

    // The old anYemu manifest host is gone. The ROMs tab now reads the official Waydroid OTA
    // manifests directly, so there is no remote manifest list to cache here.
    suspend fun fetchManifest(): Result<List<ROMImage>> = withContext(Dispatchers.IO) {
        _manifestRoms.value = emptyList()
        Result.success(emptyList())
    }

    /** Finds an installed Waydroid box by the system image SHA-256 tag written at install time. */
    fun installedWaydroid(systemSha256: String): ROMImage? = _localRoms.value.firstOrNull { rom ->
        rom.description.contains("[system-sha256=$systemSha256]") && rom.localPath?.let { File(it).isFile } == true
    }

    /** Downloads the selected Waydroid arm64 vendor zip through DownloadManager and returns the verified file. */
    private suspend fun downloadWaydroidVendor(
        choice: GsiVendorChoice,
        onProgress: (ProvisionProgress) -> Unit,
    ): File {
        val urls: List<String>
        val sha256: String
        val sizeBytes: Long
        if (choice.url != null && choice.sha256 != null && choice.sizeBytes != null) {
            urls = DownloadMirrors.candidates(choice.url)
            sha256 = choice.sha256
            sizeBytes = choice.sizeBytes
        } else {
            val request = Request.Builder().url(choice.url ?: WaydroidOta.VENDOR_OTA_URL).header("User-Agent", "Zeal").build()
            val body = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("Vendor manifest HTTP ${response.code}")
                response.body.string()
            }
            val meta = OtaManifest.parse(body)
            urls = DownloadMirrors.candidates(meta.url)
            sha256 = meta.sha256
            sizeBytes = meta.sizeBytes
        }
        val dest = File(context.filesDir, "waydroid-downloads/${choice.filename}").apply { parentFile?.mkdirs() }
        onProgress(ProvisionProgress(0f, "Downloading ${choice.label} vendor image…"))
        val id = downloadManager.enqueue(
            id = "waydroid-${choice.id}-vendor",
            title = "Waydroid ${choice.label} vendor image",
            kind = "vendor image",
            urls = urls,
            dest = dest,
            sha256 = sha256,
            expectedSize = sizeBytes,
        )
        val file = downloadManager.await(id).getOrThrow()
        if (!file.isFile || !hashFile(file).equals(sha256, ignoreCase = true)) {
            downloadManager.remove(id)
            file.delete()
            throw IOException("Vendor image SHA-256 check failed for ${choice.filename}. Try again.")
        }
        return file
    }

    // Every ROM download goes through the DownloadManager, which reuses ResumableDownloader.
    suspend fun download(rom: ROMImage, onProgress: (DownloadProgress) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        val dest = File(romsDir, "${rom.id}.vrom")
        val itemId = "rom-${rom.id}"
        val id = downloadManager.enqueue(
            id = itemId,
            title = rom.displayName,
            kind = "ROM",
            urls = com.zeal.app.domain.DownloadMirrors.candidates(rom.downloadUrl),
            dest = dest,
            sha256 = rom.sha256,
            expectedSize = rom.sizeBytes,
        )
        val watcher = launch {
            downloadManager.items.collect { list ->
                val item = list.find { it.id == id } ?: return@collect
                val state = when (item.state) {
                    com.zeal.app.domain.DownloadJobState.DONE -> ROMDownloadState.READY
                    com.zeal.app.domain.DownloadJobState.FAILED -> ROMDownloadState.NOT_DOWNLOADED
                    else -> ROMDownloadState.DOWNLOADING
                }
                val total = if (item.totalBytes > 0) item.totalBytes else rom.sizeBytes
                updateProgress(rom.id, item.bytesDone, total, state)
                onProgress(DownloadProgress(rom.id, item.bytesDone, total, state))
            }
        }
        val result = downloadManager.await(id)
        watcher.cancel()
        result.onSuccess {
            updateProgress(rom.id, rom.sizeBytes, rom.sizeBytes, ROMDownloadState.READY)
            refreshROM(rom.id, dest)
        }.onFailure { e ->
            updateProgress(rom.id, 0L, rom.sizeBytes, ROMDownloadState.NOT_DOWNLOADED)
        }
        result
    }

    // Null once deleted, otherwise the reason it wasn't: instances of a raw ROM link to its files, so those have to go first
    suspend fun delete(rom: ROMImage): String? = withContext(Dispatchers.IO) {
        if (rom.isLocal) {
            if (RawRomStore.isRawRom(rom.localPath)) {
                rawRoms.delete(rom.id)?.let { return@withContext it }
            } else {
                rom.localPath?.let { File(it).delete() }
            }
            _localRoms.value = _localRoms.value.filterNot { it.id == rom.id }
            saveLocalRoms()
        } else {
            File(romsDir, "${rom.id}.vrom").delete()
            refreshROM(rom.id, null)
        }
        null
    }

    suspend fun describe(uri: Uri): PickedFile = withContext(Dispatchers.IO) {
        var name: String? = null
        var size: Long? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    if (!c.isNull(0)) name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        PickedFile(uri, name ?: uri.lastPathSegment ?: "image", size)
    }

    // Stores a picked system.img (and vendor.img) as a ROM. The guest engines open plain paths, so a document can't be used in place:
    // it is copied, and with removeOriginals the picked documents are deleted once the stored copy has been read back.
    suspend fun importRawImages(
        system: PickedFile,
        vendor: PickedFile?,
        removeOriginals: Boolean,
        alsoDownloadVendor: Boolean = true,
        onProgress: (ProvisionProgress) -> Unit,
    ): Result<RawImportResult> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "raw-vendor-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val vendorSource = when {
                vendor != null -> source(vendor)
                alsoDownloadVendor -> {
                    val zip = downloadWaydroidVendor(GsiVendorChooser.mainline(), onProgress)
                    val extracted = CatalogArchive.extractImage(zip, File(tempDir, "vendor.img"))
                    ImageSource("vendor.img", extracted.size) { FileInputStream(extracted.file) }
                }
                else -> null
            }
            val stored = rawRoms.import(
                id = "local-${UUID.randomUUID()}",
                system = source(system),
                vendor = vendorSource,
                onProgress = onProgress,
                checkCancelled = { ensureActive() },
            )
            val rom = _localRoms.value.find { it.id == stored.id } ?: ROMImage(
                id = stored.id,
                displayName = stored.manifest.displayName,
                androidVersion = stored.manifest.androidVersion,
                apiLevel = stored.manifest.apiLevel,
                description = stored.manifest.description,
                downloadUrl = "",
                sha256 = stored.manifest.sha256.getValue("system.img"),
                sizeBytes = stored.manifest.sizes.values.sum(),
                supportedAbis = stored.manifest.supportedAbis,
                has32BitSupport = stored.manifest.has32BitSupport,
                releaseDate = "",
                isLocal = true,
                localPath = File(stored.dir, "system.img").absolutePath,
                isDownloaded = true,
                downloadState = ROMDownloadState.READY,
            ).also {
                _localRoms.value = _localRoms.value + it
                saveLocalRoms()
            }

            val what = if (stored.reused) "Already imported as ${rom.displayName}, nothing was copied." else "Imported ${rom.displayName}."
            val originals = when {
                !removeOriginals -> "The original files were kept."
                !rawRoms.verify(stored, onProgress) { ensureActive() } ->
                    "The stored copy does not match, so the originals were kept. Delete this ROM and import it again."
                listOfNotNull(system, vendor).map { deleteDocument(it.uri) }.all { it } -> "The original files were deleted."
                else -> "An original file could not be deleted and still takes up space. Delete it in your file manager."
            }
            Result.success(RawImportResult(rom, "$what $originals"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // Reads a picked manifest file (gsi-manifest.json) as text, with a small size limit
    suspend fun readManifestText(file: PickedFile): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(file.uri)?.use { input ->
            val buf = ByteArray(MAX_MANIFEST_BYTES + 1)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        } ?: throw IOException("Could not open ${file.name}")
        if (bytes.size > MAX_MANIFEST_BYTES) {
            throw IOException("${file.name} is too large to be a GSI manifest (the limit is 64 KB).")
        }
        String(bytes, Charsets.UTF_8)
    }

    // Packs a raw GSI system.img (+ optionally vendor.img) and a validated manifest into a .vrom box,
    // then registers it as a local ROM like any other imported .vrom
    suspend fun importGsiBox(
        manifest: GsiManifest,
        system: PickedFile,
        vendor: PickedFile?,
        alsoDownloadVendor: Boolean = true,
        expectedSha256: String? = null,
        onProgress: (ProvisionProgress) -> Unit,
    ): Result<ROMImage> = withContext(Dispatchers.IO) {
        val cleaned = try {
            GsiManifestParser.validate(manifest)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        if (expectedSha256 != null) {
            val actual = try {
                hashPickedFile(system)
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
            if (!actual.equals(expectedSha256, ignoreCase = true)) {
                return@withContext Result.failure(
                    IOException("SHA-256 check failed for ${system.name}. Download it again before making a GSI box."),
                )
            }
        }
        val id = "gsi-${UUID.randomUUID()}"
        val out = File(romsDir, "$id.vrom")
        val tmpDir = File(romsDir, ".$id.importing")
        try {
            val choice = if (vendor == null && alsoDownloadVendor) {
                GsiVendorChooser.forApi(cleaned.apiLevel) ?: return@withContext Result.failure(
                    IOException(
                        "No available Waydroid vendor can pair with GSI API ${cleaned.apiLevel}. " +
                            "Android 16 (API 36) is older than the API 37 webOS-ports vendor. " +
                            "Pick a matching vendor image or turn off the auto vendor switch.",
                    ),
                )
            } else {
                null
            }
            val vendorSource = when {
                vendor != null -> source(vendor)
                choice != null -> {
                    val zip = downloadWaydroidVendor(choice, onProgress)
                    ImageSource(choice.filename, zip.length()) { FileInputStream(zip) }
                }
                else -> null
            }
            gsiImporter.import(
                manifest = cleaned,
                system = source(system),
                vendor = vendorSource,
                output = out,
                tempDir = tmpDir,
                freeBytes = StatFs(romsDir.path).availableBytes,
                onProgress = onProgress,
                checkCancelled = { ensureActive() },
            )
            importLocalRom(out).also { if (it.isFailure) out.delete() }
        } catch (e: CancellationException) {
            out.delete()
            throw e
        } catch (e: Exception) {
            out.delete()
            Result.failure(e)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private fun source(file: PickedFile) = ImageSource(
        name = file.name,
        size = file.size,
        xz = XzImages.looksCompressed(file.name),
    ) {
        val local = file.localPath
        if (local != null) {
            FileInputStream(local)
        } else {
            context.contentResolver.openInputStream(file.uri) ?: error("Could not open ${file.name}")
        }
    }

    private fun hashPickedFile(file: PickedFile): String {
        val local = file.localPath
        if (local != null) {
            val stored = File(local)
            if (!stored.isFile) throw IOException("${file.name} is missing from Zeal storage. Download it again.")
            return hashFile(stored)
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(file.uri)
            ?: throw IOException("Could not open ${file.name}")
        input.use { stream ->
            val buf = ByteArray(BUFFER_SIZE)
            var read: Int
            while (stream.read(buf).also { read = it } != -1) digest.update(buf, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun deleteDocument(uri: Uri): Boolean =
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)

    // Copies a picked .vrom into app storage, reads its embedded manifest.json for metadata, and registers it alongside the manifest-fetched ROMs
    suspend fun importLocalRom(sourceUri: Uri): Result<ROMImage> = withContext(Dispatchers.IO) {
        runCatching {
            val id = "local-${UUID.randomUUID()}"
            val dest = File(romsDir, "$id.vrom")

            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                dest.outputStream().buffered(BUFFER_SIZE).use { output ->
                    val buf = ByteArray(BUFFER_SIZE)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        output.write(buf, 0, read)
                        digest.update(buf, 0, read)
                    }
                }
            } ?: error("Could not open the selected file")

            val entry = runCatching { readVromManifest(dest) }.getOrNull()
                ?: run {
                    dest.delete()
                    error("Not a valid .vrom file (missing or unreadable manifest.json)")
                }

            val rom = ROMImage(
                id = id,
                displayName = entry.displayName,
                androidVersion = entry.androidVersion,
                apiLevel = entry.apiLevel,
                description = entry.description.ifBlank { "Imported from device storage" },
                downloadUrl = "",
                sha256 = digest.digest().joinToString("") { "%02x".format(it) },
                sizeBytes = dest.length(),
                supportedAbis = entry.supportedAbis,
                has32BitSupport = entry.has32BitSupport,
                releaseDate = entry.releaseDate,
                isLocal = true,
                localPath = dest.absolutePath,
                isDownloaded = true,
                downloadState = ROMDownloadState.READY,
            )

            _localRoms.value = _localRoms.value + rom
            saveLocalRoms()
            rom
        }
    }

    // Moves a .vrom generated in-app into app storage, reads its manifest.json, and registers it alongside the manifest-fetched ROMs
    suspend fun importLocalRom(file: File): Result<ROMImage> = withContext(Dispatchers.IO) {
        val id = "local-${UUID.randomUUID()}"
        val dest = File(romsDir, "$id.vrom")
        try {
            if (!file.isFile) error("The generated .vrom file is missing")
            if (!file.renameTo(dest)) {
                file.inputStream().buffered(BUFFER_SIZE).use { input ->
                    dest.outputStream().buffered(BUFFER_SIZE).use { output ->
                        val buf = ByteArray(BUFFER_SIZE)
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) output.write(buf, 0, read)
                    }
                }
                file.delete()
            }

            val entry = runCatching { readVromManifest(dest) }.getOrNull()
                ?: error("Not a valid .vrom file (missing or unreadable manifest.json)")

            val rom = ROMImage(
                id = id,
                displayName = entry.displayName,
                androidVersion = entry.androidVersion,
                apiLevel = entry.apiLevel,
                description = entry.description.ifBlank { "Imported into Zeal" },
                downloadUrl = "",
                sha256 = hashFile(dest),
                sizeBytes = dest.length(),
                supportedAbis = entry.supportedAbis,
                has32BitSupport = entry.has32BitSupport,
                releaseDate = entry.releaseDate,
                isLocal = true,
                localPath = dest.absolutePath,
                isDownloaded = true,
                downloadState = ROMDownloadState.READY,
            )

            _localRoms.value = _localRoms.value + rom
            saveLocalRoms()
            Result.success(rom)
        } catch (e: CancellationException) {
            dest.delete()
            throw e
        } catch (e: Exception) {
            dest.delete()
            Result.failure(e)
        }
    }

    private fun readVromManifest(vromFile: File): VromManifestEntry {
        ZipFile(vromFile).use { zip ->
            val entry = zip.getEntry("manifest.json") ?: error("manifest.json not found in archive")
            val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            return json.decodeFromString(text)
        }
    }

    private fun loadLocalRoms(): List<ROMImage> {
        if (!localRomsFile.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<ROMImage>>(localRomsFile.readText()) }.getOrDefault(emptyList())
    }

    private fun saveLocalRoms() {
        runCatching { localRomsFile.writeText(json.encodeToString(_localRoms.value)) }
    }

    fun getROMFile(romId: String): File? {
        val f = File(romsDir, "$romId.vrom")
        return if (f.exists()) f else null
    }

    fun getRom(romId: String): ROMImage? = (_manifestRoms.value + _localRoms.value).find { it.id == romId }

    private fun hashFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(BUFFER_SIZE).use { stream ->
            val buf = ByteArray(BUFFER_SIZE)
            var read: Int
            while (stream.read(buf).also { read = it } != -1) digest.update(buf, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    // Hashing a multi-GB ROM takes seconds, so the answer is remembered until the file or the expected hash changes
    private fun verifyFile(file: File, expectedSha256: String): Boolean {
        if (!file.exists()) return false
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}|$expectedSha256"
        return verifyCache.getOrPut(key) { hashFile(file).equals(expectedSha256, ignoreCase = true) }
    }

    private fun updateProgress(romId: String, downloaded: Long, total: Long, state: ROMDownloadState) {
        _downloadProgress.value = _downloadProgress.value + (romId to DownloadProgress(romId, downloaded, total, state))
    }

    private fun refreshROM(romId: String, localFile: File?) {
        _manifestRoms.value = _manifestRoms.value.map { rom ->
            if (rom.id == romId) {
                rom.copy(
                    localPath = localFile?.absolutePath,
                    isDownloaded = localFile != null,
                    downloadState = if (localFile != null) ROMDownloadState.READY else ROMDownloadState.NOT_DOWNLOADED,
                )
            } else {
                rom
            }
        }
    }

    @Serializable
    private data class VromManifestEntry(
        val displayName: String,
        val androidVersion: String,
        val apiLevel: Int,
        val supportedAbis: List<String>,
        val description: String = "",
        val has32BitSupport: Boolean = false,
        val releaseDate: String = "",
    )

    companion object {
        private const val MANIFEST_URL = "https://vineos.hexadecinull.dpdns.org/roms/manifest.json"
        private const val MAX_MANIFEST_BYTES = 64 * 1024
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 250L
        private const val MB = 1024L * 1024L
        private const val MIN_FREE_BYTES = 256L * MB
    }
}
