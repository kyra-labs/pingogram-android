package dev.kyralabs.pingogram.core.ui.transition

import android.animation.ValueAnimator
import android.content.ComponentName
import android.graphics.Region
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.MAX_CORNER_PARTS
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * [sharedMediaBounds] and [sharedMediaViewerBounds]: nothing without the scopes the app's `NavHost` provides
 * (previews, a screen's own tests), nor with reduced motion or when disabled; with them, the container transform runs
 * between two contents of the same message and ends with the target shown, a bubble publishes its media's corners
 * ([SharedMediaShapes]), and the viewer's corners morph from and back to exactly those.
 */
@RunWith(RobolectricTestRunner::class)
class SharedMediaTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun restoreAnimations() {
        setAnimatorDurationScale(1f)
    }

    /** What [sharedMediaBounds] makes of this modifier in [content]'s scopes. */
    private fun Modifier.sharedIn(
        enabled: Boolean = true,
        content: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ): Modifier {
        val base = this
        lateinit var shared: Modifier
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                content {
                    shared = base.sharedMediaBounds(MESSAGE, MaterialTheme.shapes.large, enabled)
                    Box(shared.testTag(TAG))
                }
            }
        }
        composeRule.waitForIdle()
        return shared
    }

    @Test
    fun `without the scopes nothing is shared, and the content shows`() {
        val base = Modifier.size(48.dp)

        assertSame(base, base.sharedIn())
        composeRule.onNodeWithTag(TAG).assertIsDisplayed()
    }

    @Test
    fun `without a destination's scope nothing is shared`() {
        val base = Modifier.size(48.dp)

        val shared =
            base.sharedIn { content ->
                SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) { content() }
                }
            }

        assertSame(base, shared)
    }

    @Test
    fun `in both scopes a bubble's media is ready to share, its corners published`() {
        val base = Modifier.size(48.dp)

        assertNotSame(base, base.sharedIn { content -> InScopes(content) })
    }

    @Test
    fun `disabled, nothing is shared`() {
        val base = Modifier.size(48.dp)

        assertSame(base, base.sharedIn(enabled = false) { content -> InScopes(content) })
    }

    @Test
    fun `with reduced motion nothing is shared`() {
        setAnimatorDurationScale(0f)
        check(!ValueAnimator.areAnimatorsEnabled())
        val base = Modifier.size(48.dp)

        assertSame(base, base.sharedIn { content -> InScopes(content) })
    }

    @Test
    fun `the transform between two contents of one message ends with the target shown`() {
        var showViewer by mutableStateOf(false)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                        AnimatedContent(targetState = showViewer, label = "destinations") { viewer ->
                            ProvideNavAnimatedVisibilityScope(this) {
                                val size = if (viewer) 200.dp else 48.dp
                                val shape = MaterialTheme.shapes.large
                                Box(
                                    Modifier
                                        .size(size)
                                        .then(
                                            if (viewer) {
                                                Modifier.sharedMediaViewerBounds(MESSAGE)
                                            } else {
                                                Modifier.sharedMediaBounds(MESSAGE, shape)
                                            },
                                        ).testTag(if (viewer) "viewer" else "bubble"),
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithTag("bubble").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        showViewer = true
        repeat(FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("viewer").assertIsDisplayed()
        composeRule.onNodeWithTag("bubble").assertDoesNotExist()

        showViewer = false
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble").assertIsDisplayed()
        composeRule.onNodeWithTag("viewer").assertDoesNotExist()
    }

    @Test
    fun `a bubble below the viewer's overlay gives its media to the viewer and takes it back`() {
        var showViewer by mutableStateOf(false)
        lateinit var shapes: SharedMediaShapes
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SharedTransitionLayout {
                    ProvideSharedTransitionScope(this) {
                        shapes = LocalSharedMediaShapes.current!!
                        // The conversation stays composed; the viewer comes and goes above it, as an overlay does.
                        Box {
                            Box(
                                Modifier
                                    .size(
                                        48.dp,
                                    ).sharedMediaBounds(MESSAGE, MaterialTheme.shapes.large)
                                    .testTag("bubble"),
                            )
                            AnimatedVisibility(visible = showViewer, label = "overlay") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    Box(Modifier.size(200.dp).sharedMediaViewerBounds(MESSAGE).testTag("viewer"))
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertFalse(shapes.isInViewer(MESSAGE))

        showViewer = true
        composeRule.waitForIdle()

        assertTrue(shapes.isInViewer(MESSAGE))
        composeRule.onNodeWithTag("viewer").assertIsDisplayed()

        showViewer = false
        composeRule.waitForIdle()

        assertFalse(shapes.isInViewer(MESSAGE))
        composeRule.onNodeWithTag("viewer").assertDoesNotExist()
        composeRule.onNodeWithTag("bubble").assertIsDisplayed()
    }

    @Test
    fun `a bubble sets up its side of the transform only while a viewer's page shows its media`() {
        var showViewer by mutableStateOf(false)
        lateinit var bubble: Modifier
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SharedTransitionLayout {
                    ProvideSharedTransitionScope(this) {
                        Box {
                            bubble = Modifier.size(48.dp).sharedMediaBounds(MESSAGE, MaterialTheme.shapes.large)
                            Box(bubble)
                            AnimatedVisibility(visible = showViewer, label = "overlay") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    Box(Modifier.size(200.dp).sharedMediaViewerBounds(MESSAGE))
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        // Its size and its published corners: nothing of the transform.
        val idle = bubble.elementCount()

        showViewer = true
        composeRule.waitForIdle()
        val inViewer = bubble.elementCount()
        showViewer = false
        composeRule.waitForIdle()

        assertEquals(2, idle)
        assertTrue("$inViewer elements while shared", inViewer > idle)
        assertEquals(idle, bubble.elementCount())
    }

    private fun Modifier.elementCount() = foldIn(0) { count, _ -> count + 1 }

    @Test
    fun `a bubble whose media is opening sets up its side before the viewer's page composes`() {
        var showViewer by mutableStateOf(false)
        lateinit var shapes: SharedMediaShapes
        lateinit var bubble: Modifier
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SharedTransitionLayout {
                    ProvideSharedTransitionScope(this) {
                        shapes = LocalSharedMediaShapes.current!!
                        Box {
                            bubble = Modifier.size(48.dp).sharedMediaBounds(MESSAGE, MaterialTheme.shapes.large)
                            Box(bubble)
                            AnimatedVisibility(visible = showViewer, label = "overlay") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    Box(Modifier.size(200.dp).sharedMediaViewerBounds(MESSAGE))
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val idle = bubble.elementCount()

        composeRule.runOnUiThread { shapes.opening(MESSAGE) }
        composeRule.waitForIdle()
        val opening = bubble.elementCount()
        showViewer = true
        composeRule.waitForIdle()
        showViewer = false
        composeRule.waitForIdle()

        assertTrue("$opening elements while opening", opening > idle)
        // The page took it over as it came, and once it left, nothing is opening any more.
        assertEquals(idle, bubble.elementCount())
    }

    @Test
    fun `a viewer page that comes while its overlay is on its way in shares its media only once it is in`() {
        var showViewer by mutableStateOf(false)
        var pageArrived by mutableStateOf(false)
        lateinit var shapes: SharedMediaShapes
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SharedTransitionLayout {
                    ProvideSharedTransitionScope(this) {
                        shapes = LocalSharedMediaShapes.current!!
                        Box {
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .sharedMediaBounds(MESSAGE, MaterialTheme.shapes.large)
                                    .testTag("bubble"),
                            )
                            AnimatedVisibility(visible = showViewer, label = "overlay") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    // The first page comes late, as when TDLib answers after the overlay's hold.
                                    if (pageArrived) {
                                        Box(Modifier.size(200.dp).sharedMediaViewerBounds(MESSAGE).testTag("viewer"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        showViewer = true
        repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
        pageArrived = true
        // With the clock held, the page's state reaches the composition only once announced.
        Snapshot.sendApplyNotifications()
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }

        assertFalse("shared mid-way in", shapes.isInViewer(MESSAGE))
        composeRule.onNodeWithTag("bubble").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertTrue("not shared once in", shapes.isInViewer(MESSAGE))
        composeRule.onNodeWithTag("viewer").assertIsDisplayed()

        showViewer = false
        composeRule.waitForIdle()

        assertFalse(shapes.isInViewer(MESSAGE))
        composeRule.onNodeWithTag("bubble").assertIsDisplayed()
    }

    @Test
    fun `a bubble publishes its media's corners for the viewer while it is laid out`() {
        var shown by mutableStateOf(true)
        lateinit var shapes: SharedMediaShapes
        lateinit var bubbleShape: CornerBasedShape
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                bubbleShape = MaterialTheme.shapes.extraLarge.copy(bottomEnd = ZeroCornerSize)
                InScopes {
                    shapes = LocalSharedMediaShapes.current!!
                    if (shown) Box(Modifier.size(48.dp).sharedMediaBounds(MESSAGE, bubbleShape))
                    Box(Modifier.size(48.dp).sharedMediaViewerBounds(OTHER_MESSAGE))
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(bubbleShape, shapes[MESSAGE])
        // The viewer's side publishes nothing.
        assertNull(shapes[OTHER_MESSAGE])

        shown = false
        composeRule.waitForIdle()

        assertNull(shapes[MESSAGE])
    }

    @Test
    fun `a bubble that leaves keeps the shape another bubble of its message published since`() {
        var first by mutableStateOf(true)
        lateinit var shapes: SharedMediaShapes
        lateinit var secondShape: CornerBasedShape
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                secondShape = MaterialTheme.shapes.extraSmall
                InScopes {
                    shapes = LocalSharedMediaShapes.current!!
                    if (first) Box(Modifier.size(48.dp).sharedMediaBounds(MESSAGE, MaterialTheme.shapes.large))
                    Box(Modifier.size(48.dp).sharedMediaBounds(MESSAGE, secondShape))
                }
            }
        }
        composeRule.waitForIdle()

        first = false
        composeRule.waitForIdle()

        assertEquals(secondShape, shapes[MESSAGE])
    }

    @Test
    fun `the viewer's media starts from and ends on exactly the bubble's corners`() {
        val bubble = RoundedCornerShape(CORNER_PX)
        val shapes = SharedMediaShapes()
        val publish = PublishedMediaShapeNode(shapes, MESSAGE, bubble)
        shapes.publish(publish)
        var fraction = 0f
        val counterpart = viewerCounterpart(shapes, MESSAGE)
        val size = Size(SIZE_PX, SIZE_PX)

        // The viewer's media clips its corners in layers (morphingCorners): the corner shows where every layer does.
        fun cornerCovered(): Boolean =
            (0 until MAX_CORNER_PARTS).all { part ->
                val layer = CornerMorph(counterpart(), FullBleedShape).layer(fraction, part, size, Density(1f))
                layer == null || layer.createOutline(size, LayoutDirection.Ltr, Density(1f)).covers(Offset(1f, 1f))
            }

        // In the bubble (as the viewer opens and once it has closed): the bubble's round corner.
        assertFalse(cornerCovered())
        fraction = 1f
        // Full screen: square.
        assertTrue(cornerCovered())

        shapes.withdraw(publish)
        fraction = 0f
        // With no bubble to go back to, nothing to morph from: square throughout.
        assertTrue(cornerCovered())
    }

    @Test
    fun `the clip toward the conversation's viewport is none at the viewer and the viewport at the bubble`() {
        val viewport = Rect(0f, 100f, 400f, 700f)
        val full = Rect(0f, 0f, 400f, 800f)

        assertNull(viewportClip(null, full, 1f))
        assertNull(viewportClip(viewport, full, 0f))
        assertEquals(viewport, viewportClip(viewport, full, 1f))
        // Halfway, between the whole screen the media fills and the viewport.
        assertEquals(Rect(0f, 50f, 400f, 750f), viewportClip(viewport, full, 0.5f))
        // A spring's overshoot stays within the two.
        assertEquals(viewport, viewportClip(viewport, full, 1.2f))
    }

    @Test
    fun `media near its bubble is cut where the bars cover the messages`() {
        val viewports = SharedMediaViewports()
        val node = SharedMediaViewportNode(PaddingValues())
        lateinit var state: SharedTransitionScope.SharedContentState
        composeRule.setContent {
            SharedTransitionLayout { state = rememberSharedContentState(MESSAGE) }
        }
        composeRule.waitForIdle()
        val viewport = Rect(0f, 20f, SIZE_PX, SIZE_PX - 20f)
        node.setBoundsForTest(viewport)
        viewports.placed(node)
        var fraction = 1f
        val bubbleSide =
            ViewportClip(ViewportClipping(viewports, atBubbleWhenShown = true)) { fraction }
        val bounds = Rect(0f, 0f, SIZE_PX, SIZE_PX)

        fun covered(y: Int): Boolean {
            val path = bubbleSide.getClipPath(state, bounds, LayoutDirection.Ltr, Density(1f)).asAndroidPath()
            val region = Region().apply { setPath(path, Region(0, 0, SIZE_PX.toInt(), SIZE_PX.toInt())) }
            // A rectangle, which the renderer clips to without a mask.
            assertTrue(region.isRect)
            return region.contains(SIZE_PX.toInt() / 2, y)
        }

        // At its bubble: only within the messages, not under the top bar or the composer.
        assertFalse(covered(10))
        assertTrue(covered(50))
        assertFalse(covered(90))
        // At the viewer: the whole of it.
        fraction = 0f
        assertTrue(covered(10))
        assertTrue(covered(90))
        // Without a conversation on screen nothing is cut.
        viewports.removed(node)
        fraction = 1f
        assertTrue(covered(10))
    }

    @Test
    fun `the message list publishes where it shows its messages, and withdraws it as it leaves`() {
        var shown by mutableStateOf(true)
        var shapes: SharedMediaShapes? = null
        var density = 1f
        composeRule.setContent {
            density = LocalDensity.current.density
            InScopes {
                shapes = LocalSharedMediaShapes.current
                if (shown) {
                    Box(
                        Modifier
                            .padding(top = 100.dp)
                            .size(200.dp, 300.dp)
                            .sharedMediaViewport(PaddingValues(top = 10.dp, bottom = 20.dp)),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val viewport = Rect(0f, 110f * density, 200f * density, 380f * density)
        assertEquals(viewport, checkNotNull(shapes).viewports.current)
        // Media at its bubble shows only its part within the viewport, and nothing outside it.
        assertEquals(viewport, checkNotNull(shapes).clipAtBubble(Rect(0f, 0f, 1000f * density, 1000f * density)))
        assertNull(checkNotNull(shapes).clipAtBubble(Rect(0f, 0f, 100f * density, 100f * density)))

        shown = false
        composeRule.waitForIdle()
        assertNull(checkNotNull(shapes).viewports.current)
    }

    /**
     * [content] in a shared transition layout ([ProvideSharedTransitionScope], with its [SharedMediaShapes]) and a
     * destination's animated visibility scope, as in the app.
     */
    @Composable
    private fun InScopes(content: @Composable () -> Unit) {
        SharedTransitionLayout {
            ProvideSharedTransitionScope(this) {
                AnimatedVisibility(visible = true, label = "destination") {
                    ProvideNavAnimatedVisibilityScope(this) { content() }
                }
            }
        }
    }

    /**
     * Sets the animator duration scale as the system's developer setting does: 0 turns animations off. The platform's
     * setter is hidden from the SDK, so it is called by reflection.
     */
    private companion object {
        const val MESSAGE = 42L
        const val OTHER_MESSAGE = 43L
        const val SIZE_PX = 100f
        const val CORNER_PX = 40f
        const val TAG = "media"
        const val FRAMES = 10
    }
}
