package com.zeal.app.data.repository

import android.content.Context
import com.zeal.app.data.models.ROMImage
import com.zeal.app.domain.CatalogArchive
import com.zeal.app.domain.DownloadJobState
import com.zeal.app.domain.DownloadMirrors
import com.zeal.app.domain.ResumableDownloader
import com.zeal.app.domain.WaydroidOta
import com.zeal.app.domain.WaydroidRelease
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** One update from an official Waydroid download: what is happening, how far it is, and if it is paused or retrying. */
data class CatalogUpdate(
    val message: String,
    val fraction: Float?,
    val retrying: Boolean = false,
    val paused: Boolean = false,
)

/** One-tap installer for official Waydroid LineageOS arm64 images. */
@Singleton
class CatalogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val romRepo: ROMRepository,
    private val httpClient: OkHttpClient,
    private val downloadManager: DownloadManager,
) {
    /** Reads the system VANILLA and vendor MAINLINE OTA manifests and pairs every system image with the newest vendor. */
    suspend fun fetchReleases(): Result<List<WaydroidRelease>> = withContext(Dispatchers.IO) {
        runCatching {
            val systemBody = fetchBody(WaydroidOta.SYSTEM_OTA_URL)
            val vendorBody = fetchBody(WaydroidOta.VENDOR_OTA_URL)
            WaydroidOta.parseReleases(systemBody, vendorBody)
        }
    }

    /** The checked webOS-ports LineageOS 24.2 pair for waydroid_arm64_only (system + vendor). */
    fun fetchWebosReleases(): Result<List<WaydroidRelease>> =
        runCatching { WaydroidOta.webosReleases() }

    suspend fun quickRunLineage(
        includeVendor: Boolean = true,
        onProgress: (CatalogUpdate) -> Unit,
    ): Result<ROMImage> = withContext(Dispatchers.IO) {
        val releases = fetchReleases().getOrElse { return@withContext Result.failure(it) }
        val latest = releases.firstOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Waydroid manifest lists no system image."))
        installRelease(latest, includeVendor, onProgress)
    }

    /**
     * Downloads one system image and, when includeVendor is true, the matching MAINLINE vendor.
     * Both downloads go through DownloadManager, so pause, resume, restart and mirror fallback
     * work exactly like the Downloads queue. After verification Zeal unpacks the pair and
     * installs a ready .vrom box.
     */
    suspend fun installRelease(
        release: WaydroidRelease,
        includeVendor: Boolean = true,
        onProgress: (CatalogUpdate) -> Unit,
    ): Result<ROMImage> = withContext(Dispatchers.IO) {
        try {
            romRepo.installedWaydroid(release.system.sha256)?.let { rom ->
                onProgress(CatalogUpdate("Installed ${rom.displayName}.", 1f))
                return@withContext Result.success(rom)
            }
            // Keep zips outside the work directory so paused or failed runs resume from the same file.
            val downloadsDir = File(context.filesDir, "waydroid-downloads").apply { mkdirs() }
            val workDir = File(context.cacheDir, "waydroid-work-${release.id}").apply {
                deleteRecursively()
                mkdirs()
            }
            val systemZip = File(downloadsDir, "${release.id}-system.zip")
            val vendorZip = File(downloadsDir, "${release.id}-vendor.zip")
            try {
                onProgress(CatalogUpdate("Checking the official Waydroid image pair…", null))
                val fullBytes = release.system.sizeBytes + if (includeVendor) release.vendor.sizeBytes else 0L
                val totalBoth = fullBytes.takeIf { it > 0 }
                val remaining = haveBytes(systemZip, release.system.sizeBytes) +
                    if (includeVendor) haveBytes(vendorZip, release.vendor.sizeBytes) else 0L
                val left = (fullBytes - remaining).coerceAtLeast(0L)
                val needed = left * 3L + 512L * 1024 * 1024
                val free = context.filesDir.usableSpace
                if (free > 0 && free < needed) {
                    error("Not enough free storage (need about ${needed / MB} MB, have ${free / MB} MB)")
                }

                val systemId = systemItemId(release)
                downloadManager.enqueue(
                    id = systemId,
                    title = "${release.title} system image",
                    kind = "system image",
                    urls = DownloadMirrors.candidates(release.system.url),
                    dest = systemZip,
                    sha256 = release.system.sha256,
                    expectedSize = release.system.sizeBytes,
                )
                val vendorId = if (includeVendor) {
                    downloadManager.enqueue(
                        id = vendorItemId(release),
                        title = "${release.title} vendor image",
                        kind = "vendor image",
                        urls = DownloadMirrors.candidates(release.vendor.url),
                        dest = vendorZip,
                        sha256 = release.vendor.sha256,
                        expectedSize = release.vendor.sizeBytes,
                    )
                } else {
                    null
                }

                onProgress(
                    CatalogUpdate(
                        "Downloading ${release.title} system image: 0 / ${release.system.sizeBytes / MB} MB",
                        if (totalBoth != null) 0f else null,
                    ),
                )
                kotlinx.coroutines.coroutineScope {
                    val watcher = launch {
                        downloadManager.items.collect { list ->
                            val sys = list.find { it.id == systemId } ?: return@collect
                            val ven = vendorId?.let { id -> list.find { it.id == id } }
                            val sysDone = if (release.system.sizeBytes > 0) {
                                sys.bytesDone.coerceAtMost(release.system.sizeBytes)
                            } else {
                                sys.bytesDone
                            }
                            val venDone = if (ven != null && release.vendor.sizeBytes > 0) {
                                ven.bytesDone.coerceAtMost(release.vendor.sizeBytes)
                            } else {
                                ven?.bytesDone ?: 0L
                            }
                            val fraction = if (totalBoth != null) downloadFraction(sysDone, venDone, totalBoth) else null
                            val items = listOfNotNull(sys, ven)
                            val active = items.firstOrNull { it.state == DownloadJobState.DOWNLOADING }
                                ?: items.firstOrNull { it.state == DownloadJobState.FAILED }
                                ?: items.firstOrNull { it.state == DownloadJobState.PAUSED }
                                ?: items.firstOrNull { it.state == DownloadJobState.QUEUED }
                                ?: sys
                            val label = if (active.id == systemId) "system image" else "vendor image"
                            val mb = "${active.bytesDone / MB} / ${active.totalBytes / MB} MB"
                            val message = when (active.state) {
                                DownloadJobState.DOWNLOADING -> "Downloading ${release.title} $label: $mb"
                                DownloadJobState.QUEUED -> "Waiting to download ${release.title} $label"
                                DownloadJobState.PAUSED -> "Paused ${release.title} $label. Tap Resume to continue. $mb kept."
                                DownloadJobState.FAILED -> "Download failed: ${active.error}"
                                DownloadJobState.DONE -> "Downloaded ${release.title} $label"
                            }
                            val paused = items.any { it.state == DownloadJobState.PAUSED }
                            onProgress(
                                CatalogUpdate(
                                    message = message,
                                    fraction = fraction,
                                    retrying = active.state == DownloadJobState.FAILED,
                                    paused = paused,
                                ),
                            )
                        }
                    }
                    val sysResult = downloadManager.await(systemId)
                    val venResult = vendorId?.let { downloadManager.await(it) }
                    watcher.cancel()
                    sysResult.getOrThrow()
                    venResult?.getOrThrow()
                }

                onProgress(
                    CatalogUpdate(
                        if (includeVendor) "Extracting system and vendor images…" else "Extracting system image…",
                        if (totalBoth != null) 0.92f else null,
                    ),
                )
                val images = if (includeVendor) {
                    CatalogArchive.unpack(systemZip, vendorZip, workDir)
                } else {
                    val system = CatalogArchive.extractImage(systemZip, File(workDir, "system.img"))
                    systemZip.delete()
                    listOf(system)
                }
                val description = buildString {
                    append("${release.sourceName} system ${release.system.filename} ")
                    append("[system-sha256=${release.system.sha256}]")
                    if (includeVendor) {
                        append(" with ${release.vendorName} vendor ${release.vendor.filename}")
                    } else {
                        append(" (no vendor image included)")
                    }
                }
                onProgress(CatalogUpdate("Packing ready .vrom…", if (totalBoth != null) 0.96f else null))
                val vrom = File(workDir, "${release.id}.vrom")
                CatalogArchive.packVrom(
                    out = vrom,
                    displayName = "${release.title} (${release.releaseDate})",
                    description = description,
                    images = images,
                    androidVersion = release.androidVersion,
                    apiLevel = release.apiLevel,
                    releaseDate = release.releaseDate,
                )
                onProgress(CatalogUpdate("Installing ${release.title}…", if (totalBoth != null) 0.98f else null))
                val rom = romRepo.importLocalRom(vrom).getOrThrow()
                onProgress(CatalogUpdate("Installed ${rom.displayName}.", 1f))
                Result.success(rom)
            } finally {
                workDir.deleteRecursively()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun pauseRelease(release: WaydroidRelease) {
        downloadManager.pause(systemItemId(release))
        downloadManager.pause(vendorItemId(release))
    }

    fun resumeRelease(release: WaydroidRelease) {
        downloadManager.resume(systemItemId(release))
        downloadManager.resume(vendorItemId(release))
    }

    private fun fetchBody(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "Zeal").build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("OTA manifest HTTP ${response.code}")
            response.body.string()
        }
    }

    private fun haveBytes(finalZip: File, expected: Long): Long {
        val part = File(finalZip.parentFile, finalZip.name + ".part")
        val have = if (finalZip.isFile) finalZip.length() else if (part.isFile) part.length() else 0L
        return if (expected > 0) have.coerceAtMost(expected) else have
    }

    companion object {
        const val SYSTEM_OTA_URL = WaydroidOta.SYSTEM_OTA_URL
        const val VENDOR_OTA_URL = WaydroidOta.VENDOR_OTA_URL

        private const val MB = 1024L * 1024L

        /** Part of the bar used by the two downloads; the rest is for unpacking and installing. */
        const val DOWNLOAD_SHARE = 0.88f

        fun systemItemId(release: WaydroidRelease): String = "${release.id}-system"

        fun vendorItemId(release: WaydroidRelease): String = "${release.id}-vendor"

        /** Progress of the download stage across the full bar, from the bytes of both images. */
        fun downloadFraction(systemDone: Long, vendorDone: Long, totalBoth: Long): Float {
            if (totalBoth <= 0) return 0f
            val done = (systemDone.coerceAtLeast(0L) + vendorDone.coerceAtLeast(0L)).coerceAtMost(totalBoth)
            return DOWNLOAD_SHARE * done.toFloat() / totalBoth.toFloat()
        }
    }
}
