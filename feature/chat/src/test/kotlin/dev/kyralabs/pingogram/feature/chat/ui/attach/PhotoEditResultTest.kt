package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.ui.photoedit.PhotoEditBundle
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * How the conversation hears the photo editor (`docs/adr/0054-photo-editor.md` §3): each edit it leaves in the saved
 * state of the conversation's back-stack entry is handed over once, a later one of the same photo too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditResultTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val results = SavedStateHandle()
    private val handed = mutableListOf<PhotoEdit>()
    private var editing by mutableStateOf<String?>(REQUEST)

    @Test
    fun `a photo edited again in the same preview hands over its second edit too`() {
        // As the view model does: no editor is open once one handed its edit back.
        listen { editing = null }
        editorHandsBack(PhotoEditBundle.write(TURNED))
        assertEquals(listOf(TURNED), handed)
        assertNull(results.get<Bundle>(KEY))

        editing = REQUEST
        composeRule.waitForIdle()
        assertEquals("the first edit is not heard twice", listOf(TURNED), handed)
        editorHandsBack(PhotoEditBundle.write(FLIPPED))

        assertEquals(listOf(TURNED, FLIPPED), handed)
        assertNull(results.get<Bundle>(KEY))
    }

    @Test
    fun `each edit is heard while the same request stays open`() {
        listen()
        editorHandsBack(PhotoEditBundle.write(TURNED))
        editorHandsBack(PhotoEditBundle.write(FLIPPED))

        assertEquals(listOf(TURNED, FLIPPED), handed)
    }

    @Test
    fun `a result that cannot be read is cleared, and the next edit is still heard`() {
        listen()
        editorHandsBack(Bundle())
        assertNull(results.get<Bundle>(KEY))
        assertEquals(emptyList<PhotoEdit>(), handed)

        editorHandsBack(PhotoEditBundle.write(TURNED))

        assertEquals(listOf(TURNED), handed)
    }

    private fun listen(onHanded: () -> Unit = {}) {
        composeRule.setContent {
            CompositionLocalProvider(LocalPhotoEditResults provides results) {
                PhotoEditResult(editing) { requestKey, edit ->
                    assertEquals(REQUEST, requestKey)
                    handed += edit
                    onHanded()
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun editorHandsBack(result: Bundle) {
        composeRule.runOnIdle { results[KEY] = result }
        composeRule.waitForIdle()
    }

    private companion object {
        const val REQUEST = "attach:/cache/uploads/a/photo.jpg"
        val KEY = PhotoEditBundle.resultKey(REQUEST)
        val TURNED = PhotoEdit(quarterTurns = 1)
        val FLIPPED = PhotoEdit(flipped = true)
    }
}
