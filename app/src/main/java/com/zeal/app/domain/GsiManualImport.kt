package com.zeal.app.domain

import java.io.InputStream
import org.tukaani.xz.XZInputStream

object XzImages {
    fun looksCompressed(name: String): Boolean = name.lowercase().endsWith(".xz")

    fun open(input: InputStream): InputStream = XZInputStream(input)
}

data class GsiVendorChoice(
    val id: String,
    val label: String,
    val apiLevel: Int,
    val filename: String,
    val sourceName: String,
    val url: String? = null,
    val sizeBytes: Long? = null,
    val sha256: String? = null,
)

object GsiVendorChooser {
    fun webos(): GsiVendorChoice {
        val pair = RomSources.webosPairs.first()
        return GsiVendorChoice(
            id = "webos-24.2",
            label = "webOS-ports LineageOS 24.2 vendor (API 37)",
            apiLevel = pair.vendorApiLevel,
            filename = pair.vendorFilename,
            sourceName = pair.sourceName,
            url = pair.vendorUrl,
            sizeBytes = pair.vendorSizeBytes,
            sha256 = pair.vendorSha256,
        )
    }

    fun mainline(): GsiVendorChoice = GsiVendorChoice(
        id = "mainline",
        label = "Waydroid MAINLINE vendor (API 33)",
        apiLevel = RomSourceParser.MAINLINE_VENDOR_API,
        filename = "vendor-mainline.zip",
        sourceName = "Waydroid OTA MAINLINE manifest",
        url = WaydroidOta.VENDOR_OTA_URL,
    )

    /** Uses the same API pairing rule as GsiPairing.check(). */
    fun forApi(api: Int?): GsiVendorChoice? {
        if (api == null) return null
        return when (RomSourceParser.availableVendor(api)?.id) {
            RomSourceParser.WEBOS_VENDOR.id -> webos()
            RomSourceParser.MAINLINE_VENDOR.id -> mainline()
            else -> null
        }
    }

    fun autoNote(api: Int?): String {
        if (api == null) return "On by default. Type the API level to see which Waydroid vendor Zeal will fetch."
        val choice = forApi(api)
        if (choice != null) {
            return "On by default. Uses the ${choice.label} with its known size and SHA-256 check."
        }
        return "No available vendor can pair with API $api. Android 16 (API 36) is older than the API 37 " +
            "webOS-ports vendor. Turn this off or pick a vendor image."
    }
}
