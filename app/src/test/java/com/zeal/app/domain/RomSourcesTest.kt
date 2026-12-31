package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RomSourcesTest {
    @Test
    fun `parses variants and versions from real Doze-off file names`() {
        assertThat(RomSourceParser.variantOf("crDroid-13.1-GSI_treble_arm64-ab-GAPPS-20261202.img.xz"))
            .isEqualTo(RomVariant.GAPPS)
        assertThat(RomSourceParser.variantOf("Evox-12.4-GSI_treble_arm64-ab-VANILLA-Official-20261201.img.xz"))
            .isEqualTo(RomVariant.VANILLA)
        assertThat(RomSourceParser.variantOf("RestlessOS-arm64-ab-17.0.0-202611021750-erofs.img.xz"))
            .isEqualTo(RomVariant.EROFS)
        assertThat(RomSourceParser.variantOf("gsi_gms_arm64-exp-CP4A.261205.010-16984108-9f271aa6.zip"))
            .isEqualTo(RomVariant.GAPPS)
        assertThat(RomSourceParser.versionOf("Infinity-X-4.3-GSI_treble_arm64-ab-GAPPS-Official-20261205.img.xz", "x"))
            .isEqualTo("4.3")
        assertThat(RomSourceParser.versionOf("Derpfest-17.0-GSI_treble_arm64-ab-GAPPS-20261204.img.xz", "x"))
            .isEqualTo("17.0")
        assertThat(RomSourceParser.versionOf("PixelOS-17.0-GSI_treble_arm64-ab-GAPPS-20261207.img.xz", "x"))
            .isEqualTo("17.0")
    }

    @Test
    fun `pairing rule matches GsiPairing sdk gap`() {
        // Equal API or one level newer in the same major decade can pair.
        assertThat(RomSourceParser.bootState(33, 33)).isEqualTo(RomBootState.PAIR_ON_PAPER)
        assertThat(RomSourceParser.bootState(34, 33)).isEqualTo(RomBootState.PAIR_ON_PAPER)
        assertThat(RomSourceParser.bootState(37, 37)).isEqualTo(RomBootState.PAIR_ON_PAPER)
        assertThat(RomSourceParser.bootState(38, 37)).isEqualTo(RomBootState.PAIR_ON_PAPER)
        // Android 16 GSIs are older than the API 37 vendor and too far above MAINLINE.
        assertThat(RomSourceParser.bootState(36, 37)).isEqualTo(RomBootState.NEEDS_VENDOR)
        assertThat(RomSourceParser.bootState(36, 33)).isEqualTo(RomBootState.NEEDS_VENDOR)
        assertThat(RomSourceParser.bootState(37, 33)).isEqualTo(RomBootState.NEEDS_VENDOR)
    }

    @Test
    fun `new webos vendor channel reports API 37 and is chosen for Android 17`() {
        assertThat(RomSourceParser.MAINLINE_VENDOR.apiLevel).isEqualTo(33)
        assertThat(RomSourceParser.WEBOS_VENDOR.apiLevel).isEqualTo(37)
        assertThat(RomSourceParser.availableVendor(37)).isEqualTo(RomSourceParser.WEBOS_VENDOR)
        assertThat(RomSourceParser.availableVendor(34)).isEqualTo(RomSourceParser.MAINLINE_VENDOR)
        assertThat(RomSourceParser.availableVendor(36)).isNull()
        assertThat(RomSourceParser.bootStateForAvailable(37)).isEqualTo(RomBootState.PAIR_ON_PAPER)
        assertThat(RomSourceParser.bootStateForAvailable(36)).isEqualTo(RomBootState.NEEDS_VENDOR)
        val note17 = RomSourceParser.compatibleNote(37, "Android 17")
        assertThat(note17).contains("API 37")
        assertThat(note17).contains("webOS-ports")
        assertThat(note17).contains("has not tested")
        val note16 = RomSourceParser.compatibleNote(36, "Android 16")
        assertThat(note16).contains("Cannot pair")
        assertThat(note16).contains("older than API 37")
    }

    @Test
    fun `webos waydroid pair source has real system and vendor metadata`() {
        val latest = RomSources.webosPairs.first()
        assertThat(latest.releaseDate).isEqualTo("2026-12-30")
        assertThat(latest.androidVersion).isEqualTo("17")
        assertThat(latest.apiLevel).isEqualTo(37)
        assertThat(latest.vendorApiLevel).isEqualTo(37)
        assertThat(latest.systemFilename)
            .isEqualTo("lineage-24.2-20261230-VANILLA-waydroid_arm64_only-system.zip")
        assertThat(latest.systemSizeBytes).isEqualTo(979428990L)
        assertThat(latest.systemSha256)
            .isEqualTo("a392027a986fec54f07190ad29732b0007b2299e889cf63f03b6422817551285")
        assertThat(latest.vendorFilename)
            .isEqualTo("lineage-24.2-20261230-waydroid_arm64_only-vendor.zip")
        assertThat(latest.vendorSizeBytes).isEqualTo(96217267L)
        assertThat(latest.vendorSha256)
            .isEqualTo("a994e01ff540608b07499ecd32f494c8f7d2219b1a21b82ed268d548500ea270")
        assertThat(RomSourceParser.isSha256(latest.systemSha256)).isTrue()
        assertThat(RomSourceParser.isSha256(latest.vendorSha256)).isTrue()
        assertThat(RomSourceParser.isDirectAsset(latest.systemUrl)).isTrue()
        assertThat(RomSourceParser.isDirectAsset(latest.vendorUrl)).isTrue()
        assertThat(latest.systemUrl.endsWith(latest.systemFilename)).isTrue()
        assertThat(latest.vendorUrl.endsWith(latest.vendorFilename)).isTrue()

        val r2 = RomSources.webosPairs.last()
        assertThat(r2.releaseDate).isEqualTo("2026-12-27")
        assertThat(r2.vendorSha256)
            .isEqualTo("f5b2c6fb0c60fdf7cb910d2c43e3367a4f5645f17c1a672be0a4b33c2d0eb7f5")

        val releases = WaydroidOta.webosReleases()
        assertThat(releases).hasSize(2)
        assertThat(releases.first().title).contains("24.2")
        assertThat(releases.first().androidVersion).isEqualTo("17")
        assertThat(releases.first().apiLevel).isEqualTo(37)
        assertThat(releases.first().vendorApiLevel).isEqualTo(37)
        assertThat(releases.first().vendorName).contains("webOS-ports")
        assertThat(releases.first().sourceName).contains("webOS-ports")
        assertThat(releases.first().vendor.sha256).isEqualTo(latest.vendorSha256)
        assertThat(releases.first().totalSizeBytes)
            .isEqualTo(latest.systemSizeBytes + latest.vendorSizeBytes)
    }

    @Test
    fun `catalogue has every confirmed ROM family and clean metadata`() {
        val ids = RomSources.groups.map { it.id }
        assertThat(ids).containsExactly(
            "crdroid", "evolutionx", "derpfest", "pixelos", "infinityx",
            "restlessos", "mikuui", "lineageosgsi", "aosp",
        ).inOrder()
        val all = RomSources.groups.flatMap { it.latest + it.older }
        assertThat(all).isNotEmpty()
        for (artifact in all) {
            assertThat(RomSourceParser.isSha256(artifact.sha256)).isTrue()
            assertThat(artifact.sizeBytes).isGreaterThan(0L)
            assertThat(RomSourceParser.isDirectAsset(artifact.url)).isTrue()
            assertThat(artifact.url.endsWith(artifact.filename) || artifact.url.endsWith("${artifact.filename}/download")).isTrue()
            assertThat(artifact.bootNote).isNotEmpty()
        }
        assertThat(all.any { it.romId == "lineageosgsi" && it.apiLevel == 34 }).isTrue()
        assertThat(all.filter { it.apiLevel == 37 && it.romId != "mikuui" }.all { it.bootState == RomBootState.PAIR_ON_PAPER }).isTrue()
        assertThat(all.filter { it.apiLevel == 36 }.all { it.bootState == RomBootState.NEEDS_VENDOR }).isTrue()
        assertThat(all.first { it.romId == "lineageosgsi" }.bootState).isEqualTo(RomBootState.PAIR_ON_PAPER)
        assertThat(all.first { it.romId == "mikuui" }.bootState).isEqualTo(RomBootState.NOT_SYSTEM_IMAGE)
        assertThat(all.first { it.romId == "crdroid" && it.apiLevel == 37 }.bootNote).contains("webOS-ports")
        assertThat(all.first { it.romId == "crdroid" && it.apiLevel == 36 }.bootNote).contains("Cannot pair")
    }
}
