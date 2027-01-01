package dev.kyralabs.pingogram.feature.media.storypost

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.testing.FakeActivityResultRegistry
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository.Companion.CAMERA_FILE
import dev.kyralabs.pingogram.feature.media.storypost.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.media.ui.ComponentActivityRegistration
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

/**
 * New story, whose activity Android destroys in the background as it does for memory: the saved state brings back what
 * was picked, so its copies stay. The user leaving the screen deletes them.
 */
@RunWith(RobolectricTestRunner::class)
class StoryDestroyedByAndroidTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    /** Runs the frames of the activities the test starts itself. */
    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val repository = FakeAttachmentRepository()
    private val applicationScope = TestScope()

    /** The photo picker and the camera app, which open nothing: the test tells what they returned. */
    private val otherApps = FakeActivityResultRegistry()
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var navController: NavHostController

    /** The view model of the story on screen. */
    private lateinit var shown: NewStoryViewModel

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `picked and edited photos are there again when the user is back, and go once they leave`() {
        openStory()
        tell(NewStoryEvent.Picked(listOf("a.jpg", "b.jpg")), NewStoryEvent.Edit("a.jpg"))
        val turned = SavedPhotoEdit.Whole(PhotoEdit(quarterTurns = 1))
        tell(NewStoryEvent.PhotoEdited(checkNotNull(shown.uiState.value.editing), turned))

        comeBackAfterDestroyed()

        assertTrue("Deleted: ${repository.discarded}", repository.discarded.isEmpty())
        assertEquals(listOf(photo("a.jpg.edited1"), photo("b.jpg")), shown.picked)

        leaveStory()
        assertEquals(listOf(photo("a.jpg.edited1"), photo("a.jpg"), photo("b.jpg")), repository.discarded)
    }

    @Test
    fun `the photo the camera app takes meanwhile joins the story`() {
        openStory()
        tell(NewStoryEvent.Picked(listOf("a.jpg")), NewStoryEvent.TakePhoto)

        comeBackAfterDestroyed()
        assertTrue("Deleted: ${repository.discardedCameraFiles}", repository.discardedCameraFiles.isEmpty())
        tell(NewStoryEvent.PhotoTaken(taken = true))

        assertEquals(listOf(photo("a.jpg"), photo("camera.jpg")), shown.picked)
    }

    @Test
    fun `a stay in the background that destroys nothing does not keep them once the user leaves`() {
        openStory()
        tell(NewStoryEvent.Picked(listOf("a.jpg")), NewStoryEvent.TakePhoto)

        activity.pause().stop().saveInstanceState(Bundle())
        activity.restart().start().resume()
        composeRule.waitForIdle()
        assertTrue(repository.discarded.isEmpty())
        leaveStory()

        assertEquals(listOf(photo("a.jpg")), repository.discarded)
        assertEquals(listOf(CAMERA_FILE), repository.discardedCameraFiles)
    }

    private fun openStory() {
        show(savedState = null)
        navController.navigate(STORY)
        composeRule.waitForIdle()
    }

    private fun leaveStory() {
        navController.popBackStack()
        composeRule.waitForIdle()
    }

    /** Android destroys the activity in the background, not finishing it, and the user opens the app again. */
    private fun comeBackAfterDestroyed() {
        val before = shown
        val savedState = Bundle()
        activity.pause().stop().saveInstanceState(savedState)
        assertFalse(activity.get().isFinishing)
        activity.destroy()
        composeRule.waitForIdle()
        show(savedState)
        assertNotSame("The same view model", before, shown)
    }

    private fun show(savedState: Bundle?) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java)
        if (savedState == null) activity.setup() else activity.setup(savedState)
        activity.get().setContent { Pages() }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Pages() {
        navController = rememberNavController()
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides otherApps.owner) {
            PingogramTheme(dynamicColor = false) {
                NavHost(navController, startDestination = START) {
                    composable(START) {}
                    composable(STORY) {
                        val story =
                            viewModel {
                                val savedState = createSavedStateHandle()
                                NewStoryViewModel(savedState, repository, FakeStoryPostRepository(), applicationScope)
                            }
                        SideEffect { shown = story }
                        NewStoryRoute(onClose = {}, viewModel = story)
                    }
                }
            }
        }
    }

    private fun tell(vararg events: NewStoryEvent) {
        events.forEach {
            shown.onEvent(it)
            composeRule.waitForIdle()
        }
    }

    private companion object {
        const val START = "start"
        const val STORY = "story"
    }
}
