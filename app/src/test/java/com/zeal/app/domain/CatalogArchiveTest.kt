package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import com.zeal.app.data.repository.CatalogRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CatalogArchiveTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun zipOf(name: String, bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun `unpack extracts both images, then deletes the archives`() {
        val dir = tmp.newFolder()
        val work = File(dir, "work").apply { mkdirs() }
        val systemBytes = ByteArray(8192) { (it % 100).toByte() }
        val vendorBytes = ByteArray(4096) { (it % 50).toByte() }
        val systemZip = File(dir, "system.zip").apply { writeBytes(zipOf("system.img", systemBytes)) }
        val vendorZip = File(dir, "vendor.zip").apply { writeBytes(zipOf("vendor/vendor.img", vendorBytes)) }

        val images = CatalogArchive.unpack(systemZip, vendorZip, work)

        assertThat(images.map { it.name }).containsExactly("system.img", "vendor.img").inOrder()
        assertThat(images[0].file.readBytes()).isEqualTo(systemBytes)
        assertThat(images[1].file.readBytes()).isEqualTo(vendorBytes)
        assertThat(images[0].sha256).isEqualTo(sha256(systemBytes))
        assertThat(images[1].sha256).isEqualTo(sha256(vendorBytes))
        assertThat(images[0].size).isEqualTo(systemBytes.size.toLong())
        assertThat(systemZip.exists()).isFalse()
        assertThat(vendorZip.exists()).isFalse()
    }

    @Test
    fun `a missing archive gives a clear error before any archive is deleted`() {
        val dir = tmp.newFolder()
        val work = File(dir, "work").apply { mkdirs() }
        val systemBytes = ByteArray(4096) { 3 }
        val systemZip = File(dir, "system.zip").apply { writeBytes(zipOf("system.img", systemBytes)) }
        val vendorZip = File(dir, "vendor.zip")

        val error = runCatching { CatalogArchive.unpack(systemZip, vendorZip, work) }.exceptionOrNull()

        assertThat(error).isNotNull()
        assertThat(error!!.message).contains("vendor.zip is missing")
        assertThat(systemZip.exists()).isTrue()
        assertThat(vendorZip.exists()).isFalse()

        val direct = runCatching { CatalogArchive.extractImage(systemZip, File(work, "vendor.img")) }.exceptionOrNull()
        assertThat(direct).isNotNull()
        assertThat(direct!!.message).contains("vendor.img not found")
        assertThat(systemZip.exists()).isTrue()
    }

    @Test
    fun `packVrom writes a stored box the vrom reader accepts`() {
        val dir = tmp.newFolder()
        val work = File(dir, "work").apply { mkdirs() }
        val systemBytes = ByteArray(6000) { (it % 255).toByte() }
        val vendorBytes = ByteArray(3000) { (it % 91).toByte() }
        val systemZip = File(dir, "system.zip").apply { writeBytes(zipOf("system.img", systemBytes)) }
        val vendorZip = File(dir, "vendor.zip").apply { writeBytes(zipOf("vendor.img", vendorBytes)) }
        val images = CatalogArchive.unpack(systemZip, vendorZip, work)
        val out = File(dir, "lineage.vrom")

        CatalogArchive.packVrom(out, "LineageOS 20 (Waydroid arm64)", "Official Waydroid OTA image", images)

        ZipFile(out).use { zip ->
            val entries = zip.entries().toList()
            assertThat(entries.map { it.name }).containsExactly("manifest.json", "system.img", "vendor.img").inOrder()
            assertThat(entries.all { it.method == ZipEntry.STORED }).isTrue()
            assertThat(zip.getInputStream(zip.getEntry("system.img")).readBytes()).isEqualTo(systemBytes)
            val manifestText = zip.getInputStream(zip.getEntry("manifest.json")).readBytes().toString(Charsets.UTF_8)
            val manifest = VromManifest.parse(manifestText)
            assertThat(manifest.kind).isEqualTo("waydroid")
            assertThat(manifest.isRawSystem).isFalse()
            assertThat(manifest.supportedAbis).containsExactly("arm64-v8a")
            assertThat(manifest.sha256.getValue("system.img")).isEqualTo(sha256(systemBytes))
            assertThat(manifest.sha256.getValue("vendor.img")).isEqualTo(sha256(vendorBytes))
        }
    }

    @Test
    fun `downloadFraction covers both images by bytes across the download share`() {
        assertThat(CatalogRepository.downloadFraction(0, 0, 1000)).isEqualTo(0f)
        assertThat(CatalogRepository.downloadFraction(0, 0, 0)).isEqualTo(0f)
        assertThat(CatalogRepository.downloadFraction(600, 0, 1000)).isWithin(0.0001f).of(CatalogRepository.DOWNLOAD_SHARE * 0.6f)
        assertThat(CatalogRepository.downloadFraction(600, 200, 1000)).isWithin(0.0001f).of(CatalogRepository.DOWNLOAD_SHARE * 0.8f)
        assertThat(CatalogRepository.downloadFraction(1000, 0, 1000)).isEqualTo(CatalogRepository.DOWNLOAD_SHARE)
        assertThat(CatalogRepository.downloadFraction(1200, 500, 1000)).isEqualTo(CatalogRepository.DOWNLOAD_SHARE)
    }

    @Test
    fun `OTA manifest picks the newest usable entry`() {
        val body = """
            {"response":[
              {"url":"https://example.org/old.zip","id":"aaa","filename":"old.zip","size":10,"datetime":100},
              {"url":"https://example.org/new.zip","id":"bbb","filename":"new.zip","size":733009660,"datetime":300},
              {"url":"","id":"ccc","filename":"broken.zip","size":5,"datetime":900},
              {"url":"https://example.org/mid.zip","id":"ddd","filename":"mid.zip","size":20,"datetime":200}
            ]}
        """.trimIndent()
        val image = OtaManifest.parse(body)
        assertThat(image.url).isEqualTo("https://example.org/new.zip")
        assertThat(image.sha256).isEqualTo("bbb")
        assertThat(image.filename).isEqualTo("new.zip")
        assertThat(image.sizeBytes).isEqualTo(733009660L)
    }

    @Test
    fun `bad OTA manifests give clear errors`() {
        assertThat(runCatching { OtaManifest.parse("not json") }.exceptionOrNull()!!.message)
            .contains("not valid JSON")
        assertThat(runCatching { OtaManifest.parse("{}") }.exceptionOrNull()!!.message)
            .contains("no response list")
        assertThat(runCatching { OtaManifest.parse("""{"response":[{"filename":"x","datetime":1}]}""") }.exceptionOrNull()!!.message)
            .contains("no usable image")
    }

    @Test
    fun `mirror candidates keep the OTA URL first and add other SourceForge hosts`() {
        val original = "https://downloads.sourceforge.net/project/waydroid/lineage-20/system.zip?use_mirror=autoselect"
        val candidates = DownloadMirrors.candidates(original)
        assertThat(candidates.first()).isEqualTo(original)
        assertThat(candidates).contains("https://master.dl.sourceforge.net/project/waydroid/lineage-20/system.zip?use_mirror=autoselect")
        assertThat(candidates).contains("https://netcologne.dl.sourceforge.net/project/waydroid/lineage-20/system.zip?use_mirror=autoselect")
        assertThat(candidates).hasSize(6)
        assertThat(candidates.toSet()).hasSize(candidates.size)

        val webUrl = "https://sourceforge.net/projects/waydroid/files/lineage-20/system.zip/download"
        val fromWeb = DownloadMirrors.candidates(webUrl)
        assertThat(fromWeb.first()).isEqualTo("https://downloads.sourceforge.net/project/waydroid/lineage-20/system.zip")
        assertThat(fromWeb).contains("https://master.dl.sourceforge.net/project/waydroid/lineage-20/system.zip")

        assertThat(DownloadMirrors.candidates("https://ota.waydro.id/system.zip")).containsExactly("https://ota.waydro.id/system.zip")
    }

    @Test
    fun `Waydroid OTA browser lists every system image and pairs the newest MAINLINE vendor`() {
        val systemBody = """
            {"response":[
              {"url":"https://example.org/system-20.zip","id":"sys20","filename":"lineage-20.0-20260927-VANILLA-waydroid_arm64_only-system.zip","size":733009660,"datetime":1790467200,"version":"20.0","romtype":"VANILLA"},
              {"url":"https://example.org/system-19.zip","id":"sys19","filename":"lineage-19.1-20250101-VANILLA-waydroid_arm64_only-system.zip","size":600000000,"datetime":1735689600,"version":"19.1","romtype":"VANILLA"},
              {"url":"https://example.org/system-old.zip","id":"sys-old","filename":"lineage-20.0-20260101-VANILLA-waydroid_arm64_only-system.zip","size":500000000,"datetime":1767225600,"version":"20.0","romtype":"VANILLA"}
            ]}
        """.trimIndent()
        val vendorBody = """
            {"response":[
              {"url":"https://example.org/vendor-new.zip","id":"ven-new","filename":"lineage-20.0-20261022-MAINLINE-waydroid_arm64_only-vendor.zip","size":77356908,"datetime":1792627200,"version":"20.0","romtype":"MAINLINE"},
              {"url":"https://example.org/vendor-old.zip","id":"ven-old","filename":"lineage-20.0-20260101-MAINLINE-waydroid_arm64_only-vendor.zip","size":70000000,"datetime":1767225600,"version":"20.0","romtype":"MAINLINE"}
            ]}
        """.trimIndent()

        val releases = WaydroidOta.parseReleases(systemBody, vendorBody)

        assertThat(releases).hasSize(3)
        assertThat(releases.first().version).isEqualTo("20.0")
        assertThat(releases.first().androidVersion).isEqualTo("13")
        assertThat(releases.first().apiLevel).isEqualTo(33)
        assertThat(releases.first().releaseDate).isEqualTo("2026-09-27")
        assertThat(releases.first().system.filename).isEqualTo("lineage-20.0-20260927-VANILLA-waydroid_arm64_only-system.zip")
        assertThat(releases.first().vendor.sha256).isEqualTo("ven-new")
        assertThat(releases.map { it.id }).containsNoDuplicates()
        assertThat(releases.first().totalSizeBytes).isEqualTo(733009660L + 77356908L)
        val older = releases.first { it.version == "19.1" }
        assertThat(older.androidVersion).isEqualTo("12.1")
        assertThat(older.apiLevel).isEqualTo(32)
        assertThat(older.vendor.sha256).isEqualTo("ven-new")
    }

    @Test
    fun `Waydroid OTA version and Android level mapping is stable`() {
        assertThat(WaydroidOta.androidLevel("18.1")).isEqualTo("11" to 30)
        assertThat(WaydroidOta.androidLevel("19.0")).isEqualTo("12" to 31)
        assertThat(WaydroidOta.androidLevel("20.0")).isEqualTo("13" to 33)
        assertThat(WaydroidOta.androidLevel("21.0")).isEqualTo("14" to 34)
        assertThat(WaydroidOta.androidLevel("22.0")).isEqualTo("15" to 35)
        assertThat(WaydroidOta.androidLevel("23.0")).isEqualTo("16" to 36)
        assertThat(WaydroidOta.androidLevel("24.2")).isEqualTo("17" to 37)
        assertThat(WaydroidOta.parseVersion("lineage-20.0-20260927-VANILLA-waydroid_arm64_only-system.zip")).isEqualTo("20.0")
        assertThat(WaydroidOta.parseVersion("lineage-19.1-20250101-VANILLA-waydroid_arm64_only-system.zip")).isEqualTo("19.1")
    }
}
