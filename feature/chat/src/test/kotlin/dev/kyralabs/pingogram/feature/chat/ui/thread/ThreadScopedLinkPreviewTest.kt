package dev.kyralabs.pingogram.feature.chat.ui.thread

import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A text sent from a topic or a thread keeps what it says about its link preview. */
class ThreadScopedLinkPreviewTest {
    @Test
    fun `a text sent into a topic takes its link preview options along`() =
        runTest {
            val messages = FakeMessageRepository()
            val topic = MessageTopic.Forum(TOPIC)
            val options = LinkPreviewOptions(url = "https://example.com/a", forceLargeMedia = true)

            TopicMessageRepository(messages, topic, head = flowOf(emptyList()))
                .sendText(CHAT, text("https://example.com/a"), SendOptions(silent = true), null, options)

            assertEquals(listOf<LinkPreviewOptions?>(options), messages.sentPreviews)
            assertEquals(listOf(SendOptions(silent = true, topic = topic)), messages.sent.map { it.third })
        }

    private companion object {
        const val CHAT = 100L
        const val TOPIC = 5
    }
}
