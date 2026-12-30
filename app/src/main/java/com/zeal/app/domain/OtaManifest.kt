package com.zeal.app.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** One image listed in a waydro.id OTA JSON file. */
data class OtaImage(
    val url: String,
    val sha256: String,
    val filename: String,
    val sizeBytes: Long,
    val datetime: Long = 0L,
    val version: String = "",
    val romType: String = "",
)

object OtaManifest {
    /** Reads the OTA JSON and keeps the newest entry that has a URL and a sha256. */
    fun parse(body: String): OtaImage = parseAll(body).maxByOrNull { it.datetime } ?: error("OTA manifest lists no usable image")

    /** Reads every usable image entry in an OTA manifest, newest first. */
    fun parseAll(body: String): List<OtaImage> {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }
            .getOrElse { error("OTA manifest is not valid JSON") }
        val array = root["response"] as? JsonArray ?: error("OTA manifest has no response list")
        val images = ArrayList<OtaImage>()
        for (element in array) {
            val item = element as? JsonObject ?: continue
            val url = item.text("url")
            val sha = item.text("id")
            if (url.isNullOrBlank() || sha.isNullOrBlank()) continue
            images.add(
                OtaImage(
                    url = url,
                    sha256 = sha,
                    filename = item.text("filename").orEmpty(),
                    sizeBytes = item.number("size")?.takeIf { it > 0 } ?: 0L,
                    datetime = item.number("datetime") ?: 0L,
                    version = item.text("version").orEmpty(),
                    romType = item.text("romtype").orEmpty(),
                ),
            )
        }
        if (images.isEmpty()) error("OTA manifest lists no usable image")
        return images.sortedByDescending { it.datetime }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.content

    private fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
}
