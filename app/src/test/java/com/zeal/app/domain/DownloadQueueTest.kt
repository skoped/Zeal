package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadQueueTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun item(id: String, expected: Long = 1000L) = DownloadItem(
        id = id,
        title = "File $id",
        kind = "ROM",
        urls = listOf("https://example.test/$id"),
        destPath = File(tmp.root, "$id.bin").absolutePath,
        sha256 = "abc",
        expectedSize = expected,
    )

    @Test
    fun `one download runs at a time and the next one waits in order`() {
        val q = DownloadQueue()
        q.add(item("a"))
        q.add(item("b"))
        q.add(item("c"))
        assertThat(q.takeNext()?.id).isEqualTo("a")
        // While a is active, the next queued item is never handed out
        assertThat(q.find("a")?.state).isEqualTo(DownloadJobState.DOWNLOADING)
        q.complete("a", 1000L)
        assertThat(q.find("a")?.state).isEqualTo(DownloadJobState.DONE)
        assertThat(q.takeNext()?.id).isEqualTo("b")
        q.fail("b", "HTTP 404")
        assertThat(q.find("b")?.state).isEqualTo(DownloadJobState.FAILED)
        assertThat(q.find("b")?.error).isEqualTo("HTTP 404")
        assertThat(q.takeNext()?.id).isEqualTo("c")
        q.pause("c")
        assertThat(q.find("c")?.state).isEqualTo(DownloadJobState.PAUSED)
        assertThat(q.takeNext()).isNull()
        q.resume("c")
        assertThat(q.find("c")?.state).isEqualTo(DownloadJobState.QUEUED)
        assertThat(q.takeNext()?.id).isEqualTo("c")
    }

    @Test
    fun `pause keeps bytes and progress updates are recorded`() {
        val q = DownloadQueue()
        q.add(item("a"))
        q.takeNext()
        q.update("a", 400L, 1000L, 250_000L)
        assertThat(q.find("a")?.bytesDone).isEqualTo(400L)
        assertThat(q.find("a")?.speedBytesPerSec).isEqualTo(250_000L)
        q.pause("a")
        val paused = q.find("a")
        assertThat(paused?.state).isEqualTo(DownloadJobState.PAUSED)
        assertThat(paused?.bytesDone).isEqualTo(400L)
        assertThat(paused?.speedBytesPerSec).isEqualTo(0L)
    }

    @Test
    fun `resume after app restart keeps the partial file and turns an active download into paused`() {
        val q = DownloadQueue()
        q.add(item("a", expected = 1000L))
        q.add(item("b", expected = 2000L))
        q.add(item("c", expected = 500L))
        q.takeNext()
        q.update("a", 600L, 1000L, 12345L)
        q.takeNext()
        q.update("b", 300L, 2000L, 999L)
        q.complete("c", 500L)
        // What the manager writes to downloads.json before the app closes
        val saved = DownloadPersistence.encode(q.items())
        val decoded = DownloadPersistence.decode(saved)
        assertThat(decoded).hasSize(3)
        assertThat(decoded.first { it.id == "a" }.state).isEqualTo(DownloadJobState.DOWNLOADING)

        // After restart: partial files are on disk; the download that was running is paused
        val parts = mapOf("a" to 600L, "b" to 300L, "c" to 0L)
        val restarted = DownloadQueue()
        restarted.restore(decoded) { item -> parts[item.id] ?: 0L }
        val a = restarted.find("a")
        assertThat(a?.state).isEqualTo(DownloadJobState.PAUSED)
        assertThat(a?.bytesDone).isEqualTo(600L)
        assertThat(a?.totalBytes).isEqualTo(1000L)
        assertThat(a?.speedBytesPerSec).isEqualTo(0L)
        val b = restarted.find("b")
        assertThat(b?.state).isEqualTo(DownloadJobState.PAUSED)
        assertThat(b?.bytesDone).isEqualTo(300L)
        assertThat(restarted.find("c")?.state).isEqualTo(DownloadJobState.DONE)
        // Nothing starts by itself; pause -> resume queues the item again with its bytes kept
        assertThat(restarted.takeNext()).isNull()
        restarted.resume("a")
        val next = restarted.takeNext()
        assertThat(next?.id).isEqualTo("a")
        assertThat(next?.bytesDone).isEqualTo(600L)
    }

    @Test
    fun `failed download can be retried and a done download can run again`() {
        val q = DownloadQueue()
        q.add(item("a", expected = 100L))
        q.takeNext()
        q.update("a", 50L, 100L, 1L)
        q.fail("a", "connection reset")
        q.resume("a")
        assertThat(q.find("a")?.state).isEqualTo(DownloadJobState.QUEUED)
        assertThat(q.find("a")?.bytesDone).isEqualTo(50L)
        assertThat(q.find("a")?.error).isEqualTo("")
        q.takeNext()
        q.complete("a", 100L)
        q.redownload("a")
        assertThat(q.find("a")?.state).isEqualTo(DownloadJobState.QUEUED)
        assertThat(q.find("a")?.bytesDone).isEqualTo(0L)
        q.remove("a")
        assertThat(q.find("a")).isNull()
    }
}
