package com.zeal.app.domain

import java.time.Instant
import java.time.ZoneOffset

/** One Waydroid system image paired with an arm64 vendor image. */
data class WaydroidRelease(
    val id: String,
    val title: String,
    val version: String,
    val androidVersion: String,
    val apiLevel: Int,
    val releaseDate: String,
    val system: OtaImage,
    val vendor: OtaImage,
    val sourceId: String = "official-mainline",
    val sourceName: String = "Official Waydroid OTA",
    val vendorName: String = "MAINLINE",
    val vendorApiLevel: Int = 33,
) {
    val totalSizeBytes: Long get() = system.sizeBytes + vendor.sizeBytes
    val systemOnlySizeBytes: Long get() = system.sizeBytes
}

object WaydroidOta {
    const val SYSTEM_OTA_URL = "https://ota.waydro.id/system/lineage/waydroid_arm64_only/VANILLA.json"
    const val VENDOR_OTA_URL = "https://ota.waydro.id/vendor/waydroid_arm64_only/MAINLINE.json"

    /** Parses every system image in the OTA manifest and pairs each one with the newest MAINLINE vendor. */
    fun parseReleases(systemBody: String, vendorBody: String): List<WaydroidRelease> {
        val systems = OtaManifest.parseAll(systemBody)
        val vendor = OtaManifest.parseAll(vendorBody).maxByOrNull { it.datetime }
            ?: error("Waydroid vendor manifest lists no usable image")
        return systems.map { system -> releaseFrom(system, vendor) }.distinctBy { it.id }
    }

    fun releaseFrom(system: OtaImage, vendor: OtaImage): WaydroidRelease {
        val version = system.version.ifBlank { parseVersion(system.filename) }
        val level = androidLevel(version)
        return WaydroidRelease(
            id = "waydroid-${system.sha256.take(12)}",
            title = "LineageOS ${version.ifBlank { "20.0" }}",
            version = version.ifBlank { "20.0" },
            androidVersion = level.first,
            apiLevel = level.second,
            releaseDate = formatDate(system.datetime),
            system = system,
            vendor = vendor,
        )
    }

    /** Turns one fetched webOS-ports LineageOS 24.2 pair into a one-tap Waydroid release. */
    fun fromPair(pair: WaydroidPairSource): WaydroidRelease = WaydroidRelease(
        id = pair.id,
        title = pair.title,
        version = pair.version,
        androidVersion = pair.androidVersion,
        apiLevel = pair.apiLevel,
        releaseDate = pair.releaseDate,
        system = OtaImage(
            url = pair.systemUrl,
            sha256 = pair.systemSha256,
            filename = pair.systemFilename,
            sizeBytes = pair.systemSizeBytes,
            version = pair.version,
            romType = "VANILLA",
        ),
        vendor = OtaImage(
            url = pair.vendorUrl,
            sha256 = pair.vendorSha256,
            filename = pair.vendorFilename,
            sizeBytes = pair.vendorSizeBytes,
            version = pair.version,
            romType = pair.vendorName,
        ),
        sourceId = "webos-24.2",
        sourceName = pair.sourceName,
        vendorName = pair.vendorName,
        vendorApiLevel = pair.vendorApiLevel,
    )

    fun webosReleases(): List<WaydroidRelease> = RomSources.webosPairs.map(::fromPair)

    fun parseVersion(filename: String): String {
        val match = Regex("lineage-([0-9]+(?:\\.[0-9]+)?)").find(filename) ?: return ""
        return match.groupValues[1]
    }

    fun androidLevel(version: String): Pair<String, Int> {
        val major = version.substringBefore('.').toIntOrNull() ?: 20
        return when (major) {
            18 -> "11" to 30
            19 -> if (version.startsWith("19.1")) "12.1" to 32 else "12" to 31
            20 -> "13" to 33
            21 -> "14" to 34
            22 -> "15" to 35
            23 -> "16" to 36
            24 -> "17" to 37
            else -> "13" to 33
        }
    }

    fun formatDate(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return ""
        return runCatching {
            Instant.ofEpochSecond(epochSeconds).atZone(ZoneOffset.UTC).toLocalDate().toString()
        }.getOrDefault("")
    }
}
