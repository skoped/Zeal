package com.zeal.app.domain

// Pure checks used before an instance starts and before a download starts.
// They take plain numbers so they can be tested without Android.
object ResourceChecks {
    const val HOST_MEMORY_RESERVE_MB = 512L
    const val START_DISK_SAFETY_BYTES = 256L * 1024L * 1024L
    const val DOWNLOAD_SAFETY_BYTES = 64L * 1024L * 1024L
    private const val MB = 1024L * 1024L

    // Reads MemAvailable (kB) from /proc/meminfo text. Null when the file has no such line.
    fun parseMemAvailableKb(meminfo: String): Long? {
        for (line in meminfo.lineSequence()) {
            if (!line.startsWith("MemAvailable:")) continue
            val value = line.removePrefix("MemAvailable:").trim().substringBefore(' ').toLongOrNull() ?: return null
            return value
        }
        return null
    }

    // Null when the phone has enough free RAM for this instance plus a reserve for the host.
    fun memoryRefusal(freeRamMb: Long, requestedRamMb: Int): String? {
        if (requestedRamMb <= 0) return null
        val needed = requestedRamMb.toLong() + HOST_MEMORY_RESERVE_MB
        if (freeRamMb >= needed) return null
        return "Not enough free memory to start this instance: it needs $requestedRamMb MB plus " +
            "$HOST_MEMORY_RESERVE_MB MB for the phone, but only $freeRamMb MB is free. " +
            "Close other apps or lower the instance RAM."
    }

    // Null when the storage has room for the instance disk plus a small safety margin.
    fun startDiskRefusal(freeBytes: Long, storageMb: Int): String? {
        if (storageMb <= 0) return null
        val needed = storageMb.toLong() * MB + START_DISK_SAFETY_BYTES
        if (freeBytes >= needed) return null
        return "Not enough free disk space to start this instance: it needs $storageMb MB plus " +
            "${START_DISK_SAFETY_BYTES / MB} MB spare, but only ${freeBytes / MB} MB is free."
    }

    // Null when a download can start. alreadyBytes is the partial file already on disk.
    fun downloadSpaceRefusal(freeBytes: Long, totalBytes: Long, alreadyBytes: Long = 0L): String? {
        if (totalBytes <= 0) return null
        val left = (totalBytes - alreadyBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        if (left == 0L) return null
        val needed = left + DOWNLOAD_SAFETY_BYTES
        if (freeBytes >= needed) return null
        val leftMb = left / MB
        return "Not enough free disk space to download: it needs ${leftMb} MB more plus " +
            "${DOWNLOAD_SAFETY_BYTES / MB} MB spare, but only ${freeBytes / MB} MB is free."
    }
}
