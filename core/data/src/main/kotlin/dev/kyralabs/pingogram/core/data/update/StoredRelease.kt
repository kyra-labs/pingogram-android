package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdateNoteKind
import org.json.JSONArray
import org.json.JSONObject

/**
 * This release in the form of its `update.json`, with nothing but what [build] needs and what the parser let through,
 * to be kept on the device. [UpdateManifestParser] reads it back, as strictly as the first time.
 */
internal fun UpdateManifest.toStoredJson(build: InstalledBuild): String =
    JSONObject()
        .put("format", 1)
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("minSdk", minSdk)
        .putOpt("date", date?.toString())
        .put(
            "notes",
            JSONArray(notes.map { JSONObject().put("kind", it.kind.key).put("items", JSONArray(it.items)) }),
        ).put(
            "files",
            JSONArray(
                listOfNotNull(targetFor(build)).map { target ->
                    val file = files.getValue(target)
                    JSONObject()
                        .put("flavor", target.flavor)
                        .put("abi", target.abi)
                        .put("name", file.name)
                        .put("size", file.size)
                        .put("sha256", file.sha256)
                },
            ),
        ).toString()

private val AppUpdateNoteKind.key: String
    get() =
        when (this) {
            AppUpdateNoteKind.Added -> "added"
            AppUpdateNoteKind.Changed -> "changed"
            AppUpdateNoteKind.Fixed -> "fixed"
        }
