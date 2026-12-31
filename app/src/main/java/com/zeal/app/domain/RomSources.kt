package com.zeal.app.domain

// Real Android distribution sources checked in late December 2026.
// No entry is shown unless its URL, size and sha256 came from a fetched page/API.
enum class RomBootState {
    WAYDROID_ONE_TAP,
    PAIR_ON_PAPER,
    NEEDS_VENDOR,
    NOT_SYSTEM_IMAGE,
}

enum class RomVariant { GAPPS, VANILLA, EROFS, GMS, AOSP, OFFICIAL }

data class RomArtifact(
    val id: String,
    val romId: String,
    val romName: String,
    val version: String,
    val androidLabel: String,
    val apiLevel: Int,
    val releaseDate: String,
    val variant: String,
    val filename: String,
    val sizeBytes: Long,
    val sha256: String,
    val url: String,
    val sourceLabel: String,
    val bootState: RomBootState,
    val bootNote: String,
    val latest: Boolean = true,
)

data class RomGroup(
    val id: String,
    val name: String,
    val tagline: String,
    val latest: List<RomArtifact>,
    val older: List<RomArtifact> = emptyList(),
)

data class WaydroidPairSource(
    val id: String,
    val title: String,
    val version: String,
    val androidVersion: String,
    val apiLevel: Int,
    val releaseDate: String,
    val sourceName: String,
    val vendorName: String,
    val vendorApiLevel: Int,
    val systemFilename: String,
    val systemSizeBytes: Long,
    val systemSha256: String,
    val systemUrl: String,
    val vendorFilename: String,
    val vendorSizeBytes: Long,
    val vendorSha256: String,
    val vendorUrl: String,
)

data class WaydroidVendorChannel(
    val id: String,
    val label: String,
    val apiLevel: Int,
)

object RomSourceParser {
    const val MAINLINE_VENDOR_API = 33
    const val WEBOS_VENDOR_API = 37
    const val CURRENT_VENDOR_API = MAINLINE_VENDOR_API
    const val CURRENT_VENDOR_LABEL = "Waydroid MAINLINE Android 13 (API 33)"
    val MAINLINE_VENDOR = WaydroidVendorChannel("mainline", CURRENT_VENDOR_LABEL, MAINLINE_VENDOR_API)
    val WEBOS_VENDOR = WaydroidVendorChannel(
        "webos-24.2",
        "webOS-ports LineageOS 24.2 vendor (Android 17, API 37)",
        WEBOS_VENDOR_API,
    )
    val AVAILABLE_VENDORS = listOf(WEBOS_VENDOR, MAINLINE_VENDOR)

    fun variantOf(filename: String): RomVariant {
        val upper = filename.uppercase()
        return when {
            "GAPPS" in upper || "GMS" in upper -> RomVariant.GAPPS
            "VANILLA" in upper -> RomVariant.VANILLA
            "EROFS" in upper -> RomVariant.EROFS
            "OFFICIAL" in upper -> RomVariant.OFFICIAL
            else -> RomVariant.VANILLA
        }
    }

    fun versionOf(filename: String, fallback: String): String {
        val match = Regex("""(?i)(?:crdroid|evox|evolution[_-]?x|derpfest|pixelos|infinity[-_]?x)[-_]?([0-9]+(?:\.[0-9]+)*)""")
            .find(filename)
        return match?.groupValues?.getOrNull(1) ?: fallback
    }

    fun variantLabel(filename: String): String = when (variantOf(filename)) {
        RomVariant.GAPPS -> if ("GMS" in filename.uppercase()) "GMS" else "GAPPS"
        RomVariant.VANILLA -> "VANILLA"
        RomVariant.EROFS -> "EROFS"
        RomVariant.GMS -> "GMS"
        RomVariant.AOSP -> "AOSP"
        RomVariant.OFFICIAL -> "OFFICIAL"
    }

    // GsiPairing.check() allows equal SDK, or a GSI one API newer in the same major decade.
    fun bootState(apiLevel: Int, vendorApi: Int = CURRENT_VENDOR_API): RomBootState = when {
        apiLevel == vendorApi -> RomBootState.PAIR_ON_PAPER
        apiLevel == vendorApi + 1 && apiLevel / 10 == vendorApi / 10 -> RomBootState.PAIR_ON_PAPER
        else -> RomBootState.NEEDS_VENDOR
    }

