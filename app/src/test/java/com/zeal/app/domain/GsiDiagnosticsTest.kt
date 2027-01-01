package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GsiDiagnosticsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val manifest = VromManifest.parse(
        """
        {
          "kind": "gsi",
          "displayName": "AOSP GSI 13",
          "androidVersion": "13",
          "apiLevel": 33,
          "supportedAbis": ["arm64-v8a"],
          "sha256": { "system.img": "aaa111", "vendor.img": "bbb222" },
          "pairing": {
            "rule": "equal-sdk",
            "gsiSdk": 33,
            "gsiAbi": "arm64-v8a",
            "gsiFingerprint": "google/gsiphr/gsiphr:33/UP1A/1:userdebug/test-keys",
            "vendorSdk": 33,
            "vendorAbi": "arm64-v8a",
            "vendorFingerprint": "waydroid/lineage_waydroid_arm64_only/waydroid_arm64_only:13/TQ3A/1:userdebug/test-keys"
          }
        }
        """.trimIndent(),
    )

    @Test
    fun `parses the pairing record from manifest json`() {
        assertThat(manifest.isGsi).isTrue()
        assertThat(manifest.apiLevel).isEqualTo(33)
        assertThat(manifest.pairing).isNotNull()
        assertThat(manifest.pairing!!.rule).isEqualTo("equal-sdk")
        assertThat(manifest.pairing!!.vendorSdk).isEqualTo(33)
        assertThat(manifest.sha256.getValue("vendor.img")).isEqualTo("bbb222")
    }

    @Test
    fun `report has version, hashes, api levels, abi, free space and log`() {
        val report = GsiDiagnostics.build(
            manifest = manifest,
            instanceDir = File(tmp.root, "inst-1"),
            appVersion = "1.0 (7)",
            diagText = "Engine: rootless (tawcroot)\nError: Stage failed (prepare rootfs): boom",
            freeBytes = 512L * 1024 * 1024,
        )
        assertThat(report).contains("App version: 1.0 (7)")
        assertThat(report).contains("Engine: rootless (tawcroot)")
        assertThat(report).contains("System image: sha256 aaa111")
        assertThat(report).contains("Vendor image: sha256 bbb222")
        assertThat(report).contains("Vendor API level: 33")
        assertThat(report).contains("GSI API level: 33")
        assertThat(report).contains("ABI: GSI arm64-v8a, vendor arm64-v8a")
        assertThat(report).contains("Pairing rule: equal-sdk")
        assertThat(report).contains("Free space: 512 MB")
        assertThat(report).contains("Stage failed (prepare rootfs): boom")
    }

    @Test
    fun `unpaired gsi report says so`() {
        val unpaired = VromManifest.parse("""{"kind":"gsi","apiLevel":33,"supportedAbis":["arm64-v8a"],"sha256":{"system.img":"aaa"}}""")
        val report = GsiDiagnostics.build(unpaired, File(tmp.root, "inst-2"), "1.0", "", 10L * 1024 * 1024)
        assertThat(report).contains("Vendor image: not paired")
        assertThat(report).contains("Pairing rule: none (unpaired)")
        assertThat(report).contains("No engine log yet")
    }

    @Test
    fun `host note explains blocked namespaces and missing binderfs without asking for root`() {
        val note = RootlessHostNote.fromReport(
            "uid=10776\nunshare=0\nprivate_mounts=0\nunshare_errno=1\nmount_errno=0\nbinderfs=0\n",
        )
        assertThat(note).contains("unshare EPERM")
        assertThat(note).contains("binderfs")
        assertThat(note).contains("no setting or root")
    }

    @Test
    fun `host note is absent when host probe is normal`() {
        assertThat(RootlessHostNote.fromReport("unshare=1\nunshare_errno=0\nbinderfs=1\n")).isNull()
    }

    @Test
    fun `host note stays on init failures only, not GPU aborts`() {
        val note = RootlessHostNote.NOTE_BOTH
        val gpu = "Stage failed (GPU): the GPU server aborted with SIGABRT (exit 134, signal 6). Open diagnostics and copy the full log for the developer."
        assertThat(RootlessHostNote.appliesToFailure(gpu)).isFalse()
        assertThat(RootlessHostNote.withHostNote(gpu, note)).isEqualTo(gpu)
        val init = "Stage failed (init): Android stopped (init exited with 139)"
        assertThat(RootlessHostNote.appliesToFailure(init)).isTrue()
        assertThat(RootlessHostNote.withHostNote(init, note)).isEqualTo("$init\n\n$note")
    }
}
