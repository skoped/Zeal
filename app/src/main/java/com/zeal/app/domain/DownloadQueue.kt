package com.zeal.app.domain

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class DownloadJobState { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED }

@Serializable
data class DownloadItem(
    val id: String,
    val title: String,
    val kind: String,
    val urls: List<String>,
    val destPath: String,
    val sha256: String = "",
    val expectedSize: Long = 0L,
    val state: DownloadJobState = DownloadJobState.QUEUED,
    val bytesDone: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val error: String = "",
    val createdAt: Long = 0L,
) {
    val partPath: String get() = File(File(destPath).parentFile, File(destPath).name + ".part").path
}

object DownloadPersistence {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun encode(items: List<DownloadItem>): String = json.encodeToString(items)

    fun decode(text: String): List<DownloadItem> =
        runCatching { json.decodeFromString<List<DownloadItem>>(text) }.getOrDefault(emptyList())
}

// One active download at a time; the rest wait in order. Pause keeps the partial file,
// and restore() turns a download that was active when the app closed into PAUSED so it
// can resume later from the bytes already on disk.
class DownloadQueue {
    private val items = ArrayList<DownloadItem>()

    fun restore(saved: List<DownloadItem>, partBytes: (DownloadItem) -> Long) {
        items.clear()
        for (item in saved) {
            val kept = if (item.state == DownloadJobState.DONE) item.bytesDone else partBytes(item).coerceAtLeast(0L)
            val total = if (item.expectedSize > 0) item.expectedSize else if (item.totalBytes > 0) item.totalBytes else kept
            val state = when (item.state) {
                DownloadJobState.DOWNLOADING -> DownloadJobState.PAUSED
                else -> item.state
            }
            items.add(item.copy(state = state, bytesDone = kept, totalBytes = total, speedBytesPerSec = 0L))
        }
    }

    fun add(item: DownloadItem) {
        if (items.none { it.id == item.id }) items.add(item)
    }

    fun find(id: String): DownloadItem? = items.find { it.id == id }

    fun items(): List<DownloadItem> = items.toList()

    fun hasQueued(): Boolean = items.any { it.state == DownloadJobState.QUEUED }

    fun takeNext(): DownloadItem? {
        val index = items.indexOfFirst { it.state == DownloadJobState.QUEUED }
        if (index < 0) return null
        val next = items[index].copy(state = DownloadJobState.DOWNLOADING, speedBytesPerSec = 0L, error = "")
        items[index] = next
        return next
    }

    fun update(id: String, bytesDone: Long, totalBytes: Long, speedBytesPerSec: Long) {
        replace(id) {
            it.copy(
                state = DownloadJobState.DOWNLOADING,
                bytesDone = bytesDone.coerceAtLeast(0L),
                totalBytes = totalBytes.coerceAtLeast(0L),
                speedBytesPerSec = speedBytesPerSec.coerceAtLeast(0L),
            )
        }
    }

    fun complete(id: String, bytes: Long) {
        replace(id) { it.copy(state = DownloadJobState.DONE, bytesDone = bytes, totalBytes = maxOf(bytes, it.totalBytes, it.expectedSize), speedBytesPerSec = 0L, error = "") }
    }

    fun fail(id: String, reason: String) {
        replace(id) { it.copy(state = DownloadJobState.FAILED, speedBytesPerSec = 0L, error = reason.ifBlank { "Download failed" }) }
    }

    fun pause(id: String) {
        replace(id) {
            if (it.state == DownloadJobState.DOWNLOADING || it.state == DownloadJobState.QUEUED) {
                it.copy(state = DownloadJobState.PAUSED, speedBytesPerSec = 0L)
            } else {
                it
            }
        }
    }

    // Paused or failed items can run again; the partial file is kept and reused.
    fun resume(id: String) {
        replace(id) {
            if (it.state == DownloadJobState.PAUSED || it.state == DownloadJobState.FAILED) {
                it.copy(state = DownloadJobState.QUEUED, speedBytesPerSec = 0L, error = "")
            } else {
                it
            }
        }
    }

    // A finished item whose file is gone starts from zero again.
    fun redownload(id: String) {
        replace(id) { it.copy(state = DownloadJobState.QUEUED, bytesDone = 0L, totalBytes = it.expectedSize, speedBytesPerSec = 0L, error = "") }
    }

    fun remove(id: String) {
        items.removeAll { it.id == id }
    }

    private fun replace(id: String, change: (DownloadItem) -> DownloadItem) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) items[index] = change(items[index])
    }
}