    /** The available vendor that can pair with this GSI API level, if any. */
    fun availableVendor(apiLevel: Int): WaydroidVendorChannel? =
        AVAILABLE_VENDORS.firstOrNull { bootState(apiLevel, it.apiLevel) == RomBootState.PAIR_ON_PAPER }

    fun bootStateForAvailable(apiLevel: Int): RomBootState =
        if (availableVendor(apiLevel) != null) RomBootState.PAIR_ON_PAPER else RomBootState.NEEDS_VENDOR

    fun compatibleNote(apiLevel: Int, androidLabel: String): String {
        val vendor = availableVendor(apiLevel)
        if (vendor != null) {
            val relation = if (apiLevel == vendor.apiLevel) "the same API" else "one level newer in the same major"
            return "GSI API $apiLevel can pair with ${vendor.label} with $relation. " +
                "Zeal has not tested this build. Import the system image manually in the GSI box and test."
        }
        val high = AVAILABLE_VENDORS.maxByOrNull { it.apiLevel } ?: WEBOS_VENDOR
        val low = AVAILABLE_VENDORS.minByOrNull { it.apiLevel } ?: MAINLINE_VENDOR
        return "Cannot pair with an available Waydroid vendor yet. $androidLabel is API $apiLevel. " +
            "The newest vendor is ${high.label}; GsiPairing allows equal API or a GSI one level newer " +
            "(for example 37 and 38, or 33 and 34). API $apiLevel is older than API ${high.apiLevel} " +
            "and does not match ${low.label}. Download is for manual import only."
    }

    fun isSha256(value: String): Boolean = Regex("^[0-9a-f]{64}$").matches(value)

    fun isDirectAsset(url: String): Boolean =
        url.startsWith("https://") && (url.startsWith("https://github.com/") ||
            url.startsWith("https://sourceforge.net/projects/") ||
            url.startsWith("https://dl.google.com/"))
}

object RomSources {
    private const val NOTE_MIKU = "Not a raw system image. This is a flashable Miku UI zip, not a GSI .img. " +
        "Android 17 (API 37) matches the API 37 webOS-ports vendor, but this zip is not a raw system image. Download is for manual use only."

    val webosPairs: List<WaydroidPairSource> = listOf(
        WaydroidPairSource(
            id = "waydroid-webos-24.2-20261230",
            title = "LineageOS 24.2 (webOS-ports)",
            version = "24.2",
            androidVersion = "17",
            apiLevel = 37,
            releaseDate = "2026-12-30",
            sourceName = "webOS-ports waydroid-images",
            vendorName = "webOS-ports 24.2",
            vendorApiLevel = 37,
            systemFilename = "lineage-24.2-20261230-VANILLA-waydroid_arm64_only-system.zip",
            systemSizeBytes = 979428990,
            systemSha256 = "a392027a986fec54f07190ad29732b0007b2299e889cf63f03b6422817551285",
            systemUrl = "https://github.com/webOS-ports/waydroid-images/releases/download/lineage-24.2-20261230/lineage-24.2-20261230-VANILLA-waydroid_arm64_only-system.zip",
            vendorFilename = "lineage-24.2-20261230-waydroid_arm64_only-vendor.zip",
            vendorSizeBytes = 96217267,
            vendorSha256 = "a994e01ff540608b07499ecd32f494c8f7d2219b1a21b82ed268d548500ea270",
            vendorUrl = "https://github.com/webOS-ports/waydroid-images/releases/download/lineage-24.2-20261230/lineage-24.2-20261230-waydroid_arm64_only-vendor.zip",
        ),
        WaydroidPairSource(
            id = "waydroid-webos-24.2-20261227-r2",
            title = "LineageOS 24.2 (webOS-ports r2)",
            version = "24.2",
            androidVersion = "17",
            apiLevel = 37,
            releaseDate = "2026-12-27",
            sourceName = "webOS-ports waydroid-images",
            vendorName = "webOS-ports 24.2",
            vendorApiLevel = 37,
            systemFilename = "lineage-24.2-20261227-r2-VANILLA-waydroid_arm64_only-system.zip",
            systemSizeBytes = 979361451,
            systemSha256 = "e7fec148cb33240bbd513646e9c81f3447befc3a69b92b3174821af2a79f3767",
            systemUrl = "https://github.com/webOS-ports/waydroid-images/releases/download/lineage-24.2-20261227-r2/lineage-24.2-20261227-r2-VANILLA-waydroid_arm64_only-system.zip",
            vendorFilename = "lineage-24.2-20261227-r2-waydroid_arm64_only-vendor.zip",
            vendorSizeBytes = 96216150,
            vendorSha256 = "f5b2c6fb0c60fdf7cb910d2c43e3367a4f5645f17c1a672be0a4b33c2d0eb7f5",
            vendorUrl = "https://github.com/webOS-ports/waydroid-images/releases/download/lineage-24.2-20261227-r2/lineage-24.2-20261227-r2-waydroid_arm64_only-vendor.zip",
        ),
    )

