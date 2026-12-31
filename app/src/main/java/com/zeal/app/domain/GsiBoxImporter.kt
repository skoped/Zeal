package com.zeal.app.domain

import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class GsiBoxResult(val file: File, val manifest: GsiBoxManifest)

// manifest.json inside a GSI .vrom box. It keeps the same fields as a Waydroid box,
// plus sizes and the system image format, and stores the SHA-256 of each stored image.
@Serializable
data class GsiBoxManifest(
    val kind: String = GsiManifestParser.KIND,
    val displayName: String,
    val androidVersion: String,
    val apiLevel: Int,
    val description: String = "",
    val supportedAbis: List<String>,
    val has32BitSupport: Boolean = false,
    val releaseDate: String = "",
    val sha256: Map<String, String>,
    val sizes: Map<String, Long>,
    val systemFormat: String,
    val pairing: PairingRecord? = null,
)

// Builds a .vrom box from raw GSI images and a user supplied manifest.
// Images are validated first (format, sparse structure, truncation, ext4 declared size),
// sparse images are expanded, then manifest.json + system.img (+ vendor.img) are written
// to a ZIP_STORED archive. Every failure is an IOException with a message naming the problem,
// and partial files are removed.
class GsiBoxImporter {
    fun import(
        manifest: GsiManifest,
        system: ImageSource,
        vendor: ImageSource?,
        output: File,
        tempDir: File,
        freeBytes: Long? = null,
        onProgress: (ProvisionProgress) -> Unit = {},
        checkCancelled: () -> Unit = {},
    ): GsiBoxResult {
        val clean = GsiManifestParser.validate(manifest)
        checkCancelled()
        if (!tempDir.exists() && !tempDir.mkdirs()) throw IOException("Could not create the import folder")
        if (!output.parentFile.exists() && !output.parentFile.mkdirs()) throw IOException("Could not create the box folder")

        val staged = mutableListOf<File>()
        val part = File(output.parentFile, "${output.name}.part")
        try {
            val systemExpanded = expandedSize(system)
            val vendorExpanded = vendor?.let {
                // A picked vendor zip is unpacked later; do not treat the zip as an image.
                if (it.name.lowercase().endsWith(".zip")) null else expandedSize(it)
            }
            val needed = (systemExpanded ?: 0L) + (vendorExpanded ?: 0L)
            if (freeBytes != null && needed > 0) {
                val required = needed * 2 + SAFETY_BYTES
                if (freeBytes < required) {
                    throw IOException(
                        "Not enough free storage. Packing this GSI box needs about ${required / MB} MB " +
                            "and only ${freeBytes / MB} MB are free.",
                    )
                }
            }
            val totalWork = needed * 2

            var done = 0L
            fun report(step: String, bytesDone: Long) {
                checkCancelled()
                val fraction = if (totalWork > 0) (bytesDone.toFloat() / totalWork.toFloat()).coerceIn(0f, 1f) else 0f
                onProgress(ProvisionProgress(fraction, step))
            }

            report("Checking ${system.name}", 0L)
            val systemInfo = stage(
                source = system,
                role = SYSTEM_IMG,
                target = File(tempDir, "$SYSTEM_IMG.stage"),
                staged = staged,
                onBytes = { n -> report("Checking ${system.name}", n) },
                checkCancelled = checkCancelled,
            )
            done += systemInfo.size
            var prefix = "Checking ${system.name}"
            val vendorInfo = vendor?.let { picked ->
                checkCancelled()
                // A picked Waydroid vendor zip contains vendor.img; plain picked images are used as given.
                val v = if (picked.name.lowercase().endsWith(".zip")) extractVendorFromZip(picked, tempDir, staged) else picked
                prefix = "Checking ${v.name}"
                report(prefix, done)
                stage(
                    source = v,
                    role = VENDOR_IMG,
                    target = File(tempDir, "$VENDOR_IMG.stage"),
                    staged = staged,
                    onBytes = { n -> report("Checking ${v.name}", done + n) },
                    checkCancelled = checkCancelled,
                ).also { done += it.size }
            }

            // Pairing rules are checked on the staged images before anything is packed.
            var pairing: PairingRecord? = null
            if (vendorInfo != null) {
                checkCancelled()
                report("Checking the vendor pairing", done)
                val gsiProps = ImagePropReader.readGsi(File(tempDir, "$SYSTEM_IMG.stage"))
                val vendorProps = ImagePropReader.readVendor(File(tempDir, "$VENDOR_IMG.stage"))
                try {
                    pairing = GsiPairing.check(clean, gsiProps, vendorProps)
                } catch (e: PairingException) {
                    throw PairingException("Vendor pairing failed: ${e.message}")
                }
            }

            val baseDescription = clean.description.ifBlank {
                "GSI box packed by Zeal from ${system.name}" + (vendor?.let { " and ${it.name}" } ?: "") + "."
            }
            val description = if (pairing != null && !baseDescription.contains("pairs on paper", ignoreCase = true)) {
                "$baseDescription Pairs on paper, boot not tested."
            } else {
                baseDescription
            }
            val boxManifest = GsiBoxManifest(
                displayName = clean.name,
                androidVersion = clean.androidVersion,
                apiLevel = clean.apiLevel,
                description = description,
                supportedAbis = clean.abis,
                has32BitSupport = clean.has32BitSupport,
                sha256 = buildMap {
                    put(SYSTEM_IMG, systemInfo.sha256)
                    vendorInfo?.let { put(VENDOR_IMG, it.sha256) }
                },
                sizes = buildMap {
                    put(SYSTEM_IMG, systemInfo.size)
                    vendorInfo?.let { put(VENDOR_IMG, it.size) }
                },
                systemFormat = systemInfo.format.name.lowercase(),
                pairing = pairing,
            )
            val manifestBytes = JSON.encodeToString(boxManifest).toByteArray(Charsets.UTF_8)

            if (part.exists()) part.delete()
            ZipOutputStream(part.outputStream().buffered(BUFFER)).use { zip ->
                zip.putNextEntry(storedEntry(MANIFEST_JSON, manifestBytes.size.toLong(), crcOf(manifestBytes)))
                zip.write(manifestBytes)
                zip.closeEntry()

                var packed = manifestBytes.size.toLong()
                val baseWork = needed
                writeStored(
                    zip = zip,
                    entryName = SYSTEM_IMG,
                    stagedFile = File(tempDir, "$SYSTEM_IMG.stage"),
                    info = systemInfo,
                    onBytes = { n -> report("Packing $SYSTEM_IMG", baseWork + packed + n) },
                    checkCancelled = checkCancelled,
                )
                packed += systemInfo.size
                if (vendorInfo != null) {
                    writeStored(
                        zip = zip,
                        entryName = VENDOR_IMG,
                        stagedFile = File(tempDir, "$VENDOR_IMG.stage"),
                        info = vendorInfo,
                        onBytes = { n -> report("Packing $VENDOR_IMG", baseWork + packed + n) },
                        checkCancelled = checkCancelled,
                    )
                }
                zip.finish()
            }
            if (output.exists() && !output.delete()) throw IOException("Could not replace the old box file")
            if (!part.renameTo(output)) throw IOException("Could not save the GSI box")
            report("Packed the GSI box", totalWork)
            return GsiBoxResult(output, boxManifest)
        } catch (e: Throwable) {
            part.delete()
            throw e
        } finally {
            staged.forEach { it.delete() }
        }
    }

