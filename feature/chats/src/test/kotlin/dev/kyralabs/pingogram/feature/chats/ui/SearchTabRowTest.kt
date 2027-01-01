package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Search's tab row (`docs/DESIGN_SYSTEM.md` §13.4 "Tabs"): the indicator under the label of the page in view, between
 * two labels mid-swipe, left to right and right to left; the first tab where the field starts, on a phone and on a
 * wide window; and the tabs' accessibility.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SearchTabRowTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var pagerState: PagerState

    private val haptics = RecordingHaptics()

    private fun setTabs(direction: LayoutDirection = LayoutDirection.Ltr) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction, *haptics.provided()) {
                    pagerState = rememberPagerState { SearchFilter.entries.size }
                    Column {
                        SearchTabRow(pagerState, Modifier.fillMaxWidth())
                        HorizontalPager(pagerState, Modifier.fillMaxWidth().height(200.dp)) {}
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollTo(
        page: Int,
        offsetFraction: Float = 0f,
    ) {
        composeRule.runOnIdle { runBlocking { pagerState.scrollToPage(page, offsetFraction) } }
        composeRule.waitForIdle()
    }

    private fun indicator(): DpRect =
        composeRule.onNodeWithTag(SEARCH_TAB_INDICATOR_TEST_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun label(filter: SearchFilter): DpRect {
        val text = RuntimeEnvironment.getApplication().getString(filter.label)
        return composeRule.onNode(hasText(text), useUnmergedTree = true).getUnclippedBoundsInRoot()
    }

    private fun assertClose(
        expected: Dp,
        actual: Dp,
        what: String,
    ) = assertEquals(what, expected.value, actual.value, TOLERANCE)

    private fun assertUnder(label: DpRect) {
        val indicator = indicator()
        assertClose(label.left, indicator.left, "indicator start")
        assertClose(label.right, indicator.right, "indicator end")
    }

    private fun assertHalfwayBetween(
        from: DpRect,
        to: DpRect,
    ) {
        val indicator = indicator()
        assertClose((from.left + to.left) / 2, indicator.left, "indicator start")
        assertClose((from.right + to.right) / 2, indicator.right, "indicator end")
    }

    @Test
    fun `at rest the indicator spans the label of the page in view`() {
        setTabs()
        assertUnder(label(SearchFilter.Chats))

        scrollTo(SearchFilter.Contacts.ordinal)
        assertUnder(label(SearchFilter.Contacts))
    }

    @Test
    fun `a tap on another tab ticks once, on the tab in view and for a swipe there is nothing`() {
        setTabs()
        val contacts = RuntimeEnvironment.getApplication().getString(SearchFilter.Contacts.label)
        composeRule.onNodeWithText(contacts).performClick()
        composeRule.waitForIdle()
        assertUnder(label(SearchFilter.Contacts))
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)

        composeRule.onNodeWithText(contacts).performClick()
        scrollTo(SearchFilter.Posts.ordinal)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
    }

    @Test
    fun `mid-swipe the indicator is between the two labels, in both directions`() {
        setTabs()
        scrollTo(SearchFilter.Contacts.ordinal, 0.5f)
        assertHalfwayBetween(label(SearchFilter.Contacts), label(SearchFilter.Posts))

        scrollTo(SearchFilter.Contacts.ordinal, -0.5f)
        assertHalfwayBetween(label(SearchFilter.Contacts), label(SearchFilter.Apps))
    }

    @Test
    fun `right to left the indicator follows the labels too`() {
        setTabs(LayoutDirection.Rtl)
        assertUnder(label(SearchFilter.Chats))
        // The first tab starts at the right in a right-to-left layout.
        assertTrue(label(SearchFilter.Contacts).right < label(SearchFilter.Chats).left)

        scrollTo(SearchFilter.Contacts.ordinal)
        assertUnder(label(SearchFilter.Contacts))

        scrollTo(SearchFilter.Contacts.ordinal, 0.5f)
        assertHalfwayBetween(label(SearchFilter.Contacts), label(SearchFilter.Posts))
    }

    @Test
    @Config(qualifiers = EXPANDED)
    fun `on a wide window the first tab starts where the field does, and the indicator stays under its label`() {
        setTabs()
        val width = composeRule.activity.resources.configuration.screenWidthDp.dp
        val fieldStart = fieldInset(width, CONTENT_MAX_WIDTH, FIELD_MARGIN)
        val firstTab = composeRule.onNode(tabNode(SearchFilter.Chats)).getUnclippedBoundsInRoot()

        assertClose(fieldStart, firstTab.left, "first tab start")
        assertUnder(label(SearchFilter.Chats))
        scrollTo(SearchFilter.Links.ordinal)
        assertUnder(label(SearchFilter.Links))
    }

    @Test
    fun `the tabs pass the accessibility checks`() {
        setTabs()
        composeRule.assertAccessible()
    }

    @Test
    fun `the field's inset keeps the margin on a phone and centres the content on a wide window`() {
        assertEquals(12.dp, fieldInset(411.dp, 560.dp, 12.dp))
        assertEquals(152.dp, fieldInset(840.dp, 560.dp, 12.dp))
    }

    private fun tabNode(filter: SearchFilter) = hasText(RuntimeEnvironment.getApplication().getString(filter.label))

    private companion object {
        /** About a pixel, for bounds rounded to pixels. */
        const val TOLERANCE = 1f
        val CONTENT_MAX_WIDTH = 560.dp
        val FIELD_MARGIN = 12.dp
    }
}
