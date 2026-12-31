package com.zeal.app.domain

import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.serialization.Serializable

// A vendor pairing that passed the rules. It is stored as the "pairing"
// object in a GSI .vrom manifest.json, so the start path can tell a checked
// pair from a box whose halves were only stored together.
@Serializable
data class PairingRecord(
    val ruleset: Int = 1,
    val rule: String,
    val gsiSdk: Int,
    val gsiRelease: String = "",
    val gsiAbi: String = "",
    val gsiFingerprint: String = "",
    val vendorSdk: Int,
    val vendorRelease: String = "",
    val vendorAbi: String = "",
    val vendorFingerprint: String = "",
    val vendorBrand: String = "",
    val vendorPlatform: String = "",
    val vendorVndk: String = "",
    val bootTested: Boolean = false,
)

class PairingException(message: String) : IOException(message)

// What the pairing rules read from one image. Empty or null means the image
// did not contain that property.
data class GsiImageProps(
    val sdk: Int? = null,
    val release: String = "",
    val abi: String = "",
    val abilist: List<String> = emptyList(),
    val abilist32: List<String> = emptyList(),
    val fingerprint: String = "",
    val brand: String = "",
    val manufacturer: String = "",
    val platform: String = "",
    val vndk: String = "",
)

// Reads build.prop style properties straight from raw ext4 image bytes.
// build.prop is an uncompressed text file on ext4, so scanning the image in
// chunks finds its lines without needing an ext4 parser. Sparse images must
// be expanded first (the GSI importer stores expanded images).
object ImagePropReader {
    private val WANTED = listOf(
        "ro.build.version.sdk",
        "ro.vendor.build.version.sdk",
        "ro.build.version.release",
        "ro.vendor.build.version.release",
        "ro.product.cpu.abi",
        "ro.vendor.product.cpu.abi",
        "ro.product.cpu.abilist",
        "ro.vendor.product.cpu.abilist",
        "ro.product.cpu.abilist32",
        "ro.vendor.product.cpu.abilist32",
        "ro.build.fingerprint",
        "ro.vendor.build.fingerprint",
        "ro.system.build.fingerprint",
        "ro.product.brand",
        "ro.product.vendor.brand",
        "ro.product.manufacturer",
        "ro.product.vendor.manufacturer",
        "ro.board.platform",
        "ro.vndk.version",
    )

    fun read(file: File): Map<String, String> = file.inputStream().buffered(BUFFER).use { read(it) }

