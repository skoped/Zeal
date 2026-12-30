package com.zeal.app.domain

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Unpacks the official Waydroid zip archives and packs the images into a .vrom. */
object CatalogArchive {
    data class Extracted(val file: File, val name: String, val size: Long, val crc: Long, val sha256: String)

    fun extractImage(zip: File, target: File): Extracted {
        if (!zip.isFile) error("Downloaded archive ${zip.name} is missing")
        val wanted = target.name
        target.parentFile?.mkdirs()
        ZipInputStream(zip.inputStream().buffered(BUFFER_SIZE)).use { input ->
            var entry = input.nextEntry
            while (entry != null && entry.name.substringAfterLast('/') != wanted) entry = input.nextEntry
            if (entry == null) error("$wanted not found in ${zip.name}")
            val digest = MessageDigest.getInstance("SHA-256")
            val crc = CRC32()
            var total = 0L
            target.outputStream().buffered(BUFFER_SIZE).use { output ->
                val buf = ByteArray(BUFFER_SIZE)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    digest.update(buf, 0, n)
                    crc.update(buf, 0, n)
                    total += n
                }
            }
            return Extracted(
                file = target,
                name = wanted,
                size = total,
                crc = crc.value,
                sha256 = digest.digest().joinToString("") { "%02x".format(it) },
            )
        }
    }

    /** Extracts both images first, and deletes the archives only after both extractions have finished. */
    fun unpack(systemZip: File, vendorZip: File, workDir: File): List<Extracted> {
        val system = extractImage(systemZip, File(workDir, "system.img"))
        val vendor = extractImage(vendorZip, File(workDir, "vendor.img"))
        systemZip.delete()
        vendorZip.delete()
        return listOf(system, vendor)
    }

    fun packVrom(
        out: File,
        displayName: String,
        description: String,
        images: List<Extracted>,
        androidVersion: String = "13",
        apiLevel: Int = 33,
        releaseDate: String = "",
    ): File {
        val manifest = buildJsonObject {
            put("kind", "waydroid")
            put("displayName", displayName)
            put("androidVersion", androidVersion)
            put("apiLevel", apiLevel)
            put("description", description)
            put("supportedAbis", JsonArray(listOf(JsonPrimitive("arm64-v8a"))))
            put("has32BitSupport", false)
            if (releaseDate.isNotBlank()) put("releaseDate", releaseDate)
            put("sha256", JsonObject(images.associate { it.name to JsonPrimitive(it.sha256) }))
        }
        val bytes = Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), manifest).toByteArray()
        val manifestEntry = ZipEntry("manifest.json").apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            crc = CRC32().apply { update(bytes) }.value
        }
        out.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(out), BUFFER_SIZE)).use { zip ->
            zip.putNextEntry(manifestEntry)
            zip.write(bytes)
            zip.closeEntry()
            for (image in images) {
                val entry = ZipEntry(image.name).apply {
                    method = ZipEntry.STORED
                    size = image.size
                    compressedSize = image.size
                    crc = image.crc
                }
                zip.putNextEntry(entry)
                image.file.inputStream().buffered(BUFFER_SIZE).use { input ->
                    val buf = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        zip.write(buf, 0, n)
                    }
                }
                zip.closeEntry()
            }
        }
        return out
    }

    private const val BUFFER_SIZE = 64 * 1024
}
