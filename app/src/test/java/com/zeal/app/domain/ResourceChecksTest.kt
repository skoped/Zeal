package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ResourceChecksTest {

    @Test
    fun `memory check refuses when free RAM is short and passes when there is room`() {
        assertThat(ResourceChecks.memoryRefusal(2000, 1024)).isNull()
        val refused = ResourceChecks.memoryRefusal(1000, 1024)
        assertThat(refused).isNotNull()
        assertThat(refused!!).contains("Not enough free memory")
        assertThat(refused!!).contains("1024 MB")
        assertThat(refused!!).contains("1000 MB")
        // Exactly the request plus the host reserve is enough
        assertThat(ResourceChecks.memoryRefusal(1024 + ResourceChecks.HOST_MEMORY_RESERVE_MB, 1024)).isNull()
        assertThat(ResourceChecks.memoryRefusal(1024 + ResourceChecks.HOST_MEMORY_RESERVE_MB - 1, 1024)).isNotNull()
    }

    @Test
    fun `start disk check refuses when free space is short`() {
        val mb = 1024L * 1024L
        assertThat(ResourceChecks.startDiskRefusal(8192 * mb, 4096)).isNull()
        val refused = ResourceChecks.startDiskRefusal(1000 * mb, 4096)
        assertThat(refused).isNotNull()
        assertThat(refused!!).contains("Not enough free disk space")
        assertThat(refused!!).contains("4096 MB")
        assertThat(refused!!).contains("1000 MB")
        val edge = 4096 * mb + ResourceChecks.START_DISK_SAFETY_BYTES
        assertThat(ResourceChecks.startDiskRefusal(edge, 4096)).isNull()
        assertThat(ResourceChecks.startDiskRefusal(edge - 1, 4096)).isNotNull()
    }

    @Test
    fun `download space check counts the partial file already on disk`() {
        val mb = 1024L * 1024L
        assertThat(ResourceChecks.downloadSpaceRefusal(10_000 * mb, 1000 * mb)).isNull()
        val refused = ResourceChecks.downloadSpaceRefusal(100 * mb, 1000 * mb)
        assertThat(refused).isNotNull()
        assertThat(refused!!).contains("Not enough free disk space to download")
        assertThat(refused!!).contains("1000 MB")
        // A partial file of 900 MB leaves only 100 MB to fetch
        assertThat(ResourceChecks.downloadSpaceRefusal(200 * mb, 1000 * mb, alreadyBytes = 900 * mb)).isNull()
        val lateRefusal = ResourceChecks.downloadSpaceRefusal(50 * mb, 1000 * mb, alreadyBytes = 900 * mb)
        assertThat(lateRefusal).isNotNull()
        assertThat(lateRefusal!!).contains("100 MB")
        // Already complete needs nothing
        assertThat(ResourceChecks.downloadSpaceRefusal(0, 1000 * mb, alreadyBytes = 1000 * mb)).isNull()
    }

    @Test
    fun `parses MemAvailable from meminfo text`() {
        val text = """
            MemTotal:       12234567 kB
            MemFree:          123456 kB
            MemAvailable:    4567890 kB
            Buffers:           12345 kB
        """.trimIndent()
        assertThat(ResourceChecks.parseMemAvailableKb(text)).isEqualTo(4567890L)
        assertThat(ResourceChecks.parseMemAvailableKb("MemTotal: 100 kB")).isNull()
    }
}
