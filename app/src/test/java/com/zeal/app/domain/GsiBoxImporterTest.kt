package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream

private const val BLOCK = 4096

class GsiBoxImporterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val importer = GsiBoxImporter()
    private lateinit var work: File
    private lateinit var output: File

    private val manifest = GsiManifest(
        name = "AOSP GSI 13",
        androidVersion = "13",
        apiLevel = 33,
        abis = listOf("arm64-v8a"),
        description = "Plain AOSP image",
    )

    @Before
    fun setUp() {
        work = tmp.newFolder("work")
        output = File(tmp.root, "gsi.vrom")
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHex()

    // A fake ext4 image with a valid superblock: the declared size is blocks * 4096 bytes.
    private fun ext4(blocks: Int = 8, seed: Int = 1, props: String = ""): ByteArray {
        val b = ByteArray(blocks * BLOCK) { (it * 31 + seed).toByte() }
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        b[1080] = 0x53
        b[1081] = 0xEF.toByte()
        buf.putInt(1024 + 4, blocks)
        buf.putInt(1024 + 24, 2)
        if (props.isNotEmpty()) {
            val p = ("\n" + props.trimEnd('\n') + "\n").toByteArray()
            System.arraycopy(p, 0, b, 2048, p.size)
        }
        return b
    }

    private val systemProps = """
        ro.product.cpu.abi=arm64-v8a
        ro.product.cpu.abilist=arm64-v8a
        ro.product.cpu.abilist32=
        ro.build.version.sdk=33
        ro.build.version.release=13
        ro.build.fingerprint=google/gsiphr/gsiphr:33/UP1A/1:userdebug/test-keys
    """.trimIndent()

    private val vendorProps = """
        ro.product.vendor.brand=waydroid
        ro.product.vendor.manufacturer=Waydroid
        ro.board.platform=waydroid
        ro.vndk.version=33
        ro.vendor.build.version.sdk=33
        ro.vendor.build.version.release=13
        ro.vendor.product.cpu.abilist=arm64-v8a
        ro.vendor.product.cpu.abilist32=
        ro.vendor.product.cpu.abi=arm64-v8a
        ro.vendor.build.fingerprint=waydroid/lineage_waydroid_arm64_only/waydroid_arm64_only:13/TQ3A.230901.001/aleasto10221231:userdebug/test-keys
    """.trimIndent()

    private fun gsiSystem(blocks: Int = 8): ByteArray = ext4(blocks, seed = 1, props = systemProps)

    private fun waydroidVendor(blocks: Int = 4): ByteArray = ext4(blocks, seed = 2, props = vendorProps)

    private fun erofs(): ByteArray {
        val b = ByteArray(2 * BLOCK)
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).putInt(1024, 0xE0F5E1E2.toInt())
        b[1080] = 0
        b[1081] = 0
        return b
    }

    private class Chunk(val type: Int, val blocks: Int, val payload: ByteArray = ByteArray(0))

    private fun sparse(totalBlocks: Int, vararg chunks: Chunk): ByteArray {
        val b = ByteBuffer.allocate(28 + chunks.sumOf { 12 + it.payload.size }).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0xED26FF3A.toInt()).putShort(1).putShort(0).putShort(28).putShort(12)
        b.putInt(BLOCK).putInt(totalBlocks).putInt(chunks.size).putInt(0)
        for (c in chunks) b.putShort(c.type.toShort()).putShort(0).putInt(c.blocks).putInt(12 + c.payload.size).put(c.payload)
        return b.array()
    }

    private fun source(name: String, data: ByteArray, size: Long? = data.size.toLong(), xz: Boolean = false) =
        ImageSource(name, size, xz) { ByteArrayInputStream(data) }

    private fun xz(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        XZOutputStream(out, LZMA2Options()).use { it.write(data) }
        return out.toByteArray()
    }

    private fun runImport(
        system: ImageSource,
        vendor: ImageSource? = null,
        manifest: GsiManifest = this.manifest,
        free: Long? = Long.MAX_VALUE,
        checkCancelled: () -> Unit = {},
    ): GsiBoxResult = importer.import(
        manifest = manifest,
        system = system,
        vendor = vendor,
        output = output,
        tempDir = work,
        freeBytes = free,
        checkCancelled = checkCancelled,
    )

    private fun entries(file: File): Map<String, ByteArray> = ZipFile(file).use { zip ->
        zip.entries().toList().associate { entry ->
            entry.name to zip.getInputStream(entry).use { it.readBytes() }
        }
    }

    private fun entryList(file: File): List<Pair<String, Int>> = ZipFile(file).use { zip ->
        zip.entries().toList().map { it.name to it.method }
    }

    @Test
    fun `builds a stored vrom with manifest, system and vendor`() {
        val system = gsiSystem()
        val vendor = waydroidVendor()
        val result = runImport(source("system.img", system), source("vendor.img", vendor))

        assertThat(result.file).isEqualTo(output)
        assertThat(output.isFile).isTrue()
        assertThat(entryList(output)).containsExactly(
            "manifest.json" to ZipEntry.STORED,
            "system.img" to ZipEntry.STORED,
            "vendor.img" to ZipEntry.STORED,
        ).inOrder()

        val contents = entries(output)
        assertThat(contents.getValue("system.img")).isEqualTo(system)
        assertThat(contents.getValue("vendor.img")).isEqualTo(vendor)

        val text = String(contents.getValue("manifest.json"), Charsets.UTF_8)
        val parsed = GsiBoxImporter.parseBoxManifest(text)
        assertThat(parsed.kind).isEqualTo("gsi")
        assertThat(parsed.displayName).isEqualTo("AOSP GSI 13")
        assertThat(parsed.androidVersion).isEqualTo("13")
        assertThat(parsed.apiLevel).isEqualTo(33)
        assertThat(parsed.description).isEqualTo("Plain AOSP image")
        assertThat(parsed.supportedAbis).containsExactly("arm64-v8a")
        assertThat(parsed.has32BitSupport).isFalse()
        assertThat(parsed.systemFormat).isEqualTo("ext4")
        assertThat(parsed.sha256).containsExactly("system.img", sha256(system), "vendor.img", sha256(vendor))
        assertThat(parsed.sizes).containsExactly("system.img", system.size.toLong(), "vendor.img", vendor.size.toLong())
        val pairing = parsed.pairing
        assertThat(pairing).isNotNull()
        assertThat(pairing!!.rule).isEqualTo("equal-sdk")
        assertThat(pairing.gsiSdk).isEqualTo(33)
        assertThat(pairing.vendorSdk).isEqualTo(33)
        assertThat(pairing.gsiAbi).isEqualTo("arm64-v8a")
        assertThat(pairing.vendorFingerprint).startsWith("waydroid/")

        // The existing .vrom reader must accept the box as a normal local ROM
        val asVrom = VromManifest.parse(text)
        assertThat(asVrom.isRawSystem).isFalse()
        assertThat(asVrom.supportedAbis).containsExactly("arm64-v8a")
        assertThat(asVrom.sha256).containsExactly("system.img", sha256(system), "vendor.img", sha256(vendor))
        assertThat(asVrom.isGsi).isTrue()
        assertThat(asVrom.pairing!!.rule).isEqualTo("equal-sdk")
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `a vendor zip with vendor img inside is paired and packed`() {
        val system = gsiSystem()
        val vendor = waydroidVendor()
        val zipOut = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zipOut).use { zip ->
            zip.putNextEntry(ZipEntry("vendor.img"))
            zip.write(vendor)
            zip.closeEntry()
        }
        val result = runImport(source("system.img", system), source("lineage-vendor.zip", zipOut.toByteArray()))
        val contents = entries(result.file)
        assertThat(contents.keys).containsExactly("manifest.json", "system.img", "vendor.img")
        assertThat(contents.getValue("vendor.img")).isEqualTo(vendor)
        assertThat(result.manifest.pairing!!.vendorSdk).isEqualTo(33)
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `a vendor zip without vendor img is refused`() {
        val zipOut = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zipOut).use { zip ->
            zip.putNextEntry(ZipEntry("readme.txt"))
            zip.write("nothing".toByteArray())
            zip.closeEntry()
        }
        val e = assertThrows(IOException::class.java) {
            runImport(source("system.img", gsiSystem()), source("vendor.zip", zipOut.toByteArray()))
        }
        assertThat(e).hasMessageThat().contains("no vendor.img inside")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `an incompatible vendor is refused before packing`() {
        val badVendor = ext4(blocks = 4, seed = 2, props = vendorProps.replace("ro.vendor.build.version.sdk=33", "ro.vendor.build.version.sdk=31").replace("ro.vndk.version=33", "ro.vndk.version=31"))
        val e = assertThrows(IOException::class.java) {
            runImport(source("system.img", gsiSystem()), source("vendor.img", badVendor))
        }
        assertThat(e).hasMessageThat().contains("Vendor pairing failed")
        assertThat(e).hasMessageThat().contains("Incompatible API levels")
        assertThat(output.exists()).isFalse()
        assertThat(File(tmp.root, "gsi.vrom.part").exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `a vendor image with no readable properties is refused before packing`() {
        val e = assertThrows(IOException::class.java) {
            runImport(source("system.img", gsiSystem()), source("vendor.img", ext4(blocks = 4, seed = 2)))
        }
        assertThat(e).hasMessageThat().contains("Vendor pairing failed")
        assertThat(e).hasMessageThat().contains("ro.vendor.build.version.sdk")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `vendor is optional and the description falls back to the file names`() {
        val system = ext4(blocks = 6)
        val result = runImport(source("system.img", system), manifest = manifest.copy(description = ""))
        val contents = entries(output)
        assertThat(contents.keys).containsExactly("manifest.json", "system.img")
        val parsed = GsiBoxImporter.parseBoxManifest(String(contents.getValue("manifest.json"), Charsets.UTF_8))
        assertThat(parsed.sha256).containsExactly("system.img", sha256(system))
        assertThat(parsed.description).contains("system.img")
        assertThat(result.manifest.has32BitSupport).isFalse()
    }

    @Test
    fun `a sparse system image is expanded and hashed as the expanded image`() {
        val raw = ext4(blocks = 3)
        val fill = byteArrayOf(1, 2, 3, 4)
        val image = sparse(
            7,
            Chunk(0xCAC1, 3, raw),
            Chunk(0xCAC2, 1, fill),
            Chunk(0xCAC3, 1),
            Chunk(0xCAC4, 0, ByteArray(4)),
            Chunk(0xCAC2, 1, ByteArray(4)),
            Chunk(0xCAC3, 1),
        )
        val fillBlock = ByteArray(BLOCK) { fill[it % 4] }
        val expected = raw + fillBlock + ByteArray(3 * BLOCK)

        runImport(source("system.img", image))

        val contents = entries(output)
        assertThat(contents.getValue("system.img")).isEqualTo(expected)
        val parsed = GsiBoxImporter.parseBoxManifest(String(contents.getValue("manifest.json"), Charsets.UTF_8))
        assertThat(parsed.sha256["system.img"]).isEqualTo(sha256(expected))
        assertThat(parsed.sizes["system.img"]).isEqualTo(expected.size.toLong())
    }

    @Test
    fun `a bad manifest is refused before any file is touched`() {
        val e = assertThrows(IOException::class.java) {
            runImport(source("system.img", ext4()), manifest = manifest.copy(apiLevel = 10))
        }
        assertThat(e).hasMessageThat().contains("apiLevel")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `empty, foreign and EROFS images are refused with clear messages`() {
        val empty = assertThrows(IOException::class.java) { runImport(source("system.img", ByteArray(0))) }
        assertThat(empty).hasMessageThat().contains("system.img is empty")

        val foreign = assertThrows(IOException::class.java) {
            runImport(source("system.img", "PK\u0003\u0004super.img".toByteArray()))
        }
        assertThat(foreign).hasMessageThat().contains("not an ext4, EROFS or Android sparse image")

        val erofsError = assertThrows(IOException::class.java) {
            runImport(source("system.img", erofs()))
        }
        assertThat(erofsError).hasMessageThat().contains("EROFS")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `a truncated raw image is refused by announced size and by ext4 size`() {
        val data = ext4(blocks = 8)
        val announced = assertThrows(IOException::class.java) {
            runImport(source("system.img", data, size = data.size.toLong() + 4096))
        }
        assertThat(announced).hasMessageThat().contains("cut short")

        val cut = data.copyOf(6 * BLOCK)
        val declared = assertThrows(IOException::class.java) {
            runImport(source("system.img", cut))
        }
        assertThat(declared).hasMessageThat().contains("cut short")
        assertThat(declared).hasMessageThat().contains("declares 8 blocks")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `a truncated sparse image and a truncated vendor image are refused`() {
        val raw = ext4(blocks = 2)
        val cutSparse = sparse(2, Chunk(0xCAC1, 2, raw)).copyOf(6000)
        val sparseError = assertThrows(IOException::class.java) { runImport(source("system.img", cutSparse)) }
        assertThat(sparseError).hasMessageThat().contains("cut short")

        val vendorCut = ext4(blocks = 8).copyOf(4 * BLOCK)
        val vendorError = assertThrows(IOException::class.java) {
            runImport(source("system.img", ext4()), source("vendor.img", vendorCut))
        }
        assertThat(vendorError).hasMessageThat().contains("vendor.img is cut short")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `damaged sparse chunks are refused`() {
        val raw = ext4(blocks = 2)
        val shortImage = sparse(5, Chunk(0xCAC1, 2, raw))
        val tooLong = sparse(1, Chunk(0xCAC1, 2, raw))
        for (image in listOf(shortImage, tooLong)) {
            assertThrows(IOException::class.java) { runImport(source("system.img", image)) }
        }
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `not enough free storage and cancellation leave no partial files`() {
        val space = assertThrows(IOException::class.java) {
            runImport(source("system.img", ext4()), free = 1000L)
        }
        assertThat(space).hasMessageThat().contains("Not enough free storage")
        assertThat(output.exists()).isFalse()

        val cancelled = assertThrows(CancellationException::class.java) {
            runImport(source("system.img", ext4()), checkCancelled = { throw CancellationException("stop") })
        }
        assertThat(cancelled).isNotNull()
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `xz system image is unpacked and packed with API 37 webOS vendor pairing`() {
        val systemProps = """
            ro.product.cpu.abi=arm64-v8a
            ro.product.cpu.abilist=arm64-v8a
            ro.product.cpu.abilist32=
            ro.build.version.sdk=37
            ro.build.version.release=17
            ro.build.fingerprint=google/pixelos/gsiphr:17/UP1A/1:userdebug/test-keys
        """.trimIndent()
        val vendorProps = """
            ro.product.vendor.brand=waydroid
            ro.product.vendor.manufacturer=Waydroid
            ro.board.platform=waydroid
            ro.vendor.build.version.sdk=37
            ro.vendor.build.version.release=17
            ro.vendor.product.cpu.abilist=arm64-v8a
            ro.vendor.product.cpu.abilist32=
            ro.vendor.product.cpu.abi=arm64-v8a
            ro.vendor.build.fingerprint=google/tangorpro/waydroid_arm64_only:17/UP1A/1:userdebug/test-keys
        """.trimIndent()
        val system = ext4(blocks = 8, seed = 3, props = systemProps)
        val vendor = ext4(blocks = 4, seed = 4, props = vendorProps)
        val compressed = xz(system)
        val manifest17 = GsiManifest(
            name = "PixelOS 17.0 QPR2 GAPPS",
            androidVersion = "17",
            apiLevel = 37,
            abis = listOf("arm64-v8a"),
            description = "PixelOS from the Zeal ROM browser.",
        )

        runImport(
            source("PixelOS-17.0-GSI.img.xz", compressed, xz = true),
            source("vendor.img", vendor),
            manifest = manifest17,
        )

        val contents = entries(output)
        assertThat(contents.getValue("system.img")).isEqualTo(system)
        assertThat(contents.getValue("vendor.img")).isEqualTo(vendor)
        val parsed = GsiBoxImporter.parseBoxManifest(String(contents.getValue("manifest.json"), Charsets.UTF_8))
        assertThat(parsed.sha256["system.img"]).isEqualTo(sha256(system))
        assertThat(parsed.pairing?.rule).isEqualTo("equal-sdk")
        assertThat(parsed.pairing?.gsiSdk).isEqualTo(37)
        assertThat(parsed.pairing?.vendorSdk).isEqualTo(37)
        assertThat(parsed.pairing?.bootTested).isFalse()
        assertThat(parsed.description).isEqualTo("PixelOS from the Zeal ROM browser.")
    }

    @Test
    fun `xz compressed non ext4 and damaged xz files give clear errors`() {
        val erofsError = assertThrows(IOException::class.java) {
            runImport(source("system.img.xz", xz(erofs()), xz = true))
        }
        assertThat(erofsError).hasMessageThat().contains("EROFS")
        assertThat(output.exists()).isFalse()

        val damaged = assertThrows(IOException::class.java) {
            runImport(source("system.img.xz", "not xz data".toByteArray(), xz = true))
        }
        assertThat(damaged).hasMessageThat().contains("Could not unpack system.img.xz as .xz")
        assertThat(output.exists()).isFalse()
        assertThat(work.list()).isEmpty()
    }

    @Test
    fun `auto vendor choice uses API 37 webOS vendor for API 37 and MAINLINE for old GSI`() {
        val webos = GsiVendorChooser.forApi(37)
        assertThat(webos?.id).isEqualTo("webos-24.2")
        assertThat(webos?.apiLevel).isEqualTo(37)
        assertThat(webos?.sizeBytes).isEqualTo(96_217_267L)
        assertThat(webos?.sha256)
            .isEqualTo("a994e01ff540608b07499ecd32f494c8f7d2219b1a21b82ed268d548500ea270")
        assertThat(webos?.url)
            .isEqualTo("https://github.com/webOS-ports/waydroid-images/releases/download/lineage-24.2-20261230/lineage-24.2-20261230-waydroid_arm64_only-vendor.zip")
        assertThat(GsiVendorChooser.forApi(38)?.id).isEqualTo("webos-24.2")
        assertThat(GsiVendorChooser.forApi(34)?.id).isEqualTo("mainline")
        assertThat(GsiVendorChooser.forApi(33)?.id).isEqualTo("mainline")
        assertThat(GsiVendorChooser.forApi(36)).isNull()
        assertThat(GsiVendorChooser.forApi(32)).isNull()
        assertThat(GsiVendorChooser.autoNote(37)).contains("webOS-ports")
        assertThat(GsiVendorChooser.autoNote(33)).contains("MAINLINE")
        assertThat(GsiVendorChooser.autoNote(36)).contains("No available vendor")
    }
}
