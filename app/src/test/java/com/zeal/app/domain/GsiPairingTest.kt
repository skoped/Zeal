package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GsiPairingTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val manifest = GsiManifest(
        name = "AOSP GSI 13",
        androidVersion = "13",
        apiLevel = 33,
        abis = listOf("arm64-v8a"),
    )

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

    private fun systemProps(sdk: Int = 33, abi: String = "arm64-v8a", abilist: String = "arm64-v8a", abilist32: String = "") = """
        ro.product.cpu.abi=$abi
        ro.product.cpu.abilist=$abilist
        ro.product.cpu.abilist32=$abilist32
        ro.product.brand=google
        ro.build.version.sdk=$sdk
        ro.build.version.release=$sdk
        ro.build.fingerprint=google/gsiphr/gsiphr:$sdk/UP1A/1:userdebug/test-keys
    """.trimIndent()

    private fun file(name: String, text: String): File = File(tmp.root, name).apply {
        // Put the properties after some NUL block padding, like a real ext4 image.
        writeBytes(ByteArray(4096) + ("\n" + text + "\n").toByteArray())
    }

    private fun check(vendor: String = vendorProps, system: String = systemProps(), m: GsiManifest = manifest): PairingRecord =
        GsiPairing.check(m, file("system.img", system), file("vendor.img", vendor))

    @Test
    fun `equal api level passes and records the pairing`() {
        val record = check()
        assertThat(record.ruleset).isEqualTo(1)
        assertThat(record.rule).isEqualTo("equal-sdk")
        assertThat(record.gsiSdk).isEqualTo(33)
        assertThat(record.vendorSdk).isEqualTo(33)
        assertThat(record.gsiAbi).isEqualTo("arm64-v8a")
        assertThat(record.vendorAbi).isEqualTo("arm64-v8a")
        assertThat(record.vendorBrand).isEqualTo("waydroid")
        assertThat(record.vendorPlatform).isEqualTo("waydroid")
        assertThat(record.vendorVndk).isEqualTo("33")
        assertThat(record.gsiFingerprint).contains("gsiphr")
        assertThat(record.vendorFingerprint).startsWith("waydroid/")
    }

    @Test
    fun `API 37 webos vendor without ro vndk pairs with an API 37 GSI`() {
        val webosVendor = """
            ro.product.vendor.brand=waydroid
            ro.product.vendor.manufacturer=Waydroid
            ro.board.platform=waydroid
            ro.vendor.build.version.sdk=37
            ro.vendor.build.version.release=17
            ro.vendor.product.cpu.abilist=arm64-v8a
            ro.vendor.product.cpu.abilist32=
            ro.vendor.product.cpu.abi=arm64-v8a
            ro.vendor.build.fingerprint=google/tangorpro/tangorpro:16/BP4A.260205.001/14624666:user/release-keys
        """.trimIndent()
        val android17 = manifest.copy(name = "AOSP GSI 17", androidVersion = "17", apiLevel = 37)
        val record = GsiPairing.check(android17, file("system17.img", systemProps(sdk = 37)), file("vendor17.img", webosVendor))
        assertThat(record.rule).isEqualTo("equal-sdk")
        assertThat(record.gsiSdk).isEqualTo(37)
        assertThat(record.vendorSdk).isEqualTo(37)
        assertThat(record.vendorVndk).isEmpty()
        assertThat(record.vendorBrand).isEqualTo("waydroid")
    }

    @Test
    fun `an API 37 vendor refuses an older API 36 GSI`() {
        val webosVendor = """
            ro.product.vendor.brand=waydroid
            ro.product.vendor.manufacturer=Waydroid
            ro.board.platform=waydroid
            ro.vendor.build.version.sdk=37
            ro.vendor.build.version.release=17
            ro.vendor.product.cpu.abilist=arm64-v8a
            ro.vendor.product.cpu.abilist32=
            ro.vendor.product.cpu.abi=arm64-v8a
            ro.vendor.build.fingerprint=google/tangorpro/tangorpro:16/BP4A.260205.001/14624666:user/release-keys
        """.trimIndent()
        val android16 = manifest.copy(name = "GSI 16", androidVersion = "16", apiLevel = 36)
        val e = assertThrows(PairingException::class.java) {
            GsiPairing.check(android16, file("system16.img", systemProps(sdk = 36)), file("vendor17.img", webosVendor))
        }
        assertThat(e).hasMessageThat().contains("Incompatible API levels")
        assertThat(e).hasMessageThat().contains("API 37")
        assertThat(e).hasMessageThat().contains("API 36")
    }

    @Test
    fun `missing ro vndk on an older vendor is refused`() {
        val noVndk = vendorProps.lines().filterNot { it.startsWith("ro.vndk.version") }.joinToString("\n")
        val e = assertThrows(PairingException::class.java) { check(vendor = noVndk) }
        assertThat(e).hasMessageThat().contains("ro.vndk.version")
    }

    @Test
    fun `gsi one level newer with the same major passes`() {
        val record = check(system = systemProps(sdk = 34), m = manifest.copy(apiLevel = 34, androidVersion = "14"))
        assertThat(record.rule).isEqualTo("gsi-one-level-newer")
        assertThat(record.gsiSdk).isEqualTo(34)
        assertThat(record.vendorSdk).isEqualTo(33)
    }

    @Test
    fun `older gsi, two levels newer and different major are refused`() {
        val older = assertThrows(PairingException::class.java) {
            check(system = systemProps(sdk = 32), m = manifest.copy(apiLevel = 32))
        }
        assertThat(older).hasMessageThat().contains("Incompatible API levels")
        assertThat(older).hasMessageThat().contains("API 33")
        assertThat(older).hasMessageThat().contains("API 32")

        val twoNewer = assertThrows(PairingException::class.java) {
            check(system = systemProps(sdk = 35), m = manifest.copy(apiLevel = 35))
        }
        assertThat(twoNewer).hasMessageThat().contains("Incompatible API levels")

        val otherMajor = assertThrows(PairingException::class.java) {
            check(system = systemProps(sdk = 40), m = manifest.copy(apiLevel = 40))
        }
        assertThat(otherMajor).hasMessageThat().contains("Incompatible API levels")
    }

    @Test
    fun `manifest api level must match the system image`() {
        val e = assertThrows(PairingException::class.java) { check(m = manifest.copy(apiLevel = 34)) }
        assertThat(e).hasMessageThat().contains("manifest says API level 34")
        assertThat(e).hasMessageThat().contains("system image says API level 33")
    }

    @Test
    fun `only arm64 is accepted on both halves`() {
        val gsi32 = assertThrows(PairingException::class.java) {
            check(system = systemProps(abi = "armeabi-v7a", abilist = "armeabi-v7a,armeabi"))
        }
        assertThat(gsi32).hasMessageThat().contains("GSI system image is not arm64-v8a")

        val gsiMixed = assertThrows(PairingException::class.java) {
            check(system = systemProps(abilist = "arm64-v8a,armeabi-v7a", abilist32 = ""))
        }
        assertThat(gsiMixed).hasMessageThat().contains("not arm64 only")

        val vendor32 = assertThrows(PairingException::class.java) {
            check(vendor = vendorProps.replace("ro.vendor.product.cpu.abilist=arm64-v8a", "ro.vendor.product.cpu.abilist=armeabi-v7a"))
        }
        assertThat(vendor32).hasMessageThat().contains("vendor image is not arm64-v8a")

        val manifest32 = assertThrows(PairingException::class.java) {
            check(m = manifest.copy(abis = listOf("arm64-v8a", "armeabi-v7a")))
        }
        assertThat(manifest32).hasMessageThat().contains("Only arm64-v8a is supported")

        val noAbi = assertThrows(PairingException::class.java) {
            check(vendor = vendorProps.lines().filterNot { it.contains("abilist") || it.contains("cpu.abi") }.joinToString("\n"))
        }
        assertThat(noAbi).hasMessageThat().contains("Could not read the ABI from the vendor image")
    }

    @Test
    fun `a non-waydroid vendor or a non-mainline vendor is refused`() {
        val oemProps = vendorProps
            .replace("ro.product.vendor.brand=waydroid", "ro.product.vendor.brand=OnePlus")
            .replace("ro.product.vendor.manufacturer=Waydroid", "ro.product.vendor.manufacturer=OnePlus")
            .replace("fingerprint=waydroid/", "fingerprint=OnePlus/")
        val oem = assertThrows(PairingException::class.java) { check(vendor = oemProps) }
        assertThat(oem).hasMessageThat().contains("not a Waydroid MAINLINE-style vendor")

        val notMainline = assertThrows(PairingException::class.java) {
            check(vendor = vendorProps.replace("ro.vndk.version=33", "ro.vndk.version=32"))
        }
        assertThat(notMainline).hasMessageThat().contains("not a Waydroid MAINLINE-style vendor")
        assertThat(notMainline).hasMessageThat().contains("ro.vndk.version")
    }

    @Test
    fun `missing properties are refused with the property name`() {
        val noGsiSdk = assertThrows(PairingException::class.java) {
            check(system = systemProps().lines().filterNot { it.startsWith("ro.build.version.sdk") }.joinToString("\n"))
        }
        assertThat(noGsiSdk).hasMessageThat().contains("ro.build.version.sdk")

        val noVendorSdk = assertThrows(PairingException::class.java) {
            check(vendor = vendorProps.lines().filterNot { it.startsWith("ro.vendor.build.version.sdk") }.joinToString("\n"))
        }
        assertThat(noVendorSdk).hasMessageThat().contains("ro.vendor.build.version.sdk")
    }

    @Test
    fun `property scanner reads raw image bytes across chunk boundaries`() {
        val f = File(tmp.root, "raw.img")
        // 1 MiB of filler with one real property line and a stale comment line that must be ignored
        val filler = ByteArray(1024 * 1024) { 'x'.code.toByte() }
        val text = "\n# ro.build.version.sdk=99\nro.build.version.sdk=33\nro.product.cpu.abilist=arm64-v8a\n"
        f.writeBytes(filler + text.toByteArray())
        val props = ImagePropReader.readGsi(f)
        assertThat(props.sdk).isEqualTo(33)
        assertThat(props.abilist).containsExactly("arm64-v8a")
    }
}
