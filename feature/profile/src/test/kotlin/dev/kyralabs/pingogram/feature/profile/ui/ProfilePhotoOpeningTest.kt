package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightCorners
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A tap on the picture in a profile's header ([ProfileHeaderPicture]), what a press does to it, and where a flight to
 * the viewer finds it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfilePhotoOpeningTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val pictures = HeaderPictures { _, side -> createBitmap(side, side) }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val opened = mutableListOf<Long>()

    @Test
    fun `a tap opens the photo`() {
        show()

        composeRule.onNodeWithContentDescription(HEADER).performClick()

        assertEquals(listOf(1L), opened)
    }

    @Test
    fun `screen readers hear an image that can be opened`() {
        show()

        composeRule
            .onNodeWithContentDescription(HEADER)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
            .assert(SemanticsMatcher("opens") { node -> node.clickLabel == "Open photo" })
    }

    @Test
    fun `a picture made of initials can't be opened`() {
        show(photo = null)

        composeRule.onNodeWithContentDescription(HEADER).assertHasNoClickAction()
    }

    @Test
    fun `where nothing opens photos, it can't be tapped`() {
        show(opens = false)

        composeRule.onNodeWithContentDescription(HEADER).assertHasNoClickAction()
        assertNull(flight.origin(headerKey(1)))
    }

    @Test
    fun `a press makes the circle 0,7 as round, and letting go outside puts it back`() {
        show()
        assertEquals(MediaFlightCorners.all(1f), cornersOf(headerKey(1)))

        press()
        assertEquals(PRESSED, cornersOf(headerKey(1)).topLeft, TOLERANCE)

        letGoOutside()
        assertEquals(MediaFlightCorners.all(1f), cornersOf(headerKey(1)))
        assertEquals(emptyList<Long>(), opened)
    }

    @Test
    fun `with reduced motion a press changes no shape`() {
        setAnimatorDurationScale(0f)
        try {
            show()
            press()
            assertEquals(MediaFlightCorners.all(1f), cornersOf(headerKey(1)))
        } finally {
            setAnimatorDurationScale(1f)
        }
    }

    @Test
    fun `a flight leaves with the picture that shows`() {
        show()
        assertNull(flight.originPicture(headerKey(1)))

        pictures.small.complete(Unit)
        composeRule.waitForIdle()
        assertEquals(SMALL_SIDE, flight.originPicture(headerKey(1))?.width)

        pictures.big.complete(Unit)
        composeRule.waitForIdle()
        val side = with(composeRule.density) { 120.dp.roundToPx() }
        assertEquals(side, flight.originPicture(headerKey(1))?.width)
    }

    private fun show(
        photo: ProfilePhoto? = pictures.photo.copy(id = 1),
        opens: Boolean = true,
    ) {
        val header = ProfilePreviewData.content.header.copy(photo = photo)
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                CompositionLocalProvider(LocalMediaFlight provides flight, LocalMediaFlightChat provides USER) {
                    ProfileTopBar(
                        header = header,
                        scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                        onBack = null,
                        onOpenPhoto = { id: Long -> opened += id }.takeIf { opens },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun press() {
        composeRule.onNodeWithContentDescription(HEADER).performTouchInput { down(center) }
        // Longer than a tap waits to become a press in a page that scrolls.
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
    }

    private fun letGoOutside() {
        composeRule.onNodeWithContentDescription(HEADER).performTouchInput {
            moveTo(bottomCenter.copy(y = bottom * 2))
            up()
        }
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()
    }

    private fun cornersOf(key: MediaFlightKey) = checkNotNull(flight.origin(key)).corners

    private fun headerKey(photo: Long) = MediaFlightKey(USER, photo, MediaFlightPlace.ProfileHeader)

    private val SemanticsNode.clickLabel: String? get() = config.getOrNull(SemanticsActions.OnClick)?.label

    private companion object {
        const val USER = 42L
        const val HEADER = "Profile photo of Ada Lovelace"
        const val PRESSED = 0.7f
        const val TOLERANCE = 0.005f
        const val SMALL_SIDE = 160
        const val SETTLED_MILLIS = 1_000L
    }
}
