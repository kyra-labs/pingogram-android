package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdateFile
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNoteKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** `update.json` as the release writes it, and broken or hostile ones, of which nothing may be believed. */
@RunWith(RobolectricTestRunner::class)
class UpdateManifestParserTest {
    @Test
    fun `reads the version, the notes and all eight files`() {
        val manifest = checkNotNull(UpdateManifestParser.parse(updateJson()))

        assertEquals("2.10.0", manifest.versionName)
        assertEquals(2_100_000L, manifest.versionCode)
        assertEquals(26L, manifest.minSdk)
        assertEquals(LocalDate.of(2027, 1, 5), manifest.date)
        // "changed" has no items, so it shows nothing.
        assertEquals(listOf(AppUpdateNoteKind.Added, AppUpdateNoteKind.Fixed), manifest.notes.map { it.kind })
        assertEquals(
            listOf("Tap a message to open its menu", "See profile photos in full screen"),
            manifest.notes.first().items,
        )
        assertEquals(UpdateTarget.ALL, manifest.files.keys)
        assertEquals(
            AppUpdateFile("pingogram-2.10.0-arm64-v8a.apk", 54_147_624, SHA_256),
            manifest.files[UpdateTarget("foss", "arm64-v8a")],
        )
        assertEquals(
            "pingogram-2.10.0-universal-gms.apk",
            manifest.files.getValue(UpdateTarget("gms", "universal")).name,
        )
    }

    @Test
    fun `skips what a later release may add`() {
        val text =
            updateJson {
                put("signature", "later")
                getJSONArray("notes").put(notes("security", "Something new")).put("not an object")
                file().put("url", "https://example.org/evil.apk")
                getJSONArray("files")
                    .put(JSONObject().put("flavor", "foss").put("abi", "riscv64").put("name", "anything.apk"))
                    .put(JSONObject().put("flavor", "huawei").put("abi", "universal"))
            }

        assertEquals(UpdateManifestParser.parse(updateJson()), UpdateManifestParser.parse(text))
    }

    @Test
    fun `refuses what is no manifest`() {
        val texts =
            listOf("", " ", "null", "[]", "<!DOCTYPE html>", "{", "{}", updateJson().dropLast(20)) +
                listOf("[".repeat(100_000), "{\"a\":".repeat(100_000), "{\"notes\":" + "[".repeat(100_000))

        texts.forEach { assertNull(it.take(40), UpdateManifestParser.parse(it)) }
    }

    @Test
    fun `refuses another format`() {
        listOf(0, 2, "1", 1.5, JSONObject.NULL).forEach { format ->
            assertNull("$format", UpdateManifestParser.parse(updateJson { put("format", format) }))
        }
    }

    @Test
    fun `refuses a version that is not one`() {
        val names =
            listOf("", "2.10", "v2.10.0", "2.10.0-beta.1", "2.10.0/../..", "../2.10.0", "2.10.0?x", "2.10.0\n") +
                "٢.١.٠"
        val codes = listOf(0, -1, 2_100_000_001L, Long.MAX_VALUE, "2100000", 2.5, JSONObject.NULL)

        names.forEach { assertNull(it, UpdateManifestParser.parse(updateJson(versionName = it))) }
        codes.forEach { assertNull("$it", UpdateManifestParser.parse(updateJson { put("versionCode", it) })) }
        assertNull(UpdateManifestParser.parse(updateJson { remove("minSdk") }))
        assertNull(UpdateManifestParser.parse(updateJson { put("minSdk", 0) }))
    }

    @Test
    fun `refuses a file that is not exactly the release's`() {
        val broken =
            mapOf(
                "name" to
                    listOf("pingogram-2.9.0-arm64-v8a.apk", "pingogram-2.10.0-arm64-v8a-gms.apk", "../a.apk", "", 5),
                "size" to listOf(0, -5, 1_000, 600_000_000, Long.MAX_VALUE, "54147624", 54147624.5),
                "sha256" to listOf("", SHA_256.dropLast(1), SHA_256 + "0", "g".repeat(64), " " + SHA_256.drop(1), 5),
            )

        broken.forEach { (key, values) ->
            values.forEach { value ->
                assertNull("$key=$value", UpdateManifestParser.parse(updateJson { file().put(key, value) }))
            }
            assertNull("no $key", UpdateManifestParser.parse(updateJson { file().remove(key) }))
        }
    }

    @Test
    fun `refuses two files for one build, and a list that is none`() {
        val twice = updateJson { getJSONArray("files").put(JSONObject(file().toString())) }

        assertNull(UpdateManifestParser.parse(twice))
        assertNull(UpdateManifestParser.parse(updateJson { put("files", "none") }))
        assertNull(UpdateManifestParser.parse(updateJson { remove("files") }))
    }

    @Test
    fun `does without a date and notes, and keeps the notes short`() {
        val bare =
            updateJson {
                put("date", "5 January")
                remove("notes")
            }
        val long =
            updateJson {
                val items = JSONArray(List(200) { "x".repeat(2_000) }).put("  ").put(7).put(JSONObject.NULL)
                put("notes", JSONArray().put(JSONObject().put("kind", "fixed").put("items", items)))
            }

        val withoutNotes = checkNotNull(UpdateManifestParser.parse(bare))
        val fixed = checkNotNull(UpdateManifestParser.parse(long)).notes.single()

        assertNull(withoutNotes.date)
        assertEquals(emptyList<Any>(), withoutNotes.notes)
        assertEquals(50, fixed.items.size)
        assertEquals(500, fixed.items.maxOf(String::length))
    }

    @Test
    fun `takes a checksum in capitals`() {
        val manifest = UpdateManifestParser.parse(updateJson { file().put("sha256", SHA_256.uppercase()) })

        assertNotNull(manifest)
        assertEquals(SHA_256, manifest?.files?.get(UpdateTarget("foss", "arm64-v8a"))?.sha256)
    }
}