    private fun app(
        romId: String,
        romName: String,
        id: String,
        version: String,
        android: String,
        api: Int,
        date: String,
        variant: String,
        file: String,
        size: Long,
        sha: String,
        url: String,
        source: String,
        note: String? = null,
        latest: Boolean = true,
    ): RomArtifact {
        val miku = file.endsWith(".zip") && romId == "mikuui"
        val aosp = romId == "aosp"
        val bootState = if (miku) RomBootState.NOT_SYSTEM_IMAGE else RomSourceParser.bootStateForAvailable(api)
        val bootNote = note ?: if (aosp) {
            RomSourceParser.compatibleNote(api, android) +
                " Google's licence limits these GSI builds to app testing. Download is for manual import only."
        } else if (miku) {
            NOTE_MIKU
        } else {
            RomSourceParser.compatibleNote(api, android)
        }
        return RomArtifact(
            id = "$romId-$id",
            romId = romId,
            romName = romName,
            version = version,
            androidLabel = android,
            apiLevel = api,
            releaseDate = date,
            variant = variant,
            filename = file,
            sizeBytes = size,
            sha256 = sha,
            url = url,
            sourceLabel = source,
            bootState = bootState,
            bootNote = bootNote,
            latest = latest,
        )
    }

    val groups: List<RomGroup> = listOf(
        RomGroup(
            id = "crdroid",
            name = "crDroid",
            tagline = "Doze-off GitHub GSIs · arm64-ab",
            latest = listOf(
                app(
                    "crdroid", "crDroid", "13.1-gapps", "13.1", "Android 17", 37, "2026-12-02", "GAPPS",
                    "crDroid-13.1-GSI_treble_arm64-ab-GAPPS-20261202.img.xz", 1263244696,
                    "308ca0628e80a731bda1f1528efe773c615f5b0ade14e3938a958f5262be9813",
                    "https://github.com/Doze-off/crdroid_gsi_treble/releases/download/2026-12-02/crDroid-13.1-GSI_treble_arm64-ab-GAPPS-20261202.img.xz",
                    "Doze-off/crdroid_gsi_treble · 2026-12-02",
                ),
                app(
                    "crdroid", "crDroid", "13.1-vanilla", "13.1", "Android 17", 37, "2026-12-02", "VANILLA",
                    "crDroid-13.1-GSI_treble_arm64-ab-VANILLA-20261202.img.xz", 957622288,
                    "3802ef2a6a56170e07afc0cd092d1492f81e5aa5e99c63c242ccfcae32267b7c",
                    "https://github.com/Doze-off/crdroid_gsi_treble/releases/download/2026-12-02/crDroid-13.1-GSI_treble_arm64-ab-VANILLA-20261202.img.xz",
                    "Doze-off/crdroid_gsi_treble · 2026-12-02",
                ),
            ),
            older = listOf(
                app(
                    "crdroid", "crDroid", "12.12-gapps", "12.12", "Android 16", 36, "2026-09-22", "GAPPS",
                    "crDroid-12.12-GSI_treble_arm64-ab-GAPPS-20260922.img.xz", 1166993320,
                    "a47b6e8396967513cec2618336fa865912319e4d9dac22ca647ee6431661e20d",
                    "https://github.com/Doze-off/crdroid_gsi_treble/releases/download/2026-09-22/crDroid-12.12-GSI_treble_arm64-ab-GAPPS-20260922.img.xz",
                    "Doze-off/crdroid_gsi_treble · 2026-09-22", latest = false,
                ),
                app(
                    "crdroid", "crDroid", "12.12-vanilla", "12.12", "Android 16", 36, "2026-09-22", "VANILLA",
                    "crDroid-12.12-GSI_treble_arm64-ab-VANILLA-20260922.img.xz", 974151100,
                    "b0797c0c93b7fbfbae4cec0e7440fd6f0527abbbc891cc57ac186445d5ef5871",
                    "https://github.com/Doze-off/crdroid_gsi_treble/releases/download/2026-09-22/crDroid-12.12-GSI_treble_arm64-ab-VANILLA-20260922.img.xz",
                    "Doze-off/crdroid_gsi_treble · 2026-09-22", latest = false,
                ),
            ),
        ),
        RomGroup(
            id = "evolutionx",
            name = "Evolution X",
            tagline = "Doze-off GitHub GSIs · arm64-ab",
            latest = listOf(
                app(
                    "evolutionx", "Evolution X", "12.4-gapps", "12.4", "Android 17", 37, "2026-12-01", "GAPPS",
                    "Evox-12.4-GSI_treble_arm64-ab-GAPPS-Official-20261201.img.xz", 1539954492,
                    "97807d3ad821df5fd0c1ba3c67402d4e5de3fdcf4afb230f7b2ab2906d4df821",
                    "https://github.com/Doze-off/EvoX_treble/releases/download/2026-12-01/Evox-12.4-GSI_treble_arm64-ab-GAPPS-Official-20261201.img.xz",
                    "Doze-off/EvoX_treble · 2026-12-01",
                ),
                app(
                    "evolutionx", "Evolution X", "12.4-vanilla", "12.4", "Android 17", 37, "2026-12-01", "VANILLA",
                    "Evox-12.4-GSI_treble_arm64-ab-VANILLA-Official-20261201.img.xz", 1030358452,
                    "897cd88fcf1aed1d91f0c0210ffc883e429076fa876637a9ad9aaf4ccea9705e",
                    "https://github.com/Doze-off/EvoX_treble/releases/download/2026-12-01/Evox-12.4-GSI_treble_arm64-ab-VANILLA-Official-20261201.img.xz",
                    "Doze-off/EvoX_treble · 2026-12-01",
                ),
            ),
            older = listOf(
                app(
                    "evolutionx", "Evolution X", "11.11-gapps", "11.11", "Android 16", 36, "2026-09-20", "GAPPS",
                    "EvoX-11.11-GSI_treble_arm64-ab-GAPPS-20260920.img.xz", 1537972692,
                    "a538369f62d3f7779a7c9b1cc503f9dc776b50ef114d8e77a87afd96088e70a3",
                    "https://github.com/Doze-off/EvoX_treble/releases/download/2026-09-20/EvoX-11.11-GSI_treble_arm64-ab-GAPPS-20260920.img.xz",
                    "Doze-off/EvoX_treble · 2026-09-20", latest = false,
                ),
                app(
                    "evolutionx", "Evolution X", "11.11-vanilla", "11.11", "Android 16", 36, "2026-09-20", "VANILLA",
                    "EvoX-11.11-GSI_treble_arm64-ab-VANILLA-20260920.img.xz", 1160507536,
                    "f3f8bc5a3863ebb40aafff4adcd242df1f30627eded88cb9d1688affd8353705",
                    "https://github.com/Doze-off/EvoX_treble/releases/download/2026-09-20/EvoX-11.11-GSI_treble_arm64-ab-VANILLA-20260920.img.xz",
                    "Doze-off/EvoX_treble · 2026-09-20", latest = false,
                ),
            ),
        ),
        RomGroup(
            id = "derpfest",
            name = "DerpFest",
            tagline = "Doze-off GitHub GSIs · arm64-ab",
            latest = listOf(
                app(
                    "derpfest", "DerpFest", "17.0-gapps", "17.0", "Android 17", 37, "2026-12-04", "GAPPS",
                    "Derpfest-17.0-GSI_treble_arm64-ab-GAPPS-20261204.img.xz", 1850960188,
                    "1d7898a88d0ffed1fc8508eeef57399a429a011405ce92c8ddb14f6e67aefd3f",
                    "https://github.com/Doze-off/Derpfest_treble/releases/download/2026-12-04/Derpfest-17.0-GSI_treble_arm64-ab-GAPPS-20261204.img.xz",
                    "Doze-off/Derpfest_treble · 2026-12-04",
                ),
            ),
            older = listOf(
                app(
                    "derpfest", "DerpFest", "16.2-gapps", "16.2", "Android 16", 36, "2026-07-19", "GAPPS",
                    "Derpfest-16.2-GSI_treble_arm64-ab-GAPPS-Official-20260719.img.xz", 1703385244,
                    "fa3fa6b463a2caeec319d30dacab052e00270e16aafb1ec6edd1906eaaf79ce0",
                    "https://github.com/Doze-off/Derpfest_treble/releases/download/2026-07-19/Derpfest-16.2-GSI_treble_arm64-ab-GAPPS-Official-20260719.img.xz",
                    "Doze-off/Derpfest_treble · 2026-07-19", latest = false,
                ),
            ),
        ),
        RomGroup(
            id = "pixelos",
            name = "PixelOS",
            tagline = "Doze-off GitHub GSIs · arm64-ab",
            latest = listOf(
                app(
                    "pixelos", "PixelOS", "17.0-gapps", "17.0 QPR2", "Android 17", 37, "2026-12-07", "GAPPS",
                    "PixelOS-17.0-GSI_treble_arm64-ab-GAPPS-20261207.img.xz", 1609315520,
                    "0cc780160506b009350428ea2d252e7e0001c282ce8ec9b249fd5918d8450bbc",
                    "https://github.com/Doze-off/PixelOS_GSI_treble/releases/download/2026-12-07/PixelOS-17.0-GSI_treble_arm64-ab-GAPPS-20261207.img.xz",
                    "Doze-off/PixelOS_GSI_treble · 2026-12-07",
                ),
            ),
            older = listOf(
                app(
                    "pixelos", "PixelOS", "16.2-gapps", "16.2", "Android 16", 36, "2026-06-28", "GAPPS",
                    "PixelOS-16.2-GSI_treble_arm64-ab-20260628.img.xz", 1443102408,
                    "d159c206695722765de147ec59de10c1c2d130e218aa034fb40f4f6fd3727752",
                    "https://github.com/Doze-off/PixelOS_GSI_treble/releases/download/2026-06-28/PixelOS-16.2-GSI_treble_arm64-ab-20260628.img.xz",
                    "Doze-off/PixelOS_GSI_treble · 2026-06-28", latest = false,
                ),
            ),
        ),
        RomGroup(
            id = "infinityx",
            name = "Project Infinity X",
            tagline = "Doze-off GitHub GSIs · arm64-ab",
            latest = listOf(
                app(
                    "infinityx", "Project Infinity X", "4.3-gapps", "4.3", "Android 17", 37, "2026-12-05", "GAPPS",
                    "Infinity-X-4.3-GSI_treble_arm64-ab-GAPPS-Official-20261205.img.xz", 1650832352,
                    "bd06004021ae548233bde79b4522d1516cb7af6619dec6be6d8f9cf5cc8a9072",
                    "https://github.com/Doze-off/ProjectInfinity-X_gsi/releases/download/2026-12-05/Infinity-X-4.3-GSI_treble_arm64-ab-GAPPS-Official-20261205.img.xz",
                    "Doze-off/ProjectInfinity-X_gsi · 2026-12-05",
                ),
                app(
                    "infinityx", "Project Infinity X", "4.3-vanilla", "4.3", "Android 17", 37, "2026-12-05", "VANILLA",
                    "Infinity-X-4.3-GSI_treble_arm64-ab-VANILLA-Official-20261205.img.xz", 1035070792,
                    "0a3f6398577128cdbe0bb0d06227daa6ab388bb1b65065e6ecb57f43b7e82648",
                    "https://github.com/Doze-off/ProjectInfinity-X_gsi/releases/download/2026-12-05/Infinity-X-4.3-GSI_treble_arm64-ab-VANILLA-Official-20261205.img.xz",
                    "Doze-off/ProjectInfinity-X_gsi · 2026-12-05",
                ),
            ),
            older = listOf(
                app(
                    "infinityx", "Project Infinity X", "4.2-gapps", "4.2", "Android 17", 37, "2026-11-27", "GAPPS",
                    "Infinity-X-4.2-GSI_treble_arm64-ab-GAPPS-Official-20261127.img.xz", 1800465400,
                    "c4d9bc81cc6ba03e0395f3959c3aadd0f2ae0297b93544f01523e3f94a6db696",
                    "https://github.com/Doze-off/ProjectInfinity-X_gsi/releases/download/2026-11-27/Infinity-X-4.2-GSI_treble_arm64-ab-GAPPS-Official-20261127.img.xz",
                    "Doze-off/ProjectInfinity-X_gsi · 2026-11-27", latest = false,
                ),
                app(
                    "infinityx", "Project Infinity X", "4.2-vanilla", "4.2", "Android 17", 37, "2026-11-27", "VANILLA",
                    "Infinity-X-4.2-GSI_treble_arm64-ab-VANILLA-Official-20261127.img.xz", 1154574588,
                    "15567d4dd1892339993030518d6ea9076a9d5b26513d6574085dd173bb6e79c7",
                    "https://github.com/Doze-off/ProjectInfinity-X_gsi/releases/download/2026-11-27/Infinity-X-4.2-GSI_treble_arm64-ab-VANILLA-Official-20261127.img.xz",
                    "Doze-off/ProjectInfinity-X_gsi · 2026-11-27", latest = false,
                ),
                app(
                    "infinityx", "Project Infinity X", "3.12-gapps", "3.12", "Android 16", 36, "2026-09-20", "GAPPS",
                    "Infinity-X-3.12-GSI_treble_arm64-ab-GAPPS-Official-20260920.img.xz", 1272085716,
                    "18e9d0807b42cdd0f35e52f4f0dd5782e65f7dd52ae150e61b54fa1106ffa233",
                    "https://github.com/Doze-off/ProjectInfinity-X_gsi/releases/download/2026-09-20/Infinity-X-3.12-GSI_treble_arm64-ab-GAPPS-Official-20260920.img.xz",
                    "Doze-off/ProjectInfinity-X_gsi · 2026-09-20", latest = false,
                ),
            ),
        ),
        RomGroup(
            id = "restlessos",
            name = "RestlessOS",
            tagline = "cawilliamson/treble_restlessos · GrapheneOS based",
            latest = listOf(
                app(
                    "restlessos", "RestlessOS", "17.0.0-ext4", "17.0.0", "Android 17", 37, "2026-11-02", "ext4",
                    "RestlessOS-arm64-ab-17.0.0-202611021750.img.xz", 942916716,
                    "321e4834585876c3f4e78a93f5ea2176046958cf0292aec3ffc09936f237e81a",
                    "https://github.com/cawilliamson/treble_restlessos/releases/download/17.0.0-202611021750/RestlessOS-arm64-ab-17.0.0-202611021750.img.xz",
                    "cawilliamson/treble_restlessos · 2026-11-02",
                ),
                app(
                    "restlessos", "RestlessOS", "17.0.0-erofs", "17.0.0", "Android 17", 37, "2026-11-02", "EROFS",
                    "RestlessOS-arm64-ab-17.0.0-202611021750-erofs.img.xz", 1136435720,
                    "5a84c01a53f73ce3281412663147e3c0d653dc03bfb9b838d68dea4e00ef8bbf",
                    "https://github.com/cawilliamson/treble_restlessos/releases/download/17.0.0-202611021750/RestlessOS-arm64-ab-17.0.0-202611021750-erofs.img.xz",
                    "cawilliamson/treble_restlessos · 2026-11-02",
                ),
            ),
            older = listOf(
                app(
                    "restlessos", "RestlessOS", "17.0.0-10280533", "17.0.0", "Android 17", 37, "2026-10-28", "ext4",
                    "RestlessOS-arm64-ab-17.0.0-202610280533.img.xz", 932829036,
                    "606891ee74f005b4f55e2cf09467987d971e5d397770d3f1c1f3dc8349a64fc8",
                    "https://github.com/cawilliamson/treble_restlessos/releases/download/17.0.0-202610280533/RestlessOS-arm64-ab-17.0.0-202610280533.img.xz",
                    "cawilliamson/treble_restlessos · 2026-10-28", latest = false,
                ),
            ),
        ),
        RomGroup(
            id = "mikuui",
            name = "Miku UI",
            tagline = "SourceForge divarelease · Cinderella",
            latest = listOf(
                app(
                    "mikuui", "Miku UI", "cinderella-b1", "Cinderella B1 (zeekr)", "Android 17", 37, "2026-12-30", "GAPPS",
                    "MikuUI-Cinderella-zeekr-261230-GAPPS-OFFICIAL.zip", 2006336218,
                    "c27b7bc96f48ce4dc39f21ba7d510ad89d33147b9b4167097bdba7d953751d9f",
                    "https://sourceforge.net/projects/divarelease/files/zeekr_Cinderella_B1/MikuUI-Cinderella-zeekr-261230-GAPPS-OFFICIAL.zip/download",
                    "SourceForge divarelease · 2026-12-30",
                ),
            ),
        ),
        RomGroup(
            id = "lineageosgsi",
            name = "LineageOS GSI",
            tagline = "AndyYan SourceForge builds · arm64",
            latest = listOf(
                app(
                    "lineageosgsi", "LineageOS GSI", "21-vn", "21.0", "Android 14", 34, "2026-12-22", "VANILLA (vN)",
                    "lineage-21.0-20261219-UNOFFICIAL-gsi_arm64_vN.img.gz", 1352115466,
                    "b6191c16d5a93d521e8e4c3b708beb8d510269e38bb082678ffd8ea30e4cc9cd",
                    "https://sourceforge.net/projects/andyyan-gsi/files/lineage-21-pre-qpr2-light/lineage-21.0-20261219-UNOFFICIAL-gsi_arm64_vN.img.gz/download",
                    "SourceForge andyyan-gsi · 2026-12-22",
                ),
            ),
        ),
        RomGroup(
            id = "aosp",
            name = "Google AOSP GSI",
            tagline = "dl.google.com · Android 17 QPR2 (app testing only)",
            latest = listOf(
                app(
                    "aosp", "Google AOSP GSI", "17-qpr2-gms", "17 QPR2 CP4A.261205.010", "Android 17", 37, "2026-12-08", "GMS",
                    "gsi_gms_arm64-exp-CP4A.261205.010-16984108-9f271aa6.zip", 2096156430,
                    "9f271aa6c28a52dcf7a47508a00edfe7cd14af0e6d4a84200f2c7140194d8c39",
                    "https://dl.google.com/developers/android/cinnamonbun/images/gsi/gsi_gms_arm64-exp-CP4A.261205.010-16984108-9f271aa6.zip",
                    "Google Android GSI releases · 2026-12-08",
                ),
                app(
                    "aosp", "Google AOSP GSI", "17-qpr2-aosp", "17 QPR2 CP4A.261205.010", "Android 17", 37, "2026-12-08", "AOSP",
                    "aosp_arm64-exp-CP4A.261205.010-16984108-d7a143cd.zip", 1178101475,
                    "d7a143cd766466469078c68bad82ab4e97d0276b4c6da5059875692108ce98db",
                    "https://dl.google.com/developers/android/cinnamonbun/images/gsi/aosp_arm64-exp-CP4A.261205.010-16984108-d7a143cd.zip",
                    "Google Android GSI releases · 2026-12-08",
                ),
            ),
        ),
    )
}
