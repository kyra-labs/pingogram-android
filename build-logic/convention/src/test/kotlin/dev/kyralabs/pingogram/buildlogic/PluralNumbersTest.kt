package dev.kyralabs.pingogram.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PluralNumbersTest {
    private fun plural(
        name: String,
        one: String,
        other: String,
    ) = """<plurals name="$name"><item quantity="one">$one</item><item quantity="other">$other</item></plurals>"""

    private fun violations(vararg entries: String) =
        PluralNumbers.violations("<resources>${entries.joinToString("\n")}</resources>")

    @Test
    fun `a plural with its number in every form passes`() {
        val entries =
            arrayOf(
                plural("invited", "%d invitation sent", "%d invitations sent"),
                plural("left", "%1\$d of %2\$d is left", "%1\$d of %2\$d are left"),
                plural("members", "%1\$s member", "%1\$s members"),
                plural("grouped", "%,d message", "%1\$,d messages"),
            )

        assertEquals(emptyMap<String, List<String>>(), violations(*entries))
    }

    @Test
    fun `a form without the number is named with its plural`() {
        val found =
            violations(
                plural("sent", "Invitation sent", "%d invitations sent"),
                plural("read", "read", "read"),
                plural("chats", "%d chat", "%d chats"),
            )

        assertEquals(mapOf("sent" to listOf("one"), "read" to listOf("one", "other")), found)
    }

    @Test
    fun `a percent sign is not a number`() {
        val found = violations(plural("sent", "100%% sent", "%d parts, 100%% sent"), plural("off", "50%%d", "%d"))

        assertEquals(mapOf("sent" to listOf("one"), "off" to listOf("one")), found)
    }

    @Test
    fun `strings are not plurals, and a number inside markup counts`() {
        val found =
            violations(
                """<string name="title">Invitation sent</string>""",
                plural("bold", "<b>%d</b> chat", "<b>%d</b> chats"),
            )

        assertEquals(emptyMap<String, List<String>>(), found)
    }

    @Test
    fun `the message names each plural and says what to do`() {
        val message = PluralNumbers.message(listOf("call_invite_sent (one) in strings.xml"))

        assertTrue("call_invite_sent (one) in strings.xml" in message)
        assertTrue("docs/TRANSLATING.md" in message)
    }
}
