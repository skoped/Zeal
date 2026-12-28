package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResumableDownloaderRetryTest {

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

    private fun fail500(socket: java.net.Socket) {
        FakeResponses.writeHead(socket.getOutputStream(), 500, "Content-Length" to "0")
        runCatching { socket.close() }
    }

    @Test
    fun `moves to the next mirror after two HTTP failures`() = runBlocking {
        val bytes = data(64 * 1024)
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        FakeHttpServer().use { server ->
            server.handler = { request, socket ->
                when (request.path) {
                    "/a" -> fail500(socket)
                    else -> FakeResponses.serveFile(request, socket, bytes, etag, lastModified)
                }
            }
            val downloader = ResumableDownloader(client, baseBackoffMs = 1, progressIntervalMs = 1)
            downloader.download("system image", listOf(server.url("/a"), server.url("/b")), dest, sha256(bytes), bytes.size.toLong())
            assertThat(dest.readBytes()).isEqualTo(bytes)
            assertThat(server.requests.map { it.path }).containsExactly("/a", "/a", "/b").inOrder()
            assertThat(server.requests[1].range).isNull()
        }
    }

    @Test
    fun `moves to the next mirror after two stalls and resumes on it`() = runBlocking {
        val bytes = data(64 * 1024)
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        val events = mutableListOf<DownloadProgress>()
        FakeHttpServer().use { server ->
            server.handler = { request, socket ->
                when (request.path) {
                    "/a" -> FakeResponses.stallAfter(request, socket, bytes, etag, lastModified, send = 1024, holdMs = 1200)
                    else -> FakeResponses.serveFile(request, socket, bytes, etag, lastModified)
                }
            }
            val downloader = ResumableDownloader(
                client,
                stallTimeoutMs = 250,
                watchIntervalMs = 40,
                baseBackoffMs = 1,
                progressIntervalMs = 1,
            )
            downloader.download(
                label = "system image",
                urls = listOf(server.url("/a"), server.url("/b")),
                dest = dest,
                sha256 = sha256(bytes),
                expectedSize = bytes.size.toLong(),
                onProgress = { events.add(it) },
            )
            assertThat(dest.readBytes()).isEqualTo(bytes)
            val paths = server.requests.map { it.path }
            assertThat(paths.subList(0, 2)).containsExactly("/a", "/a").inOrder()
            assertThat(paths.last()).isEqualTo("/b")
            assertThat(server.requests[2].path).isEqualTo("/b")
            assertThat(server.requests[2].range).isNotNull()
            assertThat(events.filter { it.state == DownloadState.RETRYING }).hasSize(2)
            assertThat(events.last { it.state == DownloadState.RETRYING }.note).contains("no new data")
            assertThat(events.last().state).isEqualTo(DownloadState.DOWNLOADING)
            assertThat(events.last().bytesDone).isEqualTo(bytes.size.toLong())
        }
    }

    @Test
    fun `cancel stops the request and keeps the part file for a later resume`() = runBlocking {
        val bytes = data(256 * 1024)
        val half = 128 * 1024
        val dir = tmp.newFolder()
        val dest = File(dir, "system.zip")
        val part = File(dir, "system.zip.part")
        val sent = CountDownLatch(1)
        FakeHttpServer().use { server ->
            server.handler = { request, socket ->
                if (request.range == null) {
                    FakeResponses.writeHead(
                        socket.getOutputStream(),
                        200,
                        "Content-Length" to bytes.size.toString(),
                        "ETag" to etag,
                        "Last-Modified" to lastModified,
                    )
                    socket.getOutputStream().write(bytes, 0, half)
                    socket.getOutputStream().flush()
                    sent.countDown()
                    Thread.sleep(1200)
                    runCatching { socket.close() }
                } else {
                    FakeResponses.serveFile(request, socket, bytes, etag, lastModified)
                }
            }
            val downloader = ResumableDownloader(client, baseBackoffMs = 1, progressIntervalMs = 1)
            val job = launch(Dispatchers.IO) {
                downloader.download("system image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            }
            assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue()
            val deadline = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < deadline && part.length() < half.toLong()) Thread.sleep(10)
            assertThat(part.length()).isEqualTo(half.toLong())
            job.cancelAndJoin()

            assertThat(dest.exists()).isFalse()
            assertThat(part.isFile).isTrue()
            assertThat(part.length()).isEqualTo(half.toLong())
            assertThat(File(dir, "system.zip.part.meta").isFile).isTrue()

            downloader.download("system image", listOf(server.url()), dest, sha256(bytes), bytes.size.toLong())
            assertThat(dest.readBytes()).isEqualTo(bytes)
            assertThat(server.requests.last().range).isEqualTo("bytes=$half-")
            assertThat(part.exists()).isFalse()
        }
    }
}
