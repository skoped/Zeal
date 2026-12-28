package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResumableDownloaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val etag = "\"v1\""
    private val lastModified = "Mon, 28 Dec 2026 10:00:00 GMT"
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private fun data(size: Int) = ByteArray(size) { ((it * 31 + 7) % 251).toByte() }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun downloader() = ResumableDownloader(client, baseBackoffMs = 1, progressIntervalMs = 1)

    @Test
    fun `resumes with a Range request after the connection is cut at half`() = runBlocking {
        val bytes = data(256 * 1024)
        val half = 128 * 1024
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        val events = Collections.synchronizedList(mutableListOf<DownloadProgress>())
        FakeHttpServer().use { server ->
            server.handler = { request, socket ->
                val cut = if (request.range == null) half else null
                FakeResponses.serveFile(request, socket, bytes, etag, lastModified, cutAt = cut)
            }
            val result = ResumableDownloader(client, baseBackoffMs = 1, progressIntervalMs = 1).download(
                label = "system image",
                urls = listOf(server.url()),
                dest = dest,
                sha256 = sha256(bytes),
                expectedSize = bytes.size.toLong(),
                onProgress = { events.add(it) },
            )
            assertThat(result).isEqualTo(dest)
            assertThat(dest.readBytes()).isEqualTo(bytes)
            assertThat(server.requests).hasSize(2)
            assertThat(server.requests[0].range).isNull()
            assertThat(server.requests[1].range).isEqualTo("bytes=$half-")
            assertThat(File(dir, "system.zip.part").exists()).isFalse()
            assertThat(File(dir, "system.zip.part.meta").exists()).isFalse()
            val retry = events.first { it.state == DownloadState.RETRYING }
            assertThat(retry.bytesDone).isEqualTo(half.toLong())
            assertThat(retry.note).contains("connection closed")
            assertThat(retry.retry).isEqualTo(1)
            assertThat(retry.maxRetries).isEqualTo(5)
            assertThat(events.last().state).isEqualTo(DownloadState.DOWNLOADING)
            assertThat(events.last().bytesDone).isEqualTo(bytes.size.toLong())
        }
    }

    @Test
    fun `starts again from zero when the ETag changed between attempts`() = runBlocking {
        val bytes = data(128 * 1024)
        val half = 64 * 1024
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        val calls = AtomicInteger(0)
        FakeHttpServer().use { server ->
            server.handler = { request, socket ->
                if (request.range == null) {
                    val version = if (calls.incrementAndGet() == 1) "\"v1\"" else "\"v2\""
                    val cut = if (version == "\"v1\"") half else null
                    FakeResponses.serveFile(request, socket, bytes, version, lastModified, cutAt = cut)
                } else {
                    // The server changed the file: ETag no longer matches the stored one
                    FakeResponses.serveFile(request, socket, bytes, "\"v2\"", lastModified)
                }
            }
            downloader().download("system image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            assertThat(dest.readBytes()).isEqualTo(bytes)
            assertThat(server.requests).hasSize(3)
            assertThat(server.requests[1].range).isEqualTo("bytes=$half-")
            assertThat(server.requests[2].range).isNull()
        }
    }

    @Test
    fun `a server that ignores Range rewrites the file from zero`() = runBlocking {
        val bytes = data(128 * 1024)
        val half = 64 * 1024
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        FakeHttpServer().use { server ->
            server.handler = { request, socket ->
                if (request.range == null) {
                    FakeResponses.serveFile(request, socket, bytes, etag, lastModified, cutAt = half)
                } else {
                    // 200 with the full body, no 206
                    FakeResponses.serveFile(request, socket, bytes, etag, lastModified, cutAt = null)
                }
            }
            downloader().download("system image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            assertThat(dest.readBytes()).isEqualTo(bytes)
            assertThat(server.requests).hasSize(2)
            assertThat(server.requests[1].range).isEqualTo("bytes=$half-")
        }
    }

    @Test
    fun `a complete file with the right sha256 is skipped, a bad one is downloaded again`() = runBlocking {
        val bytes = data(32 * 1024)
        val dir = tmp.newFolder()
        val dest = File(dir, "vendor.zip")
        dest.writeBytes(bytes)
        FakeHttpServer().use { server ->
            server.handler = { request, socket -> FakeResponses.serveFile(request, socket, bytes, etag, lastModified) }
            downloader().download("vendor image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            assertThat(server.requests).isEmpty()
            assertThat(dest.readBytes()).isEqualTo(bytes)

            dest.writeBytes(ByteArray(bytes.size) { 1 })
            downloader().download("vendor image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            assertThat(server.requests).hasSize(1)
            assertThat(dest.readBytes()).isEqualTo(bytes)
        }
    }

    @Test
    fun `gives up with a clear message when the checksum never matches`() = runBlocking {
        val bytes = data(16 * 1024)
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        FakeHttpServer().use { server ->
            server.handler = { request, socket -> FakeResponses.serveFile(request, socket, bytes, etag, lastModified) }
            val error = runCatching {
                downloader().download("system image", listOf(server.url()), dest, "00".repeat(32), bytes.size.toLong())
            }.exceptionOrNull()
            assertThat(error).isNotNull()
            assertThat(error!!.message).contains("after 6 attempts")
            assertThat(error.message).contains("checksum mismatch")
            assertThat(server.requests).hasSize(6)
            assertThat(dest.exists()).isFalse()
            assertThat(File(dir, "system.zip.part").exists()).isFalse()
        }
    }

    @Test
    fun `stops a trickling download when no new bytes arrive`() = runBlocking {
        val bytes = data(64 * 1024)
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        FakeHttpServer().use { server ->
            // Every attempt sends 1000 bytes and then sends nothing more
            server.handler = { request, socket ->
                FakeResponses.stallAfter(request, socket, bytes, etag, lastModified, send = 1000, holdMs = 1500)
            }
            val downloader = ResumableDownloader(
                client,
                stallTimeoutMs = 200,
                watchIntervalMs = 40,
                baseBackoffMs = 1,
                progressIntervalMs = 1,
            )
            val error = runCatching {
                downloader.download("system image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            }.exceptionOrNull()
            assertThat(error).isNotNull()
            assertThat(error!!.message).contains("after 6 attempts")
            assertThat(error.message).contains("no new data")
            assertThat(server.requests).hasSize(6)
            // A request after the first one resumes from the bytes already on disk
            assertThat(server.requests[1].range).isNotNull()
            assertThat(File(dir, "system.zip.part").isFile).isTrue()
        }
    }
}
