package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdateFile
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNoteKind
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNotes
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Reads a release's `update.json` and believes none of it: whatever decides which file is downloaded has to be exactly
 * what `docs/RELEASE.md` gives, or the whole file is refused. Only what is shown, the date and the notes, may be
 * missing. Unknown keys, flavors, ABIs and kinds of notes are skipped, so a later release can add some.
 */
internal object UpdateManifestParser {
    /** The manifest in [text], or null when it is broken, of another format or not to be believed. */
    fun parse(text: String): UpdateManifest? {
        // JSONObject recurses into every bracket, so a file of nothing else would overflow the stack.
        if (text.count { it == '{' || it == '[' } > MAX_BRACKETS) return null
        val json =
            try {
                JSONObject(text)
            } catch (_: JSONException) {
                null
            }
        return json?.takeIf { it.wholeNumber("format") == FORMAT }?.toManifest()
    }

    private fun JSONObject.toManifest(): UpdateManifest? {
        val versionName = text("versionName")?.takeIf(VERSION_NAME::matches)
        val versionCode = wholeNumber("versionCode")?.takeIf { it in 1..MAX_VERSION_CODE }
        val minSdk = wholeNumber("minSdk")?.takeIf { it > 0 }
        val files = versionName?.let { optJSONArray("files")?.toFiles(it) }
        if (versionCode == null || minSdk == null || files == null) return null
        return UpdateManifest(versionName, versionCode, minSdk, date(), notes(), files)
    }

    /** The APKs of the release [versionName]; null when one of them is not as it has to be, or named twice. */
    private fun JSONArray.toFiles(versionName: String): Map<UpdateTarget, AppUpdateFile>? {
        val files = mutableMapOf<UpdateTarget, AppUpdateFile>()
        for (entry in objects()) {
            val target = UpdateTarget(entry.text("flavor").orEmpty(), entry.text("abi").orEmpty())
            if (target !in UpdateTarget.ALL) continue
            val file = entry.toFile(target.fileName(versionName))
            if (file == null || files.put(target, file) != null) return null
        }
        return files
    }

    private fun JSONObject.toFile(expectedName: String): AppUpdateFile? {
        val size = wholeNumber("size")?.takeIf { it in FILE_SIZES }
        val sha256 = text("sha256")?.takeIf(SHA_256::matches)?.lowercase()
        if (text("name") != expectedName || size == null || sha256 == null) return null
        return AppUpdateFile(expectedName, size, sha256)
    }

    private fun JSONObject.date(): LocalDate? =
        try {
            text("date")?.let(LocalDate::parse)
        } catch (_: DateTimeParseException) {
            null
        }

    private fun JSONObject.notes(): ImmutableList<AppUpdateNotes> {
        val groups = optJSONArray("notes")?.objects().orEmpty()
        return NOTE_KINDS
            .mapNotNull { (key, kind) ->
                val items = groups.filter { it.text("kind") == key }.flatMap { it.items() }.take(MAX_NOTES)
                AppUpdateNotes(kind, items.toImmutableList()).takeIf { items.isNotEmpty() }
            }.toImmutableList()
    }

    private fun JSONObject.items(): List<String> =
        optJSONArray("items")
            ?.let { items -> (0 until items.length()).mapNotNull { items.opt(it) as? String } }
            .orEmpty()
            .map { it.trim().take(MAX_NOTE_LENGTH) }
            .filter(String::isNotEmpty)

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

    /** The text [name], never a number or null turned into one, as `optString` would. */
    private fun JSONObject.text(name: String): String? = opt(name) as? String

    /** The whole number [name], never one read out of a text or cut off a fraction, as `optLong` would. */
    private fun JSONObject.wholeNumber(name: String): Long? {
        val value = opt(name)
        return (value as? Int)?.toLong() ?: value as? Long
    }

    private const val FORMAT = 1L
    private const val MAX_BRACKETS = 1_000

    /** Android's own limit. */
    private const val MAX_VERSION_CODE = 2_100_000_000L

    /** It becomes part of an address and of a file's name. Not `\d`: on Android that takes any script's digits. */
    private val VERSION_NAME = Regex("[0-9]{1,4}(\\.[0-9]{1,4}){2}")
    private val SHA_256 = Regex("[0-9a-fA-F]{64}")

    /** From 1 MB to 512 MB; `docs/RELEASE.md` keeps the largest APK under 128 MB. */
    private val FILE_SIZES = (1L shl 20)..(1L shl 29)

    private const val MAX_NOTES = 50
    private const val MAX_NOTE_LENGTH = 500
    private val NOTE_KINDS =
        listOf(
            "added" to AppUpdateNoteKind.Added,
            "changed" to AppUpdateNoteKind.Changed,
            "fixed" to AppUpdateNoteKind.Fixed,
        )
}
