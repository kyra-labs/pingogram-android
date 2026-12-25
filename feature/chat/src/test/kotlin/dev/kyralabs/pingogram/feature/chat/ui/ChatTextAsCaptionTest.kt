package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.Location
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * The composer's text as the caption of what the attach menu picks (`REQUIREMENTS.md` FR-C5): it moves into the
 * preview, and comes back when nothing is sent, also after process death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatTextAsCaptionTest : TextAsCaptionHarness() {
    @Nested
    inner class IntoThePreview {
        @Test
        fun `the text becomes the caption, however the preview opens`() =
            runViewModelTest {
                val keyboard =
                    ChatEvent.KeyboardFiles(
                        listOf(PHOTO),
                        isMedia = true,
                        ReceivedRoute.Preview,
                        grant = null,
                    )
                val ways: List<List<ChatEvent>> =
                    listOf(
                        listOf(GALLERY),
                        listOf(ChatEvent.AttachFiles(listOf(PHOTO))),
                        listOf(ChatEvent.TakePhoto, ChatEvent.PhotoTaken(taken = true)),
                        listOf(keyboard),
                    )

                ways.forEach { events ->
                    val viewModel = privateChat(handle = SavedStateHandle())
                    write(viewModel)

                    send(viewModel, *events.toTypedArray())

                    assertHeld(viewModel, field = NOTHING, caption = typed, isOpen = true)
                }
            }

        @Test
        fun `what opens no preview leaves the text in the field`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)

                send(
                    viewModel,
                    ChatEvent.TakePhoto,
                    ChatEvent.PhotoTaken(taken = false),
                    ChatEvent.SendLocation(DeviceLocation(Location(1.0, 2.0), accuracyMeters = null), SendOptions()),
                    ChatEvent.AttachContact("content://contact"),
                    ChatEvent.OpenPoll,
                    ChatEvent.DismissPoll,
                    ChatEvent.OpenChecklist,
                    ChatEvent.DismissChecklist,
                )

                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `more items keep the caption, and so does a preview of files in place of one of photos`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                send(viewModel, ChatEvent.AttachMedia(listOf("content://b")))
                assertEquals(
                    2,
                    viewModel.state.attachPreview
                        ?.items
                        ?.size,
                )
                assertHeld(viewModel, field = NOTHING, caption = changed, isOpen = true)

                send(viewModel, ChatEvent.AttachFiles(listOf("content://c")))
                assertEquals(AttachmentKind.Document, viewModel.state.attachPreview?.kind)
                assertHeld(viewModel, field = NOTHING, caption = changed, isOpen = true)
            }

        @Test
        fun `files shared from another app leave the text in the field, and take their caption with them`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, ChatEvent.Started)

                shareInbox.deliver(ADA, SharedContent(text("Holidays"), persistentListOf(PHOTO), AttachmentKind.Media))
                runCurrent()
                assertHeld(viewModel, field = typed, caption = text("Holidays"), isOpen = true)

                send(viewModel, ChatEvent.DismissAttachments)
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `a text too long for a caption stays in the field, counted in characters as Telegram does`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                val fits = text("👋".repeat(10))
                val tooLong = text("👋".repeat(11))
                val viewModel = privateChat()

                write(viewModel, fits)
                send(viewModel, GALLERY)
                assertHeld(viewModel, field = NOTHING, caption = fits, isOpen = true)

                send(viewModel, ChatEvent.DismissAttachments)
                write(viewModel, tooLong)
                send(viewModel, GALLERY)
                assertHeld(viewModel, field = tooLong, caption = NOTHING, isOpen = true)
            }

        @Test
        fun `a caption that grows too long keeps every character, and is right again when Telegram takes more`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                val viewModel = privateChat()
                write(viewModel, text("The lake"))
                send(viewModel, GALLERY)
                assertFalse(viewModel.attachCaption.isTooLong)

                changeCaption(viewModel, " at night")
                assertEquals(7, viewModel.attachCaption.excess)
                assertHeld(viewModel, field = NOTHING, caption = text("The lake at night"), isOpen = true)

                attachments.captionLengthMax.value = 20
                runCurrent()
                assertFalse(viewModel.attachCaption.isTooLong)
            }

        @Test
        fun `a caption written beside a text too long for one is not lost`() =
            runViewModelTest {
                attachments.captionLengthMax.value = 10
                val viewModel = privateChat()
                write(viewModel, text("Longer than that"))
                send(viewModel, GALLERY)
                changeCaption(viewModel, "The lake")
                waitForDraftSave()
                assertEquals(text("Longer than that\nThe lake"), kept.formatted)

                send(viewModel, ChatEvent.DismissAttachments)

                assertHeld(viewModel, field = text("Longer than that\nThe lake"), caption = NOTHING, isOpen = false)
            }

        @Test
        fun `the caption's custom emoji are loaded, also after process death`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                customEmoji.loads.clear()

                restarted(viewModel, savedState)
                advanceTimeBy(ChatComposer.DRAFT_SAVE_DELAY_MILLIS)

                assertEquals(listOf(setOf(WAVE)), customEmoji.loads)
            }
    }

    @Nested
    inner class BackToTheField {
        @Test
        fun `a dismissed preview gives back the caption as it is by then, with the text's link preview choice`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                send(viewModel, ChatEvent.DismissAttachments)
                assertHeld(viewModel, field = changed, caption = NOTHING, isOpen = false)

                send(viewModel, ChatEvent.Send())
                assertEquals(changed, messages.sent.single().second)
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `a preview whose last item is removed, or whose items all fail, gives the text back`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                send(viewModel, ChatEvent.RemoveAttachment(checkNotNull(viewModel.state.attachPreview).items[0].key))
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)

                attachments.onPrepare = { _, _ -> Outcome.Failure(DomainError.FileUnavailable) }
                send(viewModel, ChatEvent.AttachMedia(listOf(PHOTO, "content://b")))
                assertHeld(viewModel, field = typed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `a caption emptied in the preview comes back empty, and the draft goes`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)
                viewModel.attachCaption.setContent(NOTHING)

                send(viewModel, ChatEvent.DismissAttachments)
                waitForDraftSave()

                assertHeld(viewModel, field = NOTHING, caption = NOTHING, isOpen = false)
                assertNull(kept)
            }

        @Test
        fun `a text shared into the chat meanwhile stays with the caption that comes back`() =
            runViewModelTest {
                val viewModel = privateChat()
                write(viewModel, text("Mine"))
                send(viewModel, ChatEvent.Started, GALLERY)
                shareInbox.deliver(ADA, SharedContent(text("Shared")))
                runCurrent()

                send(viewModel, ChatEvent.DismissAttachments)

                assertHeld(viewModel, field = text("Shared\nMine"), caption = NOTHING, isOpen = false)
            }

        @Test
        fun `a topic, which has no draft, lends and gets back its text too`() =
            runViewModelTest {
                val viewModel = viewModel(handle = savedState, topic = MessageTopic.Thread(1))
                write(viewModel)
                send(viewModel, GALLERY)
                assertEquals(typed, viewModel.attachCaption.content)

                send(viewModel, ChatEvent.DismissAttachments)

                assertEquals(typed, viewModel.composerText.content)
                assertEquals(emptyList<Any>(), messages.drafts)
            }
    }

    @Nested
    inner class ProcessDeath {
        @Test
        fun `the caption stays in the preview, not in the field too, and comes back when it is dismissed`() =
            runViewModelTest {
                val viewModel = privateChat(draft())
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                val restored = restarted(viewModel, savedState)
                assertHeld(restored, field = NOTHING, caption = changed, isOpen = true)

                send(restored, ChatEvent.DismissAttachments)
                assertHeld(restored, field = changed, caption = NOTHING, isOpen = false)
                send(restored, ChatEvent.Send())
                assertEquals(listOf<LinkPreviewOptions?>(noPreview), messages.sentPreviews)
            }

        @Test
        fun `the text comes back when nothing picked was ready`() =
            runViewModelTest {
                attachments.onPrepare = { _, _ -> CompletableDeferred<Nothing>().await() }
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY)
                val changed = changeCaption(viewModel)

                val restored = restarted(viewModel, savedState)

                assertHeld(restored, field = changed, caption = NOTHING, isOpen = false)
            }

        @Test
        fun `behind the camera, the text is in the field until the photo comes`() =
            runViewModelTest {
                listOf(true, false).forEach { taken ->
                    val handle = SavedStateHandle()
                    val viewModel = privateChat(handle = handle)
                    write(viewModel)
                    send(viewModel, ChatEvent.TakePhoto)

                    val restored = restarted(viewModel, handle)
                    assertHeld(restored, field = typed, caption = NOTHING, isOpen = false)
                    send(restored, ChatEvent.PhotoTaken(taken))

                    if (taken) {
                        assertHeld(restored, field = NOTHING, caption = typed, isOpen = true)
                    } else {
                        assertHeld(restored, field = typed, caption = NOTHING, isOpen = false)
                    }
                }
            }

        @Test
        fun `a caption on its way is the draft, which fills the field again`() =
            runViewModelTest {
                attachments.onSend = { CompletableDeferred<Nothing>().await() }
                val viewModel = privateChat()
                write(viewModel)
                send(viewModel, GALLERY, ChatEvent.SendAttachments())

                val restored = restarted(viewModel, savedState)

                assertHeld(restored, field = typed, caption = NOTHING, isOpen = false)
            }
    }
}
