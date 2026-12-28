package com.zeal.app.domain

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

enum class DownloadState { DOWNLOADING, RETRYING }

data class DownloadProgress(
    val state: DownloadState,
    val bytesDone: Long,
    val totalBytes: Long,
    val retry: Int = 0,
    val maxRetries: Int = 0,
    val note: String = "",
)

/**
 * Resumable download for the Waydroid images.
 *
 * Writes to `<dest>.part` and resumes with `Range: bytes=<done>-`. A 206 answer must match the stored
 * ETag or Last-Modified and the total size; if not, the file starts again from zero. Failed, cut or stalled
 * attempts retry from the current byte count, and the next mirror URL is used after two failures on one mirror.
 */
class ResumableDownloader(
    private val client: OkHttpClient,
    private val maxRetries: Int = 5,
    private val stallTimeoutMs: Long = 30_000L,
    private val watchIntervalMs: Long = 250L,
    private val baseBackoffMs: Long = 1_000L,
    private val maxBackoffMs: Long = 8_000L,
    private val progressIntervalMs: Long = 200L,
) {
    private data class StoredMeta(val etag: String?, val lastModified: String?, val total: Long)

    private sealed interface Attempt {
        data class Done(val bytes: Long) : Attempt
        data class Restart(val reason: String) : Attempt
        data class Failed(val reason: String) : Attempt
    }

    suspend fun download(
        label: String,
        urls: List<String>,
        dest: File,
        sha256: String,
        expectedSize: Long = 0L,
        onProgress: (DownloadProgress) -> Unit = {},
    ): File {
        val candidates = urls.filter { it.isNotBlank() }.distinct()
        require(candidates.isNotEmpty()) { "No download URL for $label" }
        dest.parentFile?.mkdirs()
        val part = File(dest.parentFile, dest.name + ".part")
        val metaFile = File(dest.parentFile, dest.name + ".part.meta")
        val expected = expectedSize.takeIf { it > 0 } ?: 0L

        if (dest.isFile) {
            if (expected > 0 && dest.length() == expected && sha256Of(dest).equals(sha256, ignoreCase = true)) {
                onProgress(DownloadProgress(DownloadState.DOWNLOADING, dest.length(), expected))
                return dest
            }
            dest.delete()
        }

        val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "zeal-download-watchdog").apply { isDaemon = true }
        }
        var mirror = 0
        var mirrorFailures = 0
        var retries = 0
        var lastError = "unknown error"
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (part.isFile && expected > 0 && part.length() > expected) {
                    part.delete()
                    metaFile.delete()
                }
                when (val attempt = runAttempt(label, candidates[mirror], part, metaFile, expected, scheduler, onProgress)) {
                    is Attempt.Done -> {
                        if (sha256Of(part).equals(sha256, ignoreCase = true)) {
                            dest.delete()
                            if (!part.renameTo(dest)) error("Download of $label finished but could not be moved to ${dest.name}")
                            metaFile.delete()
                            val size = dest.length()
                            onProgress(DownloadProgress(DownloadState.DOWNLOADING, size, maxOf(size, expected)))
                            return dest
                        }
                        part.delete()
                        metaFile.delete()
                        lastError = "checksum mismatch"
                    }
                    is Attempt.Restart -> {
                        part.delete()
                        metaFile.delete()
                        lastError = attempt.reason
                    }
                    is Attempt.Failed -> lastError = attempt.reason
                }
                mirrorFailures++
                if (mirrorFailures >= 2 && candidates.size > 1) {
                    mirror = (mirror + 1) % candidates.size
                    mirrorFailures = 0
                }
                if (retries >= maxRetries) {
                    error("Download of $label failed after ${retries + 1} attempts: $lastError")
                }
                retries++
                val kept = if (part.isFile) part.length() else 0L
                onProgress(
                    DownloadProgress(
                        state = DownloadState.RETRYING,
                        bytesDone = if (expected > 0) kept.coerceAtMost(expected) else kept,
                        totalBytes = expected,
                        retry = retries,
                        maxRetries = maxRetries,
                        note = lastError,
                    ),
                )
                delay(backoffMs(retries))
            }
        } finally {
            scheduler.shutdownNow()
        }
    }

    private fun backoffMs(retry: Int): Long {
        if (baseBackoffMs <= 0L) return 0L
        val factor = 1L shl (retry - 1).coerceIn(0, 10)
        val wait = if (baseBackoffMs > Long.MAX_VALUE / factor) Long.MAX_VALUE else baseBackoffMs * factor
        return wait.coerceAtMost(maxBackoffMs)
    }

    private suspend fun runAttempt(
        label: String,
        url: String,
        part: File,
        metaFile: File,
        expected: Long,
        scheduler: ScheduledExecutorService,
        onProgress: (DownloadProgress) -> Unit,
    ): Attempt {
        val existing = if (part.isFile) part.length() else 0L
        val stored = if (existing > 0) readMeta(metaFile) else null
        val builder = Request.Builder().url(url).header("User-Agent", "Zeal")
        if (existing > 0) {
            if (stored == null) {
                part.delete()
                return Attempt.Restart("no resume record for the partial file")
            }
            builder.header("Range", "bytes=$existing-")
        }
        val call = client.newCall(builder.build())
        val lastProgress = AtomicLong(System.nanoTime())
        val stalled = AtomicBoolean(false)
        val stallNanos = TimeUnit.MILLISECONDS.toNanos(stallTimeoutMs)
        val watchdog = scheduler.scheduleAtFixedRate({
            if (System.nanoTime() - lastProgress.get() >= stallNanos) {
                stalled.set(true)
                call.cancel()
            }
        }, watchIntervalMs, watchIntervalMs, TimeUnit.MILLISECONDS)
        val context = currentCoroutineContext()
        val cancelHook = context[Job]?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
        var lastReport = 0L
        try {
            call.execute().use { response ->
                val code = response.code
                val range = when {
                    existing > 0 && code == 206 -> {
                        val meta = stored ?: return Attempt.Restart("no resume record for the partial file")
                        val parsed = parseContentRange(response.header("Content-Range"))
                            ?: return Attempt.Restart("server sent a 206 answer without a byte range")
                        if (parsed.first != existing) return Attempt.Restart("server sent an unexpected byte range")
                        if (parsed.second > 0 && meta.total > 0 && parsed.second != meta.total) {
                            return Attempt.Restart("file size changed on the server")
                        }
                        if (!validatorMatches(meta, response)) return Attempt.Restart("file changed on the server")
                        val total = if (parsed.second > 0) parsed.second else meta.total
                        Pair(existing, if (total > 0) total else expected)
                    }
                    existing > 0 && code == 200 -> {
                        // The server ignored the Range request: write the full body again from zero
                        part.delete()
                        metaFile.delete()
                        val len = response.body.contentLength()
                        if (expected > 0 && len > 0 && len != expected) return Attempt.Failed("server sent $len bytes instead of $expected")
                        val total = if (len > 0) len else expected
                        writeMeta(metaFile, response.header("ETag"), response.header("Last-Modified"), total)
                        Pair(0L, total)
                    }
                    existing > 0 && code == 416 -> {
                        part.delete()
                        metaFile.delete()
                        return Attempt.Restart("server rejected the resume range")
                    }
                    existing == 0L && code == 200 -> {
                        val len = response.body.contentLength()
                        if (expected > 0 && len > 0 && len != expected) return Attempt.Failed("server sent $len bytes instead of $expected")
                        val total = if (len > 0) len else expected
                        writeMeta(metaFile, response.header("ETag"), response.header("Last-Modified"), total)
                        Pair(0L, total)
                    }
                    else -> return Attempt.Failed("HTTP $code")
                }
                val startAt = range.first
                val total = range.second
                var done = startAt
                response.body.byteStream().use { input ->
                    FileOutputStream(part, startAt > 0).use { output ->
                        val buf = ByteArray(BUFFER_SIZE)
                        while (true) {
                            context.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            lastProgress.set(System.nanoTime())
                            val now = System.nanoTime()
                            if (now - lastReport >= TimeUnit.MILLISECONDS.toNanos(progressIntervalMs) || (total > 0 && done >= total)) {
                                lastReport = now
                                onProgress(DownloadProgress(DownloadState.DOWNLOADING, done, if (total > 0) total else done))
                            }
                        }
                    }
                }
                val have = if (part.isFile) part.length() else 0L
                if (total > 0 && have < total) return Attempt.Failed("connection closed at $have of $total bytes")
                if (total > 0 && have > total) {
                    part.delete()
                    metaFile.delete()
                    return Attempt.Failed("server sent $have bytes, expected $total")
                }
                onProgress(DownloadProgress(DownloadState.DOWNLOADING, have, if (total > 0) total else have))
                return Attempt.Done(have)
            }
        } catch (e: IOException) {
            // A cancelled coroutine throws CancellationException here, which is not an IOException
            context.ensureActive()
            val message = e.message?.takeIf { it.isNotBlank() } ?: "connection failed"
            val why = when {
                stalled.get() -> "no new data for ${formatStall()}"
                e is java.io.EOFException || message.contains("unexpected end of stream", ignoreCase = true) -> "connection closed early"
                else -> message
            }
            return Attempt.Failed(why)
        } finally {
            watchdog.cancel(false)
            cancelHook?.dispose()
        }
    }

    private fun formatStall(): String =
        if (stallTimeoutMs >= 1000L) "${stallTimeoutMs / 1000L} s" else "$stallTimeoutMs ms"

    private fun parseContentRange(header: String?): Pair<Long, Long>? {
        if (header == null) return null
        val value = header.trim().removePrefix("bytes").trim()
        val slash = value.indexOf('/')
        if (slash <= 0) return null
        val span = value.substring(0, slash)
        val total = value.substring(slash + 1).trim().toLongOrNull() ?: 0L
        val dash = span.indexOf('-')
        if (dash <= 0) return null
        val start = span.substring(0, dash).trim().toLongOrNull() ?: return null
        return Pair(start, total)
    }

    // ETag wins when both sides have one; Last-Modified is the fallback
    private fun validatorMatches(stored: StoredMeta, response: Response): Boolean {
        val etag = response.header("ETag")
        val lastModified = response.header("Last-Modified")
        if (stored.etag != null && etag != null) return stored.etag == etag
        if (stored.lastModified != null && lastModified != null) return stored.lastModified == lastModified
        return false
    }

    private fun writeMeta(file: File, etag: String?, lastModified: String?, total: Long) {
        val text = buildString {
            append("etag=").append(etag.orEmpty().replace('\n', ' ')).append('\n')
            append("lastModified=").append(lastModified.orEmpty().replace('\n', ' ')).append('\n')
            append("total=").append(total).append('\n')
        }
        file.writeText(text)
    }

    private fun readMeta(file: File): StoredMeta? {
        if (!file.isFile) return null
        val map = file.readLines().filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val total = map["total"]?.toLongOrNull() ?: 0L
        return StoredMeta(
            etag = map["etag"]?.takeIf { it.isNotEmpty() },
            lastModified = map["lastModified"]?.takeIf { it.isNotEmpty() },
            total = total,
        )
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(BUFFER_SIZE).use { input ->
            val buf = ByteArray(BUFFER_SIZE)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
    }
}
