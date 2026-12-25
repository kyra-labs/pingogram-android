package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.SharedMediaKind
import dev.kyralabs.pingogram.core.testing.assertPressKeepsContents
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A press on one of the shared media's tabs leaves the names of the others whole, as the chat list's folder tabs
 * (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h200dp-mdpi")
class SharedMediaTabsPressTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the other tabs keep their names whole`() = pressFirstMiddleAndLast()

    @Test
    @Config(fontScale = 2f)
    fun `the other tabs keep them at twice the font size`() = pressFirstMiddleAndLast()

    private fun pressFirstMiddleAndLast() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val colors = MaterialTheme.colorScheme
                // The selected tab as light as the others, as the check reads dark names on light tabs.
                MaterialTheme(colors.copy(primary = colors.primaryContainer, onPrimary = colors.onPrimaryContainer)) {
                    CompositionLocalProvider(LocalRippleConfiguration provides null) {
                        SharedMediaTabRow(selected = SharedMediaKind.Files, onSelect = {})
                    }
                }
            }
        }
        val tabs = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

        listOf(0, 2, SharedMediaTabs.lastIndex).forEach { composeRule.assertPressKeepsContents(tabs, it) }
    }
}
