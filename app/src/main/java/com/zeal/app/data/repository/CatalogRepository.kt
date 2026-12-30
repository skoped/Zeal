package com.zeal.app.data.repository

import android.content.Context
import com.zeal.app.data.models.ROMImage
import com.zeal.app.domain.CatalogArchive
import com.zeal.app.domain.DownloadMirrors
import com.zeal.app.domain.DownloadJobState
import com.zeal.app.domain.DownloadProgress
import com.zeal.app.domain.DownloadState
import com.zeal.app.domain.OtaImage
import com.zeal.app.domain.OtaManifest
import com.zeal.app.domain.ResumableDownloader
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

/** One update from the LineageOS quick-run flow: what is happening, how far it is, and if it is retrying. */
data class CatalogUpdate(
    val message: String,
    val fraction: Float?,
    val retrying: Boolean = false,
)

/** One-tap installer for the official Waydroid LineageOS arm64 images. */
@Singleton
class CatalogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val romRepo: ROMRepository,
    private val httpClient: OkHttpClient,
    private val downloadManager: DownloadManager,
) {
    suspend fun quickRunLineage(onProgress: (CatalogUpdate) -> Unit): Result<ROMImage> = withContext(Dispatchers.IO) {
        runCatching {
            // Partial downloads live outside catalog-work, so a cancel or a failed run can resume later
            val downloadsDir = File(context.cacheDir, "catalog-downloads").apply { mkdirs() }
            val workDir = File(context.cacheDir, "catalog-work").apply {
                deleteRecursively()
                mkdirs()
            }
            val systemZip = File(downloadsDir, "system.zip")
            val vendorZip = File(downloadsDir, "vendor.zip")
            try {
                onProgress(CatalogUpdate("Checking official Waydroid OTA…", null))
                val systemImg = fetchLatest(SYSTEM_OTA_URL)
                val vendorImg = fetchLatest(VENDOR_OTA_URL)
                val totalBoth = (systemImg.sizeBytes + vendorImg.sizeBytes).takeIf { it > 0 }
                val remaining = haveBytes(systemZip, systemImg.sizeBytes) + haveBytes(vendorZip, vendorImg.sizeBytes)
                val left = ((systemImg.sizeBytes + vendorImg.sizeBytes) - remaining).coerceAtLeast(0L)
                val needed = left * 3L + 512L * 1024 * 1024
                val free = context.filesDir.usableSpace
                if (free > 0 && free < needed) {
                    error("Not enough free storage (need about ${needed / MB} MB, have ${free / MB} MB)")
                }

                val systemId = downloadManager.enqueue(
                    id = "catalog-system",
                    title = "LineageOS 20 system image",
                    kind = "system image",
                    urls = DownloadMirrors.candidates(systemImg.url),
                    dest = systemZip,
                    sha256 = systemImg.sha256,
                    expectedSize = systemImg.sizeBytes,
                )
                val vendorId = downloadManager.enqueue(
                    id = "catalog-vendor",
                    title = "LineageOS 20 vendor image",
                    kind = "vendor image",
                    urls = DownloadMirrors.candidates(vendorImg.url),
                    dest = vendorZip,
                    sha256 = vendorImg.sha256,
                    expectedSize = vendorImg.sizeBytes,
                )
                onProgress(
                    CatalogUpdate(
                        "Downloading LineageOS 20 $LABEL_SYSTEM: 0 / ${systemImg.sizeBytes / MB} MB",
                        if (totalBoth != null) 0f else null,
                    ),
                )
                kotlinx.coroutines.coroutineScope {
                    val watcher = launch {
                        downloadManager.items.collect { list ->
                            val sys = list.find { it.id == systemId } ?: return@collect
                            val ven = list.find { it.id == vendorId } ?: return@collect
                            val fraction = if (totalBoth != null) downloadFraction(sys.bytesDone, ven.bytesDone, totalBoth) else null
                            val active = listOf(sys, ven).firstOrNull { it.state == DownloadJobState.DOWNLOADING }
                                ?: listOf(sys, ven).firstOrNull { it.state == DownloadJobState.FAILED }
                                ?: listOf(sys, ven).firstOrNull { it.state == DownloadJobState.PAUSED }
                                ?: listOf(sys, ven).firstOrNull { it.state == DownloadJobState.QUEUED }
                                ?: sys
                            val label = if (active.id == systemId) LABEL_SYSTEM else LABEL_VENDOR
                            val mb = "${active.bytesDone / MB} / ${active.totalBytes / MB} MB"
                            val message = when (active.state) {
                                DownloadJobState.DOWNLOADING -> "Downloading LineageOS 20 $label: $mb"
                                DownloadJobState.QUEUED -> "Waiting to download LineageOS 20 $label"
                                DownloadJobState.PAUSED -> "Paused LineageOS 20 $label. Resume it in Settings → Downloads. $mb kept."
                                DownloadJobState.FAILED -> "Download failed: ${active.error}"
                                DownloadJobState.DONE -> "Downloaded LineageOS 20 $label"
                            }
                            onProgress(CatalogUpdate(message, fraction, retrying = active.state == DownloadJobState.FAILED))
                        }
                    }
                    val sysResult = downloadManager.await(systemId)
                    val venResult = downloadManager.await(vendorId)
                    watcher.cancel()
                    sysResult.getOrThrow()
                    venResult.getOrThrow()
                }

                onProgress(CatalogUpdate("Extracting system and vendor images…", if (totalBoth != null) 0.92f else null))
                val images = CatalogArchive.unpack(systemZip, vendorZip, workDir)
                onProgress(CatalogUpdate("Packing .vrom for in-app boot…", if (totalBoth != null) 0.96f else null))
                val vrom = File(workDir, "lineage-20-waydroid-arm64.vrom")
                CatalogArchive.packVrom(
                    out = vrom,
                    displayName = "LineageOS 20 (Waydroid arm64)",
                    description = "Official Waydroid OTA image, installed from the Get Android tab",
                    images = images,
                )
                onProgress(CatalogUpdate("Installing ROM…", if (totalBoth != null) 0.98f else null))
                val rom = romRepo.importLocalRom(vrom).getOrThrow()
                onProgress(CatalogUpdate("Installed LineageOS 20.", 1f))
                rom
            } finally {
                workDir.deleteRecursively()
            }
        }.also { result ->
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        }
    }

    private fun fetchLatest(url: String): OtaImage {
        val request = Request.Builder().url(url).build()
        val body = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("OTA manifest HTTP ${response.code}")
            response.body.string()
        }
        return OtaManifest.parse(body)
    }

    private fun haveBytes(finalZip: File, expected: Long): Long {
        val part = File(finalZip.parentFile, finalZip.name + ".part")
        val have = if (finalZip.isFile) finalZip.length() else if (part.isFile) part.length() else 0L
        return if (expected > 0) have.coerceAtMost(expected) else have
    }

    companion object {
        const val SYSTEM_OTA_URL = "https://ota.waydro.id/system/lineage/waydroid_arm64_only/VANILLA.json"
        const val VENDOR_OTA_URL = "https://ota.waydro.id/vendor/waydroid_arm64_only/MAINLINE.json"

        private const val LABEL_SYSTEM = "system image"
        private const val LABEL_VENDOR = "vendor image"
        private const val MB = 1024L * 1024L

        /** Part of the bar used by the two downloads; the rest is for unpacking and installing. */
        const val DOWNLOAD_SHARE = 0.88f

        /** Progress of the download stage across the full bar, from the bytes of both images. */
        fun downloadFraction(systemDone: Long, vendorDone: Long, totalBoth: Long): Float {
            if (totalBoth <= 0) return 0f
            val done = (systemDone.coerceAtLeast(0L) + vendorDone.coerceAtLeast(0L)).coerceAtMost(totalBoth)
            return DOWNLOAD_SHARE * done.toFloat() / totalBoth.toFloat()
        }
    }
}
