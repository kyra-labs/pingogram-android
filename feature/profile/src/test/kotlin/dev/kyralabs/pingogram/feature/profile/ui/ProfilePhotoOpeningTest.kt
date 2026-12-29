package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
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
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightEnd
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightSpecs
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A tap on the picture in a profile's header ([ProfileHeaderPicture]) or on a photo of its carousel
 * ([ProfilePhotosCarousel]), what a press does to them, and where a flight to the viewer finds them.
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
    private var photos by mutableStateOf(photos(loaded = 4))
    private val opened = mutableListOf<Pair<Long, MediaFlightPlace>>()
    private lateinit var scope: CoroutineScope

    @Test
    fun `a tap opens the photo that was tapped, from where it is`() {
        show()

        composeRule.onNodeWithContentDescription(HEADER).performClick()
        composeRule.onNodeWithContentDescription(SECOND).performClick()

        assertEquals(listOf(1L to MediaFlightPlace.ProfileHeader, 2L to MediaFlightPlace.ProfileCarousel), opened)
    }

    @Test
    fun `screen readers hear an image that can be opened`() {
        show()

        listOf(HEADER, SECOND).forEach {
            composeRule
                .onNodeWithContentDescription(it)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
                .assert(SemanticsMatcher("opens") { node -> node.clickLabel == "Open photo" })
        }
    }

    @Test
    fun `a picture made of initials can't be opened`() {
        show(photo = null)

        composeRule.onNodeWithContentDescription(HEADER).assertHasNoClickAction()
    }

    @Test
    fun `where nothing opens photos, none can be tapped`() {
        show(opens = false)

        composeRule.onNodeWithContentDescription(HEADER).assertHasNoClickAction()
        composeRule.onNodeWithContentDescription(SECOND).assertHasNoClickAction()
        assertNull(flight.origin(headerKey(1)))
    }

    @Test
    fun `a press makes the circle 0,7 as round and a photo's corners large, and letting go outside puts them back`() {
        show()
        assertEquals(MediaFlightCorners.all(1f), cornersOf(headerKey(1)))
        val extraLarge = cornersOf(carouselKey(2)).topLeft

        press(HEADER)
        press(SECOND)
        assertEquals(PRESSED, cornersOf(headerKey(1)).topLeft, TOLERANCE)
        // Material's extraLarge corners are 28 dp, its large ones 16.
        assertEquals(extraLarge * 16 / 28, cornersOf(carouselKey(2)).topLeft, TOLERANCE)

        letGoOutside(HEADER)
        letGoOutside(SECOND)
        assertEquals(MediaFlightCorners.all(1f), cornersOf(headerKey(1)))
        assertEquals(extraLarge, cornersOf(carouselKey(2)).topLeft, TOLERANCE)
        assertEquals(emptyList<Any>(), opened)
    }

    @Test
    fun `with reduced motion a press changes no shape`() {
        setAnimatorDurationScale(0f)
        try {
            show()
            val extraLarge = cornersOf(carouselKey(2)).topLeft
            press(HEADER)
            press(SECOND)
            assertEquals(MediaFlightCorners.all(1f), cornersOf(headerKey(1)))
            assertEquals(extraLarge, cornersOf(carouselKey(2)).topLeft, TOLERANCE)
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

    @Test
    fun `a photo cut off at the window's edge leaves from what shows of it, square there`() {
        show()

        val (cut, corners) = cutPhoto().let { it to it.corners }
        assertEquals(
            composeRule.activity.window.decorView.width
                .toFloat(),
            cut.visible.right,
            0f,
        )
        assertEquals(listOf(0f, 0f), listOf(corners.topRight, corners.bottomRight))
        assertTrue(corners.topLeft > 0f && corners.bottomLeft > 0f)
    }

    @Test
    fun `right to left, it is cut off at the left`() {
        show(variant = ScreenshotVariant.Rtl)

        val (cut, corners) = cutPhoto().let { it to it.corners }
        assertEquals(0f, cut.visible.left, 0f)
        assertEquals(listOf(0f, 0f), listOf(corners.topLeft, corners.bottomLeft))
        assertTrue(corners.topRight > 0f && corners.bottomRight > 0f)
    }

    /** The last photo of the carousel of which anything shows. */
    private fun cutPhoto(): MediaFlightEnd = (1L..4L).mapNotNull { flight.origin(carouselKey(it)) }.last()

    @Test
    fun `the carousel brings the photo that the viewer shows into view, but not the one that was tapped`() {
        photos = photos(loaded = 9)
        show()
        val before = flight.origin(carouselKey(2))

        open(carouselKey(2))
        assertEquals(before, flight.origin(carouselKey(2)))
        assertNull(flight.origin(carouselKey(9)))

        flight.away = carouselKey(9)
        composeRule.waitForIdle()
        val shown = checkNotNull(flight.origin(carouselKey(9)))
        // Whole: the item is wider than its photo by the gap to the next.
        val side = with(composeRule.density) { 120.dp.toPx() }
        assertEquals(Size(side, side), shown.visible.size)
    }

    @Test
    fun `a photo the carousel has yet to load comes into view once it has`() {
        photos = photos(loaded = 4, total = 9)
        show()
        open(headerKey(1))

        flight.away = carouselKey(9)
        composeRule.waitForIdle()
        assertNull(flight.origin(carouselKey(9)))

        photos = photos(loaded = 9)
        composeRule.waitForIdle()
        assertNotNull(flight.origin(carouselKey(9)))
    }

    private fun show(
        photo: ProfilePhoto? = pictures.photo.copy(id = 1),
        opens: Boolean = true,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
    ) {
        val header = ProfilePreviewData.content.header.copy(photo = photo)
        composeRule.setContent {
            scope = rememberCoroutineScope()
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalMediaFlight provides flight, LocalMediaFlightChat provides USER) {
                    Column {
                        ProfileTopBar(
                            header = header,
                            scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                            onBack = null,
                            onOpenPhoto = { id: Long -> open(id, MediaFlightPlace.ProfileHeader) }.takeIf { opens },
                        )
                        ProfilePhotosCarousel(
                            photos = photos,
                            onEvent = {},
                            margin = 16.dp,
                            onOpenPhoto = { id: Long -> open(id, MediaFlightPlace.ProfileCarousel) }.takeIf { opens },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun open(
        id: Long,
        place: MediaFlightPlace,
    ) {
        opened += id to place
    }

    /** Has the viewer rest open on [key]'s photo. */
    private fun open(key: MediaFlightKey) {
        flight.away = key
        scope.launch { flight.open({ flight.origin(key) }, { null }, MediaFlightSpecs(snap(), snap(), snap())) }
        composeRule.waitForIdle()
        assertEquals(MediaFlightPhase.Open, flight.phase)
    }

    /** Each picture has a finger of its own. */
    private fun press(description: String) {
        composeRule.onNodeWithContentDescription(description).performTouchInput { down(finger(description), center) }
        // Longer than a tap waits to become a press in a page that scrolls.
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
    }

    private fun letGoOutside(description: String) {
        composeRule.onNodeWithContentDescription(description).performTouchInput {
            moveTo(finger(description), bottomCenter.copy(y = bottom * 2))
            up(finger(description))
        }
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()
    }

    private fun finger(description: String) = if (description == HEADER) 0 else 1

    private fun cornersOf(key: MediaFlightKey) = checkNotNull(flight.origin(key)).corners

    private fun headerKey(photo: Long) = MediaFlightKey(USER, photo, MediaFlightPlace.ProfileHeader)

    private fun carouselKey(photo: Long) = MediaFlightKey(USER, photo, MediaFlightPlace.ProfileCarousel)

    private fun photos(
        loaded: Int,
        total: Int = loaded,
    ): ProfilePhotos {
        val photo =
            ProfilePreviewData.content.photos.items
                .first()
                .photo
        return ProfilePhotos((1L..loaded).map { ProfilePhotoItem(it, photo) }.toImmutableList(), total)
    }

    private val SemanticsNode.clickLabel: String? get() = config.getOrNull(SemanticsActions.OnClick)?.label

    private companion object {
        const val USER = 42L
        const val HEADER = "Profile photo of Ada Lovelace"
        const val SECOND = "Profile photo 2 of 4"
        const val PRESSED = 0.7f
        const val TOLERANCE = 0.005f
        const val SMALL_SIDE = 160
        const val SETTLED_MILLIS = 1_000L
    }
}
