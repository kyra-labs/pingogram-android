package dev.kyralabs.pingogram.core.data.update

import org.json.JSONArray
import org.json.JSONObject

/** A release's `update.json` as `release.yml` writes it, which a test then breaks with [change]. */
internal fun updateJson(
    versionName: String = "2.10.0",
    versionCode: Long = 2_100_000,
    change: JSONObject.() -> Unit = {},
): String =
    JSONObject()
        .put("format", 1)
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("minSdk", 26)
        .put("date", "2027-01-05")
        .put(
            "notes",
            JSONArray()
                .put(notes("added", "Tap a message to open its menu", "See profile photos in full screen"))
                .put(notes("changed"))
                .put(notes("fixed", "The keyboard stays open")),
        ).put(
            "files",
            JSONArray().apply {
                UpdateTarget.ALL.forEach { target ->
                    put(
                        JSONObject()
                            .put("flavor", target.flavor)
                            .put("abi", target.abi)
                            .put("name", target.fileName(versionName))
                            .put("size", 54_147_624)
                            .put("sha256", SHA_256),
                    )
                }
            },
        ).apply(change)
        .toString()

internal fun notes(
    kind: String,
    vararg items: String,
): JSONObject = JSONObject().put("kind", kind).put("items", JSONArray(items.toList()))

/** The entry of [flavor] and [abi] in this manifest's `files`. */
internal fun JSONObject.file(
    flavor: String = "foss",
    abi: String = "arm64-v8a",
): JSONObject =
    getJSONArray("files").let { files ->
        (0 until files.length()).map(files::getJSONObject).single {
            it.getString("flavor") == flavor && it.getString("abi") == abi
        }
    }

internal val SHA_256 = "0123456789abcdef".repeat(4)