    private fun stage(
        source: ImageSource,
        role: String,
        target: File,
        staged: MutableList<File>,
        onBytes: (Long) -> Unit,
        checkCancelled: () -> Unit,
    ): ImageInfo {
        checkCancelled()
        target.delete()
        staged += target
        val rawSource = source.open()
        val decoded = if (source.xz) XzImages.open(rawSource) else rawSource
        val counting = CountingInputStream(decoded)
        val info = try {
            counting.use { input ->
                RandomAccessFile(target, "rw").use { raf ->
                    ImageReader(source.name, raf, onBytes).read(input)
                }
            }
        } catch (e: IOException) {
            if (source.xz && e.message?.startsWith(source.name) != true) {
                throw IOException("Could not unpack ${source.name} as .xz: ${e.message ?: "the file is damaged"}", e)
            }
            throw e
        }
        val declaredSize = source.size
        if (!source.xz && declaredSize != null && counting.count != declaredSize) {
            throw IOException(
                "${source.name} is cut short: it should have $declaredSize bytes but ${counting.count} bytes were read.",
            )
        }
        if (info.format == ImageFormat.EROFS) {
            throw IOException(
                "${source.name} is an EROFS image. The current engine can only start ext4 images. " +
                    "Convert it to an ext4 GSI image and try again.",
            )
        }
        checkExt4Length(target, info, source.name)
        checkCancelled()
        return info
    }

    // A raw ext4 image whose file is shorter than the filesystem it declares is truncated,
    // even when the document provider does not announce a size.
    private fun checkExt4Length(file: File, info: ImageInfo, name: String) {
        if (info.format != ImageFormat.EXT4) return
        val head = ByteArray(RawImages.HEADER_BYTES)
        var read = 0
        file.inputStream().use { input ->
            while (read < head.size) {
                val n = input.read(head, read, head.size - read)
                if (n < 0) break
                read += n
            }
        }
        if (read < 1082) throw IOException("$name is cut short: the image has only $read bytes.")
        val buf = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.getShort(1080).toInt() and 0xFFFF
        if (magic != 0xEF53) throw IOException("$name does not contain an ext4 filesystem")
        val blocks = buf.getInt(1028).toLong() and 0xFFFFFFFFL
        val logBlockSize = buf.getInt(1048)
        if (logBlockSize !in 0..6) throw IOException("$name has an invalid ext4 superblock (block size code $logBlockSize)")
        val blockSize = 1024L shl logBlockSize
        val declared = blocks * blockSize
        if (declared > 0 && info.size < declared) {
            throw IOException(
                "$name is cut short: its ext4 filesystem declares $blocks blocks of $blockSize bytes " +
                    "($declared bytes), but the image has only ${info.size} bytes.",
            )
        }
    }

