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
        // Android 16 and 17 GSIs are too far ahead of the API 33 Waydroid vendor.
        assertThat(RomSourceParser.bootState(36, 33)).isEqualTo(RomBootState.NEEDS_VENDOR)
        assertThat(RomSourceParser.bootState(37, 33)).isEqualTo(RomBootState.NEEDS_VENDOR)
        assertThat(RomSourceParser.bootNote(37, "Android 17")).contains("Needs a newer Waydroid vendor")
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
        assertThat(all.filter { it.apiLevel >= 36 }.all { it.bootState != RomBootState.PAIR_ON_PAPER }).isTrue()
        assertThat(all.first { it.romId == "lineageosgsi" }.bootState).isEqualTo(RomBootState.PAIR_ON_PAPER)
        assertThat(all.first { it.romId == "mikuui" }.bootState).isEqualTo(RomBootState.NOT_SYSTEM_IMAGE)
    }
}