    fun read(input: InputStream): Map<String, String> {
        val found = LinkedHashMap<String, String>()
        val buf = ByteArray(CHUNK)
        var carry = ByteArray(0)
        fun consume(line: ByteArray) {
            var start = 0
            var end = line.size
            fun isPad(b: Byte) = b == 0.toByte() || b == '\r'.code.toByte() || b == ' '.code.toByte() || b == '\t'.code.toByte()
            // ext4 block padding before a file can leave NULs in front of a line
            while (start < end && isPad(line[start])) start++
            while (end > start && isPad(line[end - 1])) end--
            // commented out property lines must not count
            if (start >= end || line[start] == '#'.code.toByte() || !isKeyChar(line[start])) return
            var eq = start
            while (eq < end && line[eq] != '='.code.toByte()) {
                if (!isKeyChar(line[eq])) return
                eq++
            }
            if (eq >= end) return
            val key = String(line, start, eq - start, Charsets.US_ASCII)
            if (key !in WANTED) return
            if (found.containsKey(key)) return
            var valueEnd = eq + 1
            while (valueEnd < end && line[valueEnd] != 0.toByte()) valueEnd++
            val value = String(line, eq + 1, valueEnd - eq - 1, Charsets.UTF_8).trim()
            if (value.isNotEmpty() || key.endsWith("abilist32")) found[key] = value
        }
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            val window = if (carry.isEmpty()) buf.copyOf(n) else carry + buf.copyOf(n)
            var pos = 0
            var lineStart = 0
            while (pos < window.size) {
                if (window[pos] == '\n'.code.toByte()) {
                    consume(window.copyOfRange(lineStart, pos))
                    lineStart = pos + 1
                }
                pos++
            }
            carry = window.copyOfRange(lineStart, window.size)
            if (carry.size > MAX_LINE) carry = carry.copyOfRange(carry.size - MAX_LINE, carry.size)
        }
        if (carry.isNotEmpty()) consume(carry)
        return found
    }

    private fun isKeyChar(b: Byte): Boolean {
        val c = b.toInt() and 0xFF
        return c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
            c == '.'.code || c == '_'.code || c == '-'.code
    }

    private const val CHUNK = 1024 * 1024
    private const val MAX_LINE = 4096
    private const val BUFFER = 64 * 1024

    fun props(map: Map<String, String>): GsiImageProps {
        fun get(key: String) = map[key].orEmpty()
        fun sdkOf(key: String): Int? = map[key]?.trim()?.toIntOrNull()
        val gsi = map["ro.build.version.sdk"] != null
        val prefix = if (gsi) "ro." else "ro.vendor."
        val sdk = sdkOf(if (gsi) "ro.build.version.sdk" else "ro.vendor.build.version.sdk")
        val abilist = splitList(map[prefix + "product.cpu.abilist"].orEmpty())
        val abi = get(prefix + "product.cpu.abi").ifEmpty { abilist.firstOrNull().orEmpty() }
        val release = get(prefix + "build.version.release")
        val fingerprint = get(prefix + "build.fingerprint").ifEmpty { get("ro.system.build.fingerprint") }
        val brand = get(prefix + "product.brand").ifEmpty { get("ro.product.brand") }
        val manufacturer = get(prefix + "product.manufacturer").ifEmpty { get("ro.product.manufacturer") }
        return GsiImageProps(
            sdk = sdk,
            release = release,
            abi = abi,
            abilist = abilist,
            abilist32 = splitList(map[prefix + "product.cpu.abilist32"].orEmpty()),
            fingerprint = fingerprint,
            brand = brand,
            manufacturer = manufacturer,
            platform = get("ro.board.platform"),
            vndk = get("ro.vndk.version"),
        )
    }

    private fun splitList(value: String): List<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun readGsi(file: File): GsiImageProps {
        val map = LinkedHashMap<String, String>()
        // For a system image, both ro.build.* and its own vendor props are absent;
        // only take properties that scan found, mapped by their plain names.
        val raw = read(file)
        raw["ro.build.version.sdk"]?.let { map["ro.build.version.sdk"] = it }
        raw["ro.build.version.release"]?.let { map["ro.build.version.release"] = it }
        raw["ro.product.cpu.abi"]?.let { map["ro.product.cpu.abi"] = it }
        raw["ro.product.cpu.abilist"]?.let { map["ro.product.cpu.abilist"] = it }
        raw["ro.product.cpu.abilist32"]?.let { map["ro.product.cpu.abilist32"] = it }
        raw["ro.build.fingerprint"]?.let { map["ro.build.fingerprint"] = it }
        raw["ro.system.build.fingerprint"]?.let { map["ro.system.build.fingerprint"] = it }
        raw["ro.product.brand"]?.let { map["ro.product.brand"] = it }
        raw["ro.product.manufacturer"]?.let { map["ro.product.manufacturer"] = it }
        raw["ro.board.platform"]?.let { map["ro.board.platform"] = it }
        raw["ro.vndk.version"]?.let { map["ro.vndk.version"] = it }
        return props(map)
    }

    fun readVendor(file: File): GsiImageProps {
        // Vendor images use ro.vendor.* names; map them to the shared props() view
        val raw = read(file)
        val map = LinkedHashMap<String, String>()
        raw["ro.vendor.build.version.sdk"]?.let { map["ro.vendor.build.version.sdk"] = it }
        raw["ro.vendor.build.version.release"]?.let { map["ro.vendor.build.version.release"] = it }
        raw["ro.vendor.product.cpu.abi"]?.let { map["ro.vendor.product.cpu.abi"] = it }
        raw["ro.vendor.product.cpu.abilist"]?.let { map["ro.vendor.product.cpu.abilist"] = it }
        raw["ro.vendor.product.cpu.abilist32"]?.let { map["ro.vendor.product.cpu.abilist32"] = it }
        raw["ro.vendor.build.fingerprint"]?.let { map["ro.vendor.build.fingerprint"] = it }
        // props() reads the vendor view under ro.vendor.product.*
        raw["ro.product.vendor.brand"]?.let { map["ro.vendor.product.brand"] = it }
        raw["ro.product.vendor.manufacturer"]?.let { map["ro.vendor.product.manufacturer"] = it }
        raw["ro.board.platform"]?.let { map["ro.board.platform"] = it }
        raw["ro.vndk.version"]?.let { map["ro.vndk.version"] = it }
        return props(map)
    }
}

// The Phase 3 pairing rules. All of them are checked here, before any boot.
object GsiPairing {
    const val ARM64 = "arm64-v8a"

