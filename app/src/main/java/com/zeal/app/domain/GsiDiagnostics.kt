package com.zeal.app.domain

import java.io.File

// The text the GSI diagnostic screen shows and copies. It has everything a
// failed boot report needs: app/engine version, image hashes, paired API
// levels, ABI, free space and the engine's own log output.
object GsiDiagnostics {
    fun build(
        manifest: VromManifest,
        instanceDir: File,
        appVersion: String,
        diagText: String,
        freeBytes: Long,
    ): String {
        val p = manifest.pairing
        val sb = StringBuilder()
        sb.append("Zeal GSI diagnostics\n")
        sb.append("App version: ").append(appVersion).append('\n')
        sb.append("Engine: rootless (tawcroot)\n")
        sb.append("Instance folder: ").append(instanceDir.name).append('\n')
        sb.append("System image: sha256 ").append(manifest.sha256["system.img"] ?: "missing").append('\n')
        sb.append("Vendor image: ").append(
            if (p == null) "not paired" else "sha256 " + (manifest.sha256["vendor.img"] ?: "missing"),
        ).append('\n')
        sb.append("Vendor API level: ").append(p?.vendorSdk?.toString() ?: "not paired").append('\n')
        sb.append("GSI API level: ").append(p?.gsiSdk?.toString() ?: manifest.apiLevel?.toString() ?: "unknown").append('\n')
        sb.append("ABI: GSI ").append(p?.gsiAbi?.ifBlank { manifest.supportedAbis.joinToString(",") } ?: manifest.supportedAbis.joinToString(","))
        sb.append(", vendor ").append(p?.vendorAbi?.ifBlank { "unknown" } ?: "not paired").append('\n')
        sb.append("Pairing rule: ").append(p?.rule ?: "none (unpaired)").append('\n')
        sb.append("Vendor fingerprint: ").append(p?.vendorFingerprint?.ifBlank { "unknown" } ?: "not paired").append('\n')
        sb.append("GSI fingerprint: ").append(p?.gsiFingerprint?.ifBlank { "unknown" } ?: "unknown").append('\n')
        sb.append("Free space: ").append(freeBytes / (1024 * 1024)).append(" MB\n")
        sb.append("\n--- engine log ---\n")
        sb.append(diagText.ifBlank { "No engine log yet. Start the box first.\n" })
        if (!sb.endsWith("\n")) sb.append('\n')
        return sb.toString()
    }
}
