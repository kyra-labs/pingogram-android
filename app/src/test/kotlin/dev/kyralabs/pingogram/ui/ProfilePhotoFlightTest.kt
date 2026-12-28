package dev.kyralabs.pingogram.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.navigation.NavDestination.Companion.hasRoute
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.ProfileRoute
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.ProfileFixtures
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.di.DispatchersModule
import dev.kyralabs.pingogram.navigation.navigateToProfile
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.media.R as MediaR

/**
 * A profile photo's way between the profile and the full-screen viewer, in the whole app
 * (`docs/adr/0053-media-viewer-flight.md`, decision 12): out of the picture that was tapped, and back to its own place.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, DispatchersModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ProfilePhotoFlightTest : MediaViewerTransitionScaffold() {
    /** Holds TDLib's answers about the user's photos until completed; none unless set. */
    private var photosAnswered: CompletableDeferred<Unit>? = null

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        tdlib.also {
            it.on(TdApi.GetUserFullInfo::class, TdResult.Success(ProfileFixtures.userFullInfo(bio = "Analyst")))
            it.on(TdApi.GetUserProfilePhotos::class) { request ->
                photosAnswered?.await()
                val ids = (PHOTOS downTo 1L).drop(request.offset).take(request.limit)
                TdResult.Success(TdApi.ChatPhotos(PHOTOS.toInt(), ids.map(::profilePhoto).toTypedArray()))
            }
        }

    @BindValue
    @JvmField
    @field:Dispatcher(PingogramDispatchers.Default)
    val defaultDispatcher: CoroutineDispatcher = Dispatchers.Main

    @BindValue
    @JvmField
    @field:Dispatcher(PingogramDispatchers.IO)
    val ioDispatcher: CoroutineDispatcher = Dispatchers.Main

    @BindValue
    @JvmField
    @field:ApplicationScope
    val boundApplicationScope: CoroutineScope = applicationScope

    private val flight = MediaFlight()
    private val header = hasContentDescriptionExactly("Profile photo of Ada Lovelace")

    @Test
    fun `the header's picture flies to the viewer, and back to the header with the focus`() {
        showProfile()

        composeRule.onNode(header).performClick()
        frames(1)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertEquals(key(PHOTOS, MediaFlightPlace.ProfileHeader), flight.away)
        framesUntil(MediaFlightPhase.Open)
        assertTrue(placed(viewerPhoto(1)))

        back()
        frames(1)
        assertEquals(MediaFlightPhase.Closing, flight.phase)
        assertEquals(key(PHOTOS, MediaFlightPlace.ProfileHeader), flight.away)
        framesUntil(MediaFlightPhase.Idle)
        assertProfileBack()
        assertTrue("the picture has no focus", isFocused(header))
    }

    @Test
    fun `a photo far down the carousel flies at once, before TDLib has answered the viewer`() {
        showProfile()
        scrollCarouselTo(FAR)
        val answered = CompletableDeferred<Unit>().also { photosAnswered = it }

        composeRule.onNode(carouselPhoto(FAR)).performClick()
        frames(1)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        assertEquals(key(PHOTOS - FAR + 1, MediaFlightPlace.ProfileCarousel), flight.away)
        framesUntil(MediaFlightPhase.Open)
        assertEquals("the viewer has a page", 0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)

        answered.complete(Unit)
        awaitUntil("the photo's page") { placed(viewerPhoto(FAR)) }
    }

    @Test
    fun `another photo than the one that was opened lands in its place in the carousel`() {
        showProfile()
        composeRule.onNode(header).performClick()
        framesUntil(MediaFlightPhase.Open)

        // Far enough that the carousel has to come to it, under the viewer.
        (1..PAGED).forEach(::turnPageFrom)
        val key = key(PHOTOS - PAGED, MediaFlightPlace.ProfileCarousel)
        awaitUntil("the photo's place") { flight.away == key && flight.origin(key) != null }

        back()
        frames(1)
        assertEquals(MediaFlightPhase.Closing, flight.phase)
        framesUntil(MediaFlightPhase.Idle)
        assertProfileBack()
        assertTrue("the photo has no focus", isFocused(carouselPhoto(PAGED + 1)))
    }

    @Test
    @Config(qualifiers = "w1600dp-h1000dp-mdpi")
    fun `in the pane beside a conversation it flies out of the header there, and back`() {
        setApp(flight)
        giveAdaPhotos()
        awaitNode(adaRow)
        composeRule.onNode(adaRow).performClick()
        val title = SemanticsMatcher("opens the profile") { it.clickLabel == string(ChatR.string.chat_open_profile) }
        awaitNode(title)
        composeRule.onNode(title).performClick()
        awaitNode(carouselPhoto(1))
        composeRule.mainClock.autoAdvance = false

        composeRule.onNode(header).performClick()
        frames(1)
        assertEquals(MediaFlightPhase.Opening, flight.phase)
        framesUntil(MediaFlightPhase.Open)
        assertTrue(placed(viewerPhoto(1)))

        back()
        frames(1)
        assertEquals(MediaFlightPhase.Closing, flight.phase)
        framesUntil(MediaFlightPhase.Idle)
        assertTrue(navController.currentDestination?.hasRoute<ChatsRoute>() == true)
        assertTrue("the picture has no focus", isFocused(header))
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun `it flies in landscape with the largest font too`() {
        RuntimeEnvironment.setFontScale(LARGEST_FONT)
        // The carousel is below the window's edge.
        showProfile(until = header)

        composeRule.onNode(header).performClick()
        framesUntil(MediaFlightPhase.Open)
        assertTrue(placed(viewerPhoto(1)))

        back()
        frames(1)
        assertEquals(MediaFlightPhase.Closing, flight.phase)
        framesUntil(MediaFlightPhase.Idle)
        assertProfileBack()
        assertTrue("the picture has no focus", isFocused(header))
    }

    @Test
    fun `with reduced motion nothing flies, and the focus still goes back to the photo that was tapped`() {
        setAnimatorDurationScale(0f)
        try {
            showProfile()
            composeRule.onNode(carouselPhoto(2)).performClick()
            awaitUntil("the photo's page") { placed(viewerPhoto(2)) }
            assertNull(flight.away)

            back()
            awaitUntil("the profile") { placed(carouselPhoto(2)) && !placed(viewerPhoto(2)) }
            assertProfileBack()
            assertTrue("the photo has no focus", isFocused(carouselPhoto(2)))
        } finally {
            setAnimatorDurationScale(1f)
        }
    }

    /** Ada's profile, at rest once it shows [until], with the test clock held. */
    private fun showProfile(until: SemanticsMatcher = carouselPhoto(1)) {
        setApp(flight)
        awaitNode(adaRow)
        giveAdaPhotos()
        composeRule.runOnUiThread { navController.navigateToProfile(ADA) }
        awaitNode(until)
        composeRule.mainClock.autoAdvance = false
    }

    private fun giveAdaPhotos() {
        applicationScope.launch {
            tdlib.emit(
                TdApiFixtures.updateUser(
                    TdApiFixtures.user(
                        id = ADA,
                        firstName = "Ada",
                        lastName = "Lovelace",
                        profilePhoto = TdApiFixtures.profilePhoto(id = PHOTOS),
                    ),
                ),
            )
        }
    }

    private fun scrollCarouselTo(position: Int) {
        val carousel =
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
        // It asks for the next photos as it nears the last one it has.
        generateSequence(PAGE - 1) { it + PAGE }.takeWhile { it < position }.forEach {
            composeRule.onNode(carousel).performScrollToIndex(it)
            frames(SETTLE)
        }
        composeRule.onNode(carousel).performScrollToIndex(position - 1)
        frames(SETTLE)
    }

    /** From the photo at [position] to the next, as a screen reader turns the viewer's pages. */
    private fun turnPageFrom(position: Int) {
        val page = composeRule.onNode(viewerPhoto(position)).fetchSemanticsNode()
        composeRule.runOnUiThread { customAction(page, MediaR.string.media_show_newer).action() }
        frames(OPEN_FRAMES)
    }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun framesUntil(phase: MediaFlightPhase) {
        flightFrames(flight, mutableListOf(), until = { flight.phase == phase })
        assertEquals(phase, flight.phase)
    }

    private fun assertProfileBack() {
        assertNull(flight.away)
        assertTrue(navController.currentDestination?.hasRoute<ProfileRoute>() == true)
    }

    private val SemanticsNode.clickLabel: String? get() = config.getOrNull(SemanticsActions.OnClick)?.label

    private fun isFocused(matcher: SemanticsMatcher): Boolean =
        composeRule
            .onAllNodes(matcher)
            .fetchSemanticsNodes()
            .any { it.config.getOrNull(SemanticsProperties.Focused) == true }

    private fun carouselPhoto(position: Int) = hasContentDescriptionExactly("Profile photo $position of $PHOTOS")

    private fun viewerPhoto(position: Int) = hasContentDescription("Photo, $position of $PHOTOS", substring = true)

    private fun key(
        photo: Long,
        place: MediaFlightPlace,
    ) = MediaFlightKey(ADA, photo, place)

    private fun profilePhoto(id: Long): TdApi.ChatPhoto {
        val size = TdApi.PhotoSize("x", TdApiFixtures.file(id.toInt() + 900), 640, 640, intArrayOf())
        return TdApi.ChatPhoto(id, 1_700_000_000, null, arrayOf(size), null, null, null)
    }

    private companion object {
        /** Three of TDLib's pages of photos, the newest with this id. */
        const val PHOTOS = 45L
        const val PAGE = 20

        /** On the third page. */
        const val FAR = 43

        const val PAGED = 6
        const val LARGEST_FONT = 2f
        const val SETTLE = 30
    }
}
