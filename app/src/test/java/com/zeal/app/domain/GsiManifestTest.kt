package com.zeal.app.domain

import com.google.common.truth.Truth.assertThat
import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Test

class GsiManifestTest {

    private val valid = """
        {
          "name": "AOSP GSI 13",
          "androidVersion": "13",
          "apiLevel": 33,
          "abis": ["arm64-v8a"],
          "description": "Plain AOSP image"
        }
    """.trimIndent()

    private fun rejected(text: String): String {
        val e = assertThrows(IOException::class.java) { GsiManifestParser.parse(text) }
        return e.message.orEmpty()
    }

    private fun rejected(manifest: GsiManifest): String {
        val e = assertThrows(IOException::class.java) { GsiManifestParser.validate(manifest) }
        return e.message.orEmpty()
    }

    @Test
    fun `parses a valid manifest and keeps every field`() {
        val parsed = GsiManifestParser.parse(valid)
        assertThat(parsed.name).isEqualTo("AOSP GSI 13")
        assertThat(parsed.androidVersion).isEqualTo("13")
        assertThat(parsed.apiLevel).isEqualTo(33)
        assertThat(parsed.abis).containsExactly("arm64-v8a")
        assertThat(parsed.description).isEqualTo("Plain AOSP image")
        assertThat(parsed.has32BitSupport).isFalse()
    }

    @Test
    fun `description is optional and 32-bit support follows the ABI list`() {
        val parsed = GsiManifestParser.parse(
            """{"name":"Treble","androidVersion":"14.0","apiLevel":34,"abis":["arm64-v8a","armeabi-v7a"]}""",
        )
        assertThat(parsed.description).isEmpty()
        assertThat(parsed.has32BitSupport).isTrue()
    }

    @Test
    fun `bad JSON and non-object manifests are refused with a clear message`() {
        assertThat(rejected("{not json")).contains("not valid JSON")
        assertThat(rejected("[]")).contains("must be a JSON object")
        assertThat(rejected("\"text\"")).contains("must be a JSON object")
    }

    @Test
    fun `a missing or wrongly typed field is named in the error`() {
        assertThat(rejected(valid.replace("\"name\": \"AOSP GSI 13\",", ""))).contains("missing the field 'name'")
        assertThat(rejected(valid.replace("\"apiLevel\": 33,", ""))).contains("missing the field 'apiLevel'")
        assertThat(rejected(valid.replace("\"apiLevel\": 33", "\"apiLevel\": \"33\""))).contains("whole number")
        assertThat(rejected(valid.replace("\"apiLevel\": 33", "\"apiLevel\": 33.5"))).contains("whole number")
        assertThat(rejected(valid.replace("\"name\": \"AOSP GSI 13\"", "\"name\": 7"))).contains("must be text")
        assertThat(rejected(valid.replace("\"abis\": [\"arm64-v8a\"]", "\"abis\": \"arm64-v8a\""))).contains("must be a list")
        assertThat(rejected(valid.replace("\"abis\": [\"arm64-v8a\"]", "\"abis\": [1]"))).contains("must be a string")
        assertThat(rejected(valid.replace("\"description\": \"Plain AOSP image\"", "\"description\": 5"))).contains("must be text")
    }

    @Test
    fun `unknown fields are refused so a typo does not pass silently`() {
        assertThat(rejected(valid.replace("\"apiLevel\": 33,", "\"apiLevel\": 33, \"vendor\": \"x\",")))
            .contains("unknown field 'vendor'")
    }

    @Test
    fun `name, version, API level and description are range checked`() {
        assertThat(rejected(valid.replace("AOSP GSI 13", "   "))).contains("must not be empty")
        assertThat(rejected(valid.replace("AOSP GSI 13", "x".repeat(81)))).contains("at most 80 characters")
        assertThat(rejected(valid.replace("AOSP GSI 13", "two\\nlines"))).contains("one line")
        assertThat(rejected(valid.replace("\"13\"", "\"banana\""))).contains("version number like 13")
        assertThat(rejected(valid.replace("\"13\"", "\"13.14.15.16\""))).contains("version number like 13")
        assertThat(rejected(valid.replace("33", "20"))).contains("between 21 and 100")
        assertThat(rejected(valid.replace("33", "101"))).contains("between 21 and 100")
        assertThat(rejected(valid.replace("Plain AOSP image", "x".repeat(501)))).contains("at most 500 characters")
    }

    @Test
    fun `ABI list is checked for unknown, duplicate and 32-bit-only values`() {
        assertThat(rejected(valid.replace("[\"arm64-v8a\"]", "[]"))).contains("at least one ABI")
        assertThat(rejected(valid.replace("[\"arm64-v8a\"]", "[\"arm64-v8a\", \"mips\"]"))).contains("unknown ABI 'mips'")
        assertThat(rejected(valid.replace("[\"arm64-v8a\"]", "[\"arm64-v8a\", \"arm64-v8a\"]"))).contains("more than once")
        assertThat(rejected(valid.replace("[\"arm64-v8a\"]", "[\"armeabi-v7a\"]"))).contains("must include arm64-v8a")
        assertThat(rejected(valid.replace("[\"arm64-v8a\"]", "[\"x86_64\"]"))).contains("must include arm64-v8a")
    }

    @Test
    fun `validation trims text and reports a direct manifest object error`() {
        val cleaned = GsiManifestParser.validate(GsiManifest("  My GSI  ", " 14.0 ", 34, listOf(" arm64-v8a "), "  notes "))
        assertThat(cleaned.name).isEqualTo("My GSI")
        assertThat(cleaned.androidVersion).isEqualTo("14.0")
        assertThat(cleaned.abis).containsExactly("arm64-v8a")
        assertThat(cleaned.description).isEqualTo("notes")
        val e = assertThrows(IOException::class.java) {
            GsiManifestParser.validate(GsiManifest("", "13", 33, listOf("arm64-v8a")))
        }
        assertThat(e).hasMessageThat().contains("must not be empty")
    }
}
