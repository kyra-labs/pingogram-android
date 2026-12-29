package dev.kyralabs.pingogram.feature.settings.ui.home

import dev.kyralabs.pingogram.feature.settings.R
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Settings search finds every switch by its own name (`docs/DESIGN_SYSTEM.md` §13.9), or [NotSearched] says why not.
 * The switches are read from the sources of the settings pages: the string each call of a switch row has as its title,
 * or, where that is a parameter, the string each call of the function around it begins with, or, where another function
 * gives it, the strings of that one.
 */
class SettingsSearchSwitchesTest {
    private val sources =
        File("src/main/kotlin")
            .walk()
            .filter { it.extension == "kt" && it.name !in Unnamed }
            .associate { it.name to it.readText() }

    private val names: Map<String, List<String>> =
        sources
            .flatMap { (file, source) ->
                SWITCH.findAll(source).map { "$file:${source.lineOf(it.range.first)}" to source.namesOf(it) }
            }.toMap()

    private val searched: Set<String> =
        SearchEntries.map { it.title }.let { titles ->
            R.string::class.java.fields
                .filter { it.getInt(null) in titles }
                .map { it.name }
                .toSet()
        }

    @Test
    fun `the name of every switch is read from the pages`() {
        assertTrue(names.size > MIN_SWITCHES, "$names")
        // A Focus profile's own switch has the name the user gave the profile.
        val nameless = names.filterValues { it.isEmpty() }.keys
        assertEquals(setOf("FocusScreen.kt"), nameless.map { it.substringBefore(':') }.toSet(), "$nameless")
        val read = names.values.flatten()
        // One of each way: a string in the row, a parameter's, and another function's.
        val some = listOf("settings_amoled", "settings_edit_folders_button", "settings_power_saving_autoplay")
        assertEquals(emptyList<String>(), some - read.toSet())
    }

    @Test
    fun `settings search finds every switch by its own name`() {
        val missing = names.filterValues { !(searched + NotSearched.keys).containsAll(it) }

        assertEquals(emptyMap<String, List<String>>(), missing, "Add to SettingEntries, or to NotSearched with why")
    }

    @Test
    fun `what search leaves out is still a switch, and not found`() {
        assertEquals(emptySet<String>(), NotSearched.keys - names.values.flatten().toSet())
        assertEquals(emptySet<String>(), NotSearched.keys intersect searched)
    }

    /** The names [call], a switch in this source, shows; none if they could not be read. */
    private fun String.namesOf(call: MatchResult): List<String> {
        val title = titleOf(call).orEmpty()
        val name = STRING.find(title)?.groupValues?.get(1)
        val function = PROVIDER.find(title)?.groupValues?.get(1)
        return when {
            title.isEmpty() -> emptyList()
            name != null -> listOf(name)
            function != null -> namesIn(function)
            else -> namesGivenAround(call)
        }
    }

    /** What [call] has as its title. */
    private fun String.titleOf(call: MatchResult): String? {
        val title =
            if (call.groupValues[1] == CHECK_SWITCH) {
                // Within the row it belongs to, whose title comes before it.
                TITLE.findAll(this).lastOrNull { call.range.first in it.range.first..endOfCall(it.range.first) }
            } else {
                TITLE.find(argumentsAt(call.range.last))
            }
        return title?.groupValues?.get(1)
    }

    /** The strings of [function], which gives a switch its title. */
    private fun String.namesIn(function: String): List<String> =
        Regex("""fun [\w.]*\b$function\(""")
            .find(this)
            ?.let { STRING.findAll(substring(it.range.last).substringBefore("\n\n")) }
            .orEmpty()
            .map { it.groupValues[1] }
            .toList()

    /** The string each call of the function around [call] begins with, where the title is that function's parameter. */
    private fun String.namesGivenAround(call: MatchResult): List<String> {
        val around =
            FUNCTION
                .findAll(this)
                .lastOrNull { it.range.first < call.range.first }
                ?.groupValues
                ?.get(1)
        return Regex("""(?<!\.)\b$around\(""")
            .findAll(this)
            .mapNotNull { STRING.find(argumentsAt(it.range.last))?.groupValues?.get(1) }
            .toList()
    }

    /** What stands between the bracket at [open] and the one that closes it. */
    private fun String.argumentsAt(open: Int): String = substring(open + 1, endOfCall(open + 1))

    /** Where the brackets close that [start] stands in. */
    private fun String.endOfCall(start: Int): Int {
        var depth = 1
        return (start until length)
            .first { at ->
                when (this[at]) {
                    '(' -> depth++
                    ')' -> depth--
                }
                depth == 0
            }
    }

    private fun String.lineOf(at: Int) = take(at).count { it == '\n' } + 1

    private companion object {
        const val MIN_SWITCHES = 60
        const val CHECK_SWITCH = "CheckSwitch"

        val SWITCH = Regex("""(?<!fun )\b(SwitchItem|SettingsSplitRow|SettingsHeroSwitch|$CHECK_SWITCH)\(""")
        val TITLE = Regex("""\btitle = stringResource\((.*)\),?\n""")
        val STRING = Regex("""R\.string\.(\w+)""")
        val PROVIDER = Regex("""^\w+\.(\w+)\(\)$""")
        val FUNCTION = Regex("""\bfun (?:[\w<>]+\.)?(\w+)\(""")

        /** Files whose switches have no name of their own to find. */
        val Unnamed =
            setOf(
                // The switch rows themselves.
                "AppearanceItems.kt",
                "SettingsHeroSwitch.kt",
                "SettingsSplitRow.kt",
                // One for each action of a message's menu; search finds their page.
                "MenuActionSwitches.kt",
                // What a website may do, asked as the user logs in there; not a setting.
                "OauthLoginParts.kt",
            )

        /** Switches that search does not find by their own names, and why. */
        val NotSearched =
            mapOf(
                "settings_notifications_notify" to "called as its page, which search finds",
                "settings_proxy_use" to "its page's own switch: search finds the page",
                "settings_privacy_screen_use" to "its page's own switch: search finds the page",
                "settings_raise_to_listen_use" to "its page's own switch: search finds the page",
                "settings_auto_download_photos" to "one for each network: search finds their pages",
                "settings_auto_download_videos" to "one for each network: search finds their pages",
                "settings_auto_download_files" to "one for each network: search finds their pages",
                "settings_auto_download_voice" to "one for each network: search finds their pages",
                "settings_proxy_http_only" to "part of one proxy, in its editor",
                "settings_focus_calls" to "part of one Focus profile, in its editor",
            )
    }
}
