package com.zeal.app.domain

import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// The metadata a user supplies for a GSI box import. Kept as plain data so both the
// manifest file parser and the app's fields go through the same validation.
data class GsiManifest(
    val name: String,
    val androidVersion: String,
    val apiLevel: Int,
    val abis: List<String>,
    val description: String = "",
) {
    val has32BitSupport: Boolean get() = abis.any { it.startsWith("armeabi") }
}

// Parses and validates gsi-manifest.json. Every failure is an IOException with a
// message that names the field or the image problem, never a raw parser exception.
object GsiManifestParser {
    const val FILE_NAME = "gsi-manifest.json"
    const val KIND = "gsi"
    val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86")

    private const val MAX_NAME = 80
    private const val MAX_DESCRIPTION = 500
    private const val MIN_API = 21
    private const val MAX_API = 100
    private const val MIN_ANDROID_VERSION = 1
    private const val MAX_ANDROID_VERSION = 99
    private const val MAX_VERSION_PARTS = 3
    private val VERSION_PART = Regex("^[0-9]{1,2}$")
    private val ALLOWED_FIELDS = setOf("name", "androidVersion", "apiLevel", "abis", "description")
    private val REQUIRED_FIELDS = listOf("name", "androidVersion", "apiLevel", "abis")

    fun parse(text: String): GsiManifest {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            val reason = e.message?.lineSequence()?.firstOrNull() ?: "the text is not JSON"
            throw IOException("The manifest is not valid JSON: $reason")
        }
        val obj = root as? JsonObject
            ?: throw IOException("The manifest must be a JSON object with the fields: ${REQUIRED_FIELDS.joinToString(", ")}.")
        for (key in obj.keys) {
            if (key !in ALLOWED_FIELDS) {
                throw IOException("The manifest has an unknown field '$key'. Allowed fields: ${ALLOWED_FIELDS.joinToString(", ")}.")
            }
        }
        val name = requiredString(obj, "name")
        val androidVersion = requiredString(obj, "androidVersion")
        val api = obj["apiLevel"] ?: throw IOException("The manifest is missing the field 'apiLevel'.")
        val apiPrim = api as? JsonPrimitive
            ?: throw IOException("The manifest field 'apiLevel' must be a whole number, for example 33.")
        if (apiPrim.isString) throw IOException("The manifest field 'apiLevel' must be a whole number, for example 33.")
        val apiLevel = apiPrim.intOrNull
            ?: throw IOException("The manifest field 'apiLevel' must be a whole number, for example 33.")
        val abisElement = obj["abis"] ?: throw IOException("The manifest is missing the field 'abis'.")
        val abisArray = abisElement as? JsonArray
            ?: throw IOException("The manifest field 'abis' must be a list of ABI names, for example [\"arm64-v8a\"].")
        val abis = abisArray.mapIndexed { index, element ->
            val prim = element as? JsonPrimitive
            if (prim == null || !prim.isString) {
                throw IOException("The manifest field 'abis' entry $index must be a string, for example \"arm64-v8a\".")
            }
            prim.content
        }
        val description = obj["description"]?.let { element ->
            val prim = element as? JsonPrimitive
            if (prim == null || !prim.isString) {
                throw IOException("The manifest field 'description' must be text.")
            }
            prim.content
        } ?: ""
        return validate(GsiManifest(name, androidVersion, apiLevel, abis, description))
    }

    fun validate(manifest: GsiManifest): GsiManifest {
        val name = manifest.name.trim()
        if (name.isEmpty()) throw IOException("The manifest field 'name' must not be empty.")
        if (name.length > MAX_NAME) throw IOException("The manifest field 'name' must be at most $MAX_NAME characters.")
        if (name.any { it < ' ' || it == '\u007f' }) {
            throw IOException("The manifest field 'name' must be one line of plain text.")
        }

        val version = manifest.androidVersion.trim()
        val parts = version.split('.')
        val validVersion = parts.size in 1..MAX_VERSION_PARTS &&
            parts.all { part -> VERSION_PART.matches(part) } &&
            parts.first().toInt() in MIN_ANDROID_VERSION..MAX_ANDROID_VERSION &&
            parts.drop(1).all { part -> part.toInt() in 0..MAX_ANDROID_VERSION }
        if (!validVersion) {
            throw IOException("The manifest field 'androidVersion' must be a version number like 13 or 14.0 (got '$version').")
        }

        if (manifest.apiLevel !in MIN_API..MAX_API) {
            throw IOException("The manifest field 'apiLevel' must be between $MIN_API and $MAX_API (got ${manifest.apiLevel}).")
        }

        if (manifest.abis.isEmpty()) throw IOException("The manifest field 'abis' must list at least one ABI.")
        val abis = manifest.abis.map { it.trim() }
        val unknown = abis.firstOrNull { it !in KNOWN_ABIS }
        if (unknown != null) {
            throw IOException("The manifest field 'abis' has an unknown ABI '$unknown'. Known ABIs: ${KNOWN_ABIS.joinToString(", ")}.")
        }
        val duplicate = abis.groupingBy { it }.eachCount().entries.firstOrNull { it.value > 1 }?.key
        if (duplicate != null) throw IOException("The manifest field 'abis' lists '$duplicate' more than once.")
        if ("arm64-v8a" !in abis) {
            throw IOException("The manifest field 'abis' must include arm64-v8a. Zeal only runs 64-bit guest images.")
        }

        val description = manifest.description.trim()
        if (description.length > MAX_DESCRIPTION) {
            throw IOException("The manifest field 'description' must be at most $MAX_DESCRIPTION characters.")
        }
        return GsiManifest(name = name, androidVersion = version, apiLevel = manifest.apiLevel, abis = abis, description = description)
    }

    private fun requiredString(obj: JsonObject, field: String): String {
        val element = obj[field] ?: throw IOException("The manifest is missing the field '$field'.")
        val prim = element as? JsonPrimitive
        if (prim == null || !prim.isString) throw IOException("The manifest field '$field' must be text.")
        return prim.content
    }
}
