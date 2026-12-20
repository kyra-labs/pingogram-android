package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramSpacing
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The profile header's room (`docs/DESIGN_SYSTEM.md` §6 "Profile header", owner decision 2026-12-20):
 * `spacing.extraLarge` under the status line, inside the tint, at every font scale; the bar exactly as tall as its
 * content, so the avatar starts right under the collapsed row and the collapse ends on the collapsed row's height.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfileTopBarLayoutTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the status line has extra large room under it`() = assertRoom()

    @Test
    @Config(fontScale = 1.5f)
    fun `at 150 percent font the status line has extra large room under it`() = assertRoom()

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font the status line has extra large room under it`() = assertRoom()

    @Test
    fun `the bar is as tall as its content, so the collapse ends on the collapsed row`() = assertExact()

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font the bar is as tall as its content`() = assertExact()

    private fun assertRoom() {
        show()

        val bar = composeRule.onNodeWithTag(BAR).getUnclippedBoundsInRoot()
        val status = composeRule.onNodeWithText(ONLINE).getUnclippedBoundsInRoot()
        assertDp(PingogramSpacing().extraLarge, bar.bottom - status.bottom)
    }

    private fun assertExact() {
        val behavior = show()

        val bar = composeRule.onNodeWithTag(BAR).getUnclippedBoundsInRoot()
        val avatar = composeRule.onNodeWithContentDescription(PHOTO, substring = true).getUnclippedBoundsInRoot()
        val collapsed = TopAppBarDefaults.LargeAppBarCollapsedHeight
        // Material takes the collapse's length from the expanded height it is given.
        val limit = with(composeRule.density) { -behavior.state.heightOffsetLimit.toDp() }
        assertDp(bar.bottom - collapsed, limit)
        // The name's autosizing lays it out up to a pixel shorter than its line measures at large font scales.
        assertDp(collapsed, avatar.top, pixels = 1)
    }

    private fun show(): TopAppBarScrollBehavior {
        lateinit var behavior: TopAppBarScrollBehavior
        val header = ProfilePreviewData.content.header.copy(profileColor = PROFILE_COLOR)
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                Column {
                    ProfileTopBar(header, behavior, onBack = {}, modifier = Modifier.testTag(BAR))
                }
            }
        }
        composeRule.waitForIdle()
        return behavior
    }

    /** [expected] and [actual] in whole pixels, at most [pixels] apart. */
    private fun assertDp(
        expected: Dp,
        actual: Dp,
        pixels: Int = 0,
    ) {
        val (want, got) = with(composeRule.density) { expected.roundToPx() to actual.roundToPx() }
        assertTrue("expected $expected but was $actual", abs(want - got) <= pixels)
    }

    private companion object {
        const val BAR = "bar"
        const val ONLINE = "online"
        const val PHOTO = "Profile photo"
        const val PROFILE_COLOR = 5
    }
}
