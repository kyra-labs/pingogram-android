package dev.kyralabs.pingogram.feature.settings.ui.contributors

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The hand-kept list of contributors: who is on it, once each, under the right heading. */
class ContributorsTest {
    @Test
    fun `those who wrote code are listed in the order they joined, the creator first`() {
        assertEquals(
            listOf("YamTee", "Hillary Tumwesigye", "Marco Caceffo", "avokadick"),
            codeContributors.map { it.name },
        )
        assertTrue(codeContributors.all { it.role is ContributorRole.Work })
    }

    @Test
    fun `those who translate are listed with their language`() {
        assertEquals(
            listOf(
                "odbsalt" to ContributorRole.Translation("pt-BR"),
                "Rafael" to ContributorRole.Translation("pt-BR"),
                "Gamerplayhdn" to ContributorRole.Translation("ru"),
                "柠夏" to ContributorRole.Readme("zh"),
            ),
            translationContributors.map { it.name to it.role },
        )
    }

    @Test
    fun `nobody is listed twice, and every name is written out`() {
        val names = (codeContributors + translationContributors).map { it.name }

        assertEquals(names.distinct(), names)
        assertTrue(names.all { it.isNotBlank() && it == it.trim() })
    }
}
