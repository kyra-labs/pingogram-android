package dev.kyralabs.pingogram.feature.chat.ui.thread

import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What [TopicAttachmentRepository] sends goes into its topic. */
class TopicAttachmentRepositoryTest {
    @Test
    fun `a keyboard's sticker goes into the topic, with its other options and reply`() =
        runTest {
            val attachments = FakeAttachmentRepository()
            val topic = MessageTopic.Forum(TOPIC)

            TopicAttachmentRepository(attachments, topic)
                .sendStickerImage(CHAT, IMAGE, SendOptions(silent = true), ReplyTarget(MESSAGE))

            assertEquals(
                listOf(Triple(IMAGE, SendOptions(silent = true, topic = topic), MESSAGE)),
                attachments.sentStickerImages,
            )
        }

    private companion object {
        const val CHAT = 100L
        const val TOPIC = 5
        const val MESSAGE = 7L
        const val IMAGE = "content://keyboard/cat"
    }
}