    // Extracts vendor.img from a picked Waydroid vendor zip into the temp folder.
    private fun extractVendorFromZip(source: ImageSource, tempDir: File, staged: MutableList<File>): ImageSource {
        val zipFile = File(tempDir, "vendor-picked.zip")
        staged += zipFile
        source.open().use { input -> zipFile.outputStream().buffered(BUFFER).use { out -> input.copyTo(out, BUFFER) } }
        val entry = ZipFile(zipFile).use { zip ->
            zip.entries().asSequence().firstOrNull { it.name.equals(VENDOR_IMG, ignoreCase = true) }
                ?: zip.entries().asSequence().firstOrNull { it.name.lowercase().endsWith("/$VENDOR_IMG") }
        } ?: throw IOException(
            "${source.name} has no $VENDOR_IMG inside. Pick the Waydroid vendor zip (it contains $VENDOR_IMG) " +
                "or the $VENDOR_IMG file itself.",
        )
        val target = File(tempDir, "$VENDOR_IMG.fromzip")
        staged += target
        ZipFile(zipFile).use { zip ->
            zip.getInputStream(entry).use { input -> target.outputStream().buffered(BUFFER).use { out -> input.copyTo(out, BUFFER) } }
        }
        return ImageSource(entry.name.substringAfterLast('/'), target.length()) { FileInputStream(target) }
    }

    private fun writeStored(
        zip: ZipOutputStream,
        entryName: String,
        stagedFile: File,
        info: ImageInfo,
        onBytes: (Long) -> Unit,
        checkCancelled: () -> Unit,
    ) {
        zip.putNextEntry(storedEntry(entryName, info.size, info.crc32))
        stagedFile.inputStream().buffered(BUFFER).use { input ->
            val buf = ByteArray(BUFFER)
            var written = 0L
            while (true) {
                checkCancelled()
                val n = input.read(buf)
                if (n < 0) break
                zip.write(buf, 0, n)
                written += n
                onBytes(written)
            }
            if (written != info.size) throw IOException("$entryName changed while packing")
        }
        zip.closeEntry()
    }

    private fun storedEntry(name: String, size: Long, crc: Long): ZipEntry = ZipEntry(name).apply {
        method = ZipEntry.STORED
        setSize(size)
        setCompressedSize(size)
        setCrc(crc)
    }

    private fun crcOf(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    // Expanded size of an image before reading it: raw size for sparse, ext4 declared size when available, file size otherwise.
    private fun expandedSize(source: ImageSource): Long? {
        val raw = source.open()
        val stream = if (source.xz) XzImages.open(raw) else raw
        val header = try {
            stream.use { RawImages.readHeader(it) }
        } catch (e: IOException) {
            if (source.xz) throw IOException("Could not unpack ${source.name} as .xz: ${e.message ?: "the file is damaged"}", e)
            throw e
        }
        val format = RawImages.validate(source.name, if (source.xz) null else source.size, header)
        return when (format) {
            ImageFormat.SPARSE -> SparseHeader.parse(header).rawSize
            ImageFormat.EXT4 -> ext4DeclaredSize(header) ?: if (source.xz) null else source.size
            else -> if (source.xz) null else source.size
        }
    }

    private fun ext4DeclaredSize(header: ByteArray): Long? {
        if (header.size < 1082) return null
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        if ((b.getShort(1080).toInt() and 0xFFFF) != 0xEF53) return null
        val blocks = b.getInt(1028).toLong() and 0xFFFFFFFFL
        val logBlockSize = b.getInt(1048)
        if (logBlockSize !in 0..6) return null
        val declared = blocks * (1024L shl logBlockSize)
        return declared.takeIf { it > 0 }
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        var count = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) count++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) count += n
            return n
        }

        override fun skip(n: Long): Long {
            val skipped = super.skip(n)
            if (skipped > 0) count += skipped
            return skipped
        }
    }

    companion object {
        const val KIND = GsiManifestParser.KIND
        const val SYSTEM_IMG = "system.img"
        const val VENDOR_IMG = "vendor.img"
        const val MANIFEST_JSON = "manifest.json"
        private const val BUFFER = 256 * 1024
        private const val MB = 1024L * 1024L
        private const val SAFETY_BYTES = 16L * MB
        private val JSON = Json {
            encodeDefaults = true
            explicitNulls = false
            prettyPrint = true
            ignoreUnknownKeys = true
        }

        fun parseBoxManifest(text: String): GsiBoxManifest = JSON.decodeFromString(text)
    }
}