    fun check(manifest: GsiManifest, gsi: GsiImageProps, vendor: GsiImageProps): PairingRecord {
        // 1. arm64 only, on both halves
        val badManifestAbis = manifest.abis.filter { it != ARM64 }
        if (badManifestAbis.isNotEmpty()) {
            throw PairingException(
                "Only arm64-v8a is supported: the GSI manifest also lists ${badManifestAbis.joinToString(", ")}.",
            )
        }
        val vendorSdk = vendor.sdk
            ?: throw PairingException(
                "Could not read ro.vendor.build.version.sdk from the vendor image. " +
                    "It may not be an ext4 vendor image with a build.prop.",
            )
        val gsiSdk = gsi.sdk
            ?: throw PairingException(
                "Could not read ro.build.version.sdk from the GSI system image. " +
                    "It may not be an ext4 GSI image with a build.prop.",
            )
        checkArm64("GSI system image", gsi)
        checkArm64("vendor image", vendor)

        // 2. the vendor must be a Waydroid MAINLINE-style vendor
        val isWaydroidBrand = vendor.brand.equals("waydroid", ignoreCase = true) ||
            vendor.manufacturer.equals("waydroid", ignoreCase = true) ||
            vendor.fingerprint.startsWith("waydroid/")
        if (!isWaydroidBrand || vendor.platform != "waydroid") {
            throw PairingException(
                "The vendor image is not a Waydroid MAINLINE-style vendor " +
                    "(brand \"${vendor.brand}\", board platform \"${vendor.platform}\", " +
                    "fingerprint \"${vendor.fingerprint}\"). " +
                    "Pair the GSI with Waydroid's MAINLINE arm64_only vendor image.",
            )
        }
        // Android 16+ deprecates VNDK, and the webOS-ports Android 17 vendor ships
        // without ro.vndk.version. Older vendors still must report a matching VNDK.
        if (vendor.vndk.isEmpty() && vendorSdk < 36) {
            throw PairingException(
                "The vendor image is not a Waydroid MAINLINE-style vendor: " +
                    "ro.vndk.version is missing but ro.vendor.build.version.sdk is $vendorSdk.",
            )
        }
        if (vendor.vndk.isNotEmpty() && vendor.vndk != vendorSdk.toString()) {
            throw PairingException(
                "The vendor image is not a Waydroid MAINLINE-style vendor: " +
                    "ro.vndk.version is \"${vendor.vndk}\" but ro.vendor.build.version.sdk is $vendorSdk.",
            )
        }

        // 3. the GSI API level must be compatible with the vendor's
        if (gsiSdk != manifest.apiLevel) {
            throw PairingException(
                "The GSI manifest says API level ${manifest.apiLevel}, but the system image says API level $gsiSdk. " +
                    "Fix the manifest fields so they match the image.",
            )
        }
        val rule = when {
            gsiSdk == vendorSdk -> "equal-sdk"
            gsiSdk == vendorSdk + 1 && gsiSdk / 10 == vendorSdk / 10 -> "gsi-one-level-newer"
            else -> throw PairingException(
                "Incompatible API levels: the vendor image is API $vendorSdk and the GSI system image is API $gsiSdk. " +
                    "They must match, or the GSI may be one level newer with the same major version (for example 33 and 34).",
            )
        }

        return PairingRecord(
            rule = rule,
            gsiSdk = gsiSdk,
            gsiRelease = gsi.release,
            gsiAbi = gsi.abi,
            gsiFingerprint = gsi.fingerprint,
            vendorSdk = vendorSdk,
            vendorRelease = vendor.release,
            vendorAbi = vendor.abi,
            vendorFingerprint = vendor.fingerprint,
            vendorBrand = vendor.brand,
            vendorPlatform = vendor.platform,
            vendorVndk = vendor.vndk,
            bootTested = false,
        )
    }

    private fun checkArm64(what: String, props: GsiImageProps) {
        val listed = props.abilist.ifEmpty { listOf(props.abi).filter { it.isNotEmpty() } }
        if (listed.isEmpty()) {
            throw PairingException("Could not read the ABI from the $what. Only arm64-v8a is supported.")
        }
        if (ARM64 !in listed || props.abi.isNotEmpty() && props.abi != ARM64) {
            throw PairingException(
                "The $what is not arm64-v8a (ABI \"${props.abi.ifEmpty { listed.first() }}\", " +
                    "ABI list ${listed.joinToString(", ")}). Only arm64-v8a is supported.",
            )
        }
        val extra = (listed + props.abilist32).filter { it != ARM64 }.distinct()
        if (props.abilist32.isNotEmpty() || extra.isNotEmpty()) {
            throw PairingException(
                "The $what is not arm64 only: it also supports ${extra.joinToString(", ")}. " +
                    "Use the arm64-only GSI and the arm64_only Waydroid vendor image.",
            )
        }
    }

    fun check(manifest: GsiManifest, systemFile: File, vendorFile: File): PairingRecord =
        check(manifest, ImagePropReader.readGsi(systemFile), ImagePropReader.readVendor(vendorFile))
}
