package dev.kyralabs.pingogram.ui

import android.app.Application
import android.graphics.drawable.RippleDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/**
 * [navigationTabRippleRadius] in the floating navigation bar: a tab's ripple covers its pill as wide as it gets once
 * selected (issue 1898). On Android 14 a ripple also keeps the middle it started with; on Android 11 it follows the
 * tab's middle and has a hard edge, as Samsung's still does. On a phone 360 dp wide the tabs not selected show icons
 * only, so a tab grows most.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = NARROW, sdk = [ANDROID_11, ANDROID_14])
class NavigationTabRippleTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var selected by mutableStateOf(TopLevelDestination.Chats)

    // What Android keeps of a press: the ripple's middle and radius

    @Test
    fun `with icons only, the ripple reaches the far end of the selected pill`() = assertReachesFarEnd()

    @Test
    @Config(qualifiers = WIDE)
    fun `with labels, the ripple reaches the far end of the selected pill`() = assertReachesFarEnd()

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font size, the ripple reaches the far end of the selected pill`() = assertReachesFarEnd()

    @Test
    fun `right to left, the ripple reaches the far end of the selected pill`() =
        assertReachesFarEnd(LayoutDirection.Rtl)

    // What it covers, drawn

    @Test
    @Config(sdk = [ANDROID_11])
    fun `a tab pressed at its start is covered to both ends once selected`() {
        setBar()
        press(CONTACTS) { Offset(1f, centerY) }
        selected = TopLevelDestination.Contacts

        assertCovered(CONTACTS)
    }

    @Test
    @Config(sdk = [ANDROID_11])
    fun `a tab pressed at its end is covered to both ends once selected`() {
        setBar()
        press(CONTACTS) { Offset(width - 1f, centerY) }
        selected = TopLevelDestination.Contacts

        assertCovered(CONTACTS)
    }

    @Test
    @Config(sdk = [ANDROID_11])
    fun `the tab already selected is covered to both ends`() {
        setBar()
        press(CHATS) { Offset(1f, centerY) }

        assertCovered(CHATS)
    }

    @Test
    @Config(sdk = [ANDROID_11])
    fun `Settings held for the account menu is covered to both ends`() {
        val menu = AccountMenuActions(PreviewMenu, onSwitch = {}, onAdd = {})
        setBar(accountMenu = menu)
        press(SETTINGS) { Offset(1f, centerY) }
        settle(SETTINGS)

        composeRule.onNode(hasText("Grace Hopper")).assertExists()
        assertCovered(SETTINGS)
    }

    @Test
    fun `a tap recomposes the two tabs it changes once each, and none while its ripple runs`() {
        setBar()
        val counter = RecompositionCounter()
        counter.start()
        composeRule.mainClock.autoAdvance = false

        press(CONTACTS) { center }
        repeat(TAP_FRAMES) { frame(CONTACTS) }
        composeRule.onNodeWithTag(CONTACTS).performTouchInput { up() }
        settle(CONTACTS)

        assertEquals(TopLevelDestination.Contacts, selected)
        val tabs = counter.recomposedOwnFunctions.count { it.endsWith(".NavigationTab") }
        assertTrue("${counter.recomposedOwnFunctions}", tabs <= CHANGED_TABS)
    }

    /** A press on Contacts gives a ripple that reaches its pill's far corner once selected, and not further. */
    private fun assertReachesFarEnd(direction: LayoutDirection = LayoutDirection.Ltr) {
        setBar(direction)
        press(CONTACTS) { Offset(1f, centerY) }
        composeRule.waitForIdle()
        val ripple = ripples().single()
        val middle = ripple.bounds.exactCenterX()
        val radius = ripple.radius.toFloat()

        selected = TopLevelDestination.Contacts
        val pill = settle(CONTACTS)

        val needed = hypot(pill.width - middle, ripple.bounds.exactCenterY())
        assertEquals("The ripple's radius", needed, radius, ROUNDING)
        assertEquals("The same ripple once selected", radius, ripples().single().radius.toFloat(), 0f)
    }

    /**
     * The whole of [tab]'s pill shows the ripple of the finger held on it, once it and the tab have grown: every pixel
     * around the icon and the label, which the ripple has the color of.
     */
    private fun assertCovered(tab: String) {
        val held = settle(tab)
        composeRule.onNodeWithTag(tab).performTouchInput { cancel() }
        val still = settle(tab)

        assertEquals(still.width to still.height, held.width to held.height)
        val around = still.pill().filter { (x, y) -> still[x, y] == still[still.width / 2, still.pillTop() + 2] }
        val missing = around.filter { (x, y) -> still[x, y] == held[x, y] }
        assertTrue("${missing.size} of ${around.size} pixels not covered", missing.isEmpty())
    }

    /** The pixels within the pill of this picture of a tab, but for its edge. */
    private fun PixelMap.pill(): List<Pair<Int, Int>> {
        val radius = height / 2f - pillTop()
        val pixels = (0 until width).flatMap { x -> (0 until height).map { x to it } }
        return pixels.filter { (x, y) ->
            val pastStraight = maxOf(radius - x, x - (width - radius), 0f)
            hypot(pastStraight, y - height / 2f) < radius - 2
        }
    }

    /** The tab takes touches above and below its pill. */
    private fun PixelMap.pillTop(): Int = (height - with(composeRule.density) { PILL_HEIGHT.roundToPx() }) / 2

    private fun setBar(
        direction: LayoutDirection = LayoutDirection.Ltr,
        accountMenu: AccountMenuActions? = null,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PingogramTheme(dynamicColor = false) {
                    Box(Modifier.fillMaxSize()) {
                        PingogramNavigationBar(
                            selected = selected,
                            onSelect = { selected = it },
                            accountMenu = accountMenu,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun press(
        tab: String,
        at: TouchInjectionScope.() -> Offset,
    ) {
        composeRule.onNodeWithTag(tab).performTouchInput { down(at()) }
    }

    /**
     * [tab] once it and its ripple stand still. A ripple only moves on in frames that are drawn, and by the time they
     * really take, so no fixed number of them is enough.
     */
    private fun settle(tab: String): PixelMap {
        composeRule.mainClock.autoAdvance = false
        val first = List(SWITCH_FRAMES) { frame(tab) }
        var last = first.last()
        var still = 0
        var drawn = first.size
        while (still < STILL_FRAMES) {
            val next = frame(tab)
            still = if (next.buffer.contentEquals(last.buffer)) still + 1 else 0
            last = next
            drawn++
            check(drawn < MOST_FRAMES) { "Still moving after $drawn frames" }
        }
        composeRule.mainClock.autoAdvance = true
        return last
    }

    /** Draws the next frame of the tabs' clock and of Android's. */
    private fun frame(tab: String): PixelMap {
        composeRule.mainClock.advanceTimeByFrame()
        ShadowLooper.idleMainLooper(FRAME_MILLIS, TimeUnit.MILLISECONDS)
        return image(tab)
    }

    private fun image(tab: String): PixelMap = composeRule.onNodeWithTag(tab).captureToImage().toPixelMap()

    /** The ripples Compose has Android draw, each the background of a view of its own. */
    private fun ripples(): List<RippleDrawable> =
        composeRule.activity.window.decorView.allViews
            .mapNotNull { it.background as? RippleDrawable }
            .toList()

    private companion object {
        const val CHATS = "nav_chats"
        const val CONTACTS = "nav_contacts"
        const val SETTINGS = "nav_settings"

        val PILL_HEIGHT = 40.dp

        /** Of the tab's widths and of the radius to whole pixels. */
        const val ROUNDING = 2f

        const val CHANGED_TABS = 2
        const val FRAME_MILLIS = 16L

        /** How long a finger stays down in a tap. */
        const val TAP_FRAMES = 5

        /** Enough for the tabs' springs to play out. */
        const val SWITCH_FRAMES = 40

        /** The ripple changes in every few frames until it is done. */
        const val STILL_FRAMES = 15
        const val MOST_FRAMES = 1000
    }
}

private const val NARROW = "w360dp-h780dp-xxhdpi"
private const val WIDE = "w411dp-h891dp-xxhdpi"
private const val ANDROID_11 = 30
private const val ANDROID_14 = 34
