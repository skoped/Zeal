package com.zeal.app.data.repository

import android.content.Context
import com.zeal.app.domain.DownloadItem
import com.zeal.app.domain.DownloadJobState
import com.zeal.app.domain.DownloadPersistence
import com.zeal.app.domain.DownloadProgress
import com.zeal.app.domain.DownloadQueue
import com.zeal.app.domain.DownloadState
import com.zeal.app.domain.ResumableDownloader
import com.zeal.app.domain.ResourceChecks
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

// One place for every download: ROMs, catalog system and vendor images.
// One download runs at a time, the rest wait. Each item is saved to downloads.json,
// and partial files stay in place, so pause/resume works after the app restarts.
// The actual transfer is done by ResumableDownloader (Range resume, ETag/Last-Modified,
// retries with backoff, stall watchdog, mirror list).
@Singleton
class DownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: OkHttpClient,
) {
    private val dir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val stateFile = File(dir, "downloads.json")
    private val queue = DownloadQueue()
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()
    private var worker: Job? = null
    private var activeItemJob: Job? = null

    init {
        val saved = runCatching { DownloadPersistence.decode(stateFile.readText()) }.getOrDefault(emptyList())
        synchronized(lock) {
            queue.restore(saved) { item ->
                val part = File(item.partPath)
                if (part.isFile) part.length() else 0L
            }
            // A finished item whose file is gone has to run again
            for (item in queue.items()) {
                if (item.state == DownloadJobState.DONE && !File(item.destPath).isFile) queue.redownload(item.id)
            }
            publishLocked()
        }
        pump()
    }

    fun freeBytes(): Long = dir.usableSpace

    // Adds a download or resumes an existing one. Returns the item id.
    fun enqueue(
        id: String = UUID.randomUUID().toString(),
        title: String,
        kind: String,
        urls: List<String>,
        dest: File,
        sha256: String,
        expectedSize: Long,
    ): String {
        synchronized(lock) {
            val existing = queue.find(id)
            when {
                existing == null -> queue.add(
                    DownloadItem(
                        id = id,
                        title = title,
                        kind = kind,
                        urls = urls,
                        destPath = dest.absolutePath,
                        sha256 = sha256,
                        expectedSize = expectedSize,
                        totalBytes = expectedSize,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                existing.state == DownloadJobState.DONE && File(existing.destPath).isFile -> return id
                existing.state == DownloadJobState.DONE -> queue.redownload(id)
                existing.state == DownloadJobState.FAILED || existing.state == DownloadJobState.PAUSED -> queue.resume(id)
                else -> return id
            }
            publishLocked()
        }
        pump()
        return id
    }

    // Waits for a download to finish (DONE or FAILED). Caller cancellation does not stop the download.
    suspend fun await(id: String): Result<File> {
        val item = items.first { list ->
            val now = list.find { it.id == id }
            now == null || now.state == DownloadJobState.DONE || now.state == DownloadJobState.FAILED
        }.find { it.id == id } ?: return Result.failure(IOException("The download was removed."))
        return when (item.state) {
            DownloadJobState.DONE -> Result.success(File(item.destPath))
            else -> Result.failure(IOException(item.error.ifBlank { "Download of ${item.title} failed" }))
        }
    }

    fun pause(id: String) {
        val active: Boolean
        synchronized(lock) {
            active = queue.find(id)?.state == DownloadJobState.DOWNLOADING
            queue.pause(id)
            publishLocked()
        }
        if (active) activeItemJob?.cancel()
    }

    fun resume(id: String) {
        synchronized(lock) {
            queue.resume(id)
            publishLocked()
        }
        pump()
    }

    fun retry(id: String) = resume(id)

    fun remove(id: String) {
        synchronized(lock) {
            val item = queue.find(id)
            if (item != null) {
                File(item.partPath).delete()
                File(item.partPath + ".meta").delete()
            }
            queue.remove(id)
            publishLocked()
        }
    }

    private fun pump() {
        synchronized(lock) {
            if (worker?.isActive == true) return
            worker = scope.launch {
                try {
                    while (true) {
                        val next = synchronized(lock) { queue.takeNext() } ?: break
                        publishLocked()
                        runItem(next)
                    }
                } finally {
                    synchronized(lock) { worker = null }
                }
                // A new item may have arrived while the loop was ending
                val more = synchronized(lock) { queue.hasQueued() }
                if (more) pump()
            }
        }
    }

    private suspend fun runItem(item: DownloadItem) {
        val dest = File(item.destPath)
        val parent = dest.parentFile ?: dir
        parent.mkdirs()
        val part = File(item.partPath)
        val already = if (part.isFile) part.length() else 0L
        ResourceChecks.downloadSpaceRefusal(parent.usableSpace, item.expectedSize, already)?.let { refusal ->
            synchronized(lock) {
                queue.fail(item.id, refusal)
                publishLocked()
            }
            return
        }
        val downloader = ResumableDownloader(httpClient)
        var lastBytes = already
        var lastTime = System.currentTimeMillis()
        val call = scope.launch {
            try {
                downloader.download(
                    label = item.title,
                    urls = item.urls,
                    dest = dest,
                    sha256 = item.sha256,
                    expectedSize = item.expectedSize,
                    onProgress = { progress: DownloadProgress ->
                        val now = System.currentTimeMillis()
                        val dt = now - lastTime
                        val speed = if (dt >= 200 && progress.bytesDone >= lastBytes) {
                            (progress.bytesDone - lastBytes) * 1000L / dt
                        } else {
                            synchronized(lock) { queue.find(item.id)?.speedBytesPerSec ?: 0L }
                        }
                        if (dt >= 200) {
                            lastTime = now
                            lastBytes = progress.bytesDone
                        }
                        val total = maxOf(progress.totalBytes, item.expectedSize)
                        synchronized(lock) {
                            queue.update(item.id, progress.bytesDone, total, speed)
                            publishLocked()
                        }
                    },
                )
                synchronized(lock) {
                    queue.complete(item.id, dest.length())
                    publishLocked()
                }
            } catch (e: CancellationException) {
                // Paused: keep the partial file and the PAUSED state
                synchronized(lock) {
                    if (queue.find(item.id)?.state == DownloadJobState.DOWNLOADING) queue.pause(item.id)
                    publishLocked()
                }
            } catch (e: Exception) {
                synchronized(lock) {
                    queue.fail(item.id, plainError(e))
                    publishLocked()
                }
            }
        }
        activeItemJob = call
        call.join()
        activeItemJob = null
    }

    private fun plainError(e: Exception): String {
        val text = e.message?.trim().orEmpty()
        return text.ifBlank { "Download of this file failed." }
    }

    private fun publishLocked() {
        _items.value = queue.items()
        runCatching { stateFile.writeText(DownloadPersistence.encode(_items.value)) }
    }
}
