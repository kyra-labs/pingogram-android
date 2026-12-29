package dev.kyralabs.pingogram.feature.chat.ui.kept

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize
import dev.kyralabs.pingogram.core.ui.photoedit.EDITS_ROOM
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModelHarness
import dev.kyralabs.pingogram.feature.chat.ui.attach.EditedPhoto
import dev.kyralabs.pingogram.feature.chat.ui.attach.PreviewItem
import dev.kyralabs.pingogram.feature.chat.ui.attach.restoredPreview
import dev.kyralabs.pingogram.feature.chat.ui.attach.savePreview
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What the one conversation a place keeps takes in the activity's saved state (`docs/PERFORMANCE.md` §3). */
@OptIn(ExperimentalCoroutinesApi::class)
@SuppressLint("RestrictedApi") // What the view model store does with a handle, without one.
@RunWith(RobolectricTestRunner::class)
class KeptConversationSizeTest : ChatViewModelHarness() {
    @Test
    fun `ten edited photos with the longest caption stay within the limit, and come back whole`() =
        runViewModelTest {
            chats.setChats(chat())
            messages.setHistory(PRIVATE_CHAT, history(message(1)))
            val handle = SavedStateHandle()
            val viewModel = viewModel(handle = handle)
            settle()
            viewModel.attachCaption.setContent(CAPTION)
            settle()
            handle.savePreview(AttachmentKind.Media, PHOTOS)

            val conversation = KeptConversation(ConversationPlace(PRIVATE_CHAT, SPOT), cameFrom = null)
            val registry = conversation.savedStateRegistry
            registry.registerSavedStateProvider(CHAT, handle.savedStateProvider())
            repeat(OTHERS) { index ->
                val other = SavedStateHandle(mapOf(OTHER_KEY to PRIVATE_CHAT))
                registry.registerSavedStateProvider("$OTHER.$index", other.savedStateProvider())
            }
            val left = LeftConversation(conversation.place, 0, ME, wasListed = true, conversation.save(), alive = null)
            val (size, read) = parcelled(left.toBundle())

            assertTrue("$size bytes", size <= LIMIT)
            val back = KeptConversation(conversation.place, checkNotNull(LeftConversation.of(read)))
            val restored =
                SavedStateHandle.createHandle(back.savedStateRegistry.consumeRestoredStateForKey(CHAT), null)
            assertEquals(CAPTION, viewModel(handle = restored).attachCaption.content)
            assertEquals(PHOTOS.map { it.attachment }, restored.restoredPreview()?.second?.map { it.attachment })
        }

    /** The view model's work is on Android's main looper and the test's dispatcher. */
    private fun TestScope.settle() {
        repeat(2) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idle()
            runCurrent()
        }
    }

    private fun parcelled(bundle: Bundle): Pair<Int, Bundle> {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            val size = parcel.dataSize()
            parcel.setDataPosition(0)
            return size to checkNotNull(parcel.readBundle(javaClass.classLoader))
        } finally {
            parcel.recycle()
        }
    }

    private companion object {
        /** Android advises less than 50 KB for the whole activity. */
        const val LIMIT = 40 * 1024

        const val ME = 7_000_000_000L
        const val SPOT = "7000000000, null, null"
        const val CHAT = "dev.kyralabs.pingogram.feature.chat.ui.ChatViewModel"

        /** The conversation's other view models, each with an id. */
        const val OTHERS = 15
        const val OTHER = "dev.kyralabs.pingogram.feature.chat.ui.actionbar.ChatActionBarViewModel"
        const val OTHER_KEY = "chat.actionBarChat"

        const val PHOTO_COUNT = 10
        const val CAPTION_LENGTH = 4096
        const val PART_LENGTH = 100
        const val PARTS = 20

        val CAPTION =
            FormattedText(
                "x".repeat(CAPTION_LENGTH),
                List(PARTS) { TextEntity(it * PART_LENGTH, PART_LENGTH / 2, TextEntityType.Bold) }.toImmutableList(),
            )

        /** As long as the edits' room lets it be. */
        val EDIT = edit(points = (EDITS_ROOM - edit(points = 0).savedSize) / Float.SIZE_BYTES)

        val PHOTOS =
            List(PHOTO_COUNT) { index ->
                val edit = if (index == 0) SavedPhotoEdit.Whole(EDIT) else SavedPhotoEdit.InFile(path(index, "edit"))
                PreviewItem.Ready(
                    key = index.toLong(),
                    attachment = photo(index, "edited"),
                    edited = EditedPhoto(photo(index, "photo"), edit),
                )
            }

        fun edit(points: Int) =
            PhotoEdit(
                strokes =
                    persistentListOf(PhotoStroke(StrokeTool.Pen, color = -1, width = 1f, FloatArray(maxOf(points, 2)))),
            )

        fun photo(
            index: Int,
            name: String,
        ) = Attachment.Photo(path(index, name), 4_000_000, 4_000, 3_000)

        fun path(
            index: Int,
            name: String,
        ) = "/data/user/0/dev.kyralabs.pingogram/cache/uploads/123e4567-e89b-12d3-a456-42661417400$index/$name.jpg"
    }
}
