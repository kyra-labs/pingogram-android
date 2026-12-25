package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.SendingState
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.outgoing
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * A failed message Telegram refuses to send again before a time: its bubble carries the wait ([ResendWait]), and until
 * it is over [ChatViewModel] neither offers sending it again nor does it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatResendWaitTest : ChatViewModelHarness() {
    private val time = TestTimeSource()

    @Test
    fun `a failed message that must wait has the wait on its bubble`() =
        runViewModelTest {
            val deadline = time.markNow() + 45.seconds

            val viewModel = showing(chat(), history(failed(1, retryAt = deadline)))

            assertEquals(ResendWait(deadline), viewModel.bubble(1).resendWait)
        }

    @Test
    fun `a failed message without a time to wait for has no wait`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(failed(1, retryAt = null)))

            assertNull(viewModel.bubble(1).resendWait)
            assertTrue(viewModel.bubble(1).canResend)
        }

    @Test
    fun `a failed message that cannot be sent again has no wait, whatever its time`() =
        runViewModelTest {
            val message = failed(1, retryAt = time.markNow() + 45.seconds, canRetry = false)

            val viewModel = showing(chat(), history(message))

            assertNull(viewModel.bubble(1).resendWait)
            assertFalse(viewModel.bubble(1).canResend)
        }

    @Test
    fun `an album waits for the latest of its items that can be sent again`() =
        runViewModelTest {
            val latest = time.markNow() + 40.seconds
            val viewModel =
                showing(
                    chat(),
                    history(
                        inAlbum(failed(1, retryAt = time.markNow() + 10.seconds)),
                        inAlbum(failed(2, retryAt = latest)),
                        inAlbum(failed(3, retryAt = time.markNow() + 90.seconds, canRetry = false)),
                    ),
                )

            assertEquals(ResendWait(latest), viewModel.bubbles.single().resendWait)
        }

    @Test
    fun `the message's actions offer sending it again only once the wait is over`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(failed(1, retryAt = time.markNow() + 45.seconds)))

            assertFalse(MessageAction.Resend in actionsOf(viewModel, 1))

            time += 45.seconds
            assertEquals(MessageAction.Resend, actionsOf(viewModel, 1).first())
        }

    @Test
    fun `nothing is sent again while the wait runs`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(failed(1, retryAt = time.markNow() + 45.seconds)))

            time += 44.seconds
            send(viewModel, ChatEvent.Resend(1))
            assertEquals(emptyList<String>(), messageActions.calls)

            time += 1.seconds
            send(viewModel, ChatEvent.Resend(1))
            assertEquals(listOf("resend:$PRIVATE_CHAT:[1]"), messageActions.calls)
        }

    @Test
    fun `an album sends again only the items whose wait is over`() =
        runViewModelTest {
            val viewModel =
                showing(
                    chat(),
                    history(
                        inAlbum(failed(1, retryAt = time.markNow() + 10.seconds)),
                        inAlbum(failed(2, retryAt = time.markNow() + 40.seconds)),
                        inAlbum(failed(3, retryAt = null)),
                    ),
                )

            time += 10.seconds
            send(viewModel, ChatEvent.Resend(viewModel.bubbles.single().id))

            // Newest first, as the album lists them; the repository sorts them for TDLib.
            assertEquals(listOf("resend:$PRIVATE_CHAT:[3, 1]"), messageActions.calls)
        }

    @Test
    fun `a message slow mode refused for not coming alone says so on its bubble`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(refusedBySlowMode(1)))

            assertTrue(viewModel.bubble(1).isRefusedBySlowMode)
        }

    @Test
    fun `a message that failed for another reason was not refused by slow mode`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(failed(1, retryAt = null)))

            assertFalse(viewModel.bubble(1).isRefusedBySlowMode)
        }

    @Test
    fun `an album with one item slow mode refused says so on its bubble`() =
        runViewModelTest {
            val viewModel =
                showing(
                    chat(),
                    history(
                        inAlbum(failed(1, retryAt = null)),
                        inAlbum(refusedBySlowMode(2)),
                        inAlbum(failed(3, retryAt = null)),
                    ),
                )

            assertTrue(viewModel.bubbles.single().isRefusedBySlowMode)
        }

    @Test
    fun `a sent message was not refused by slow mode`() =
        runViewModelTest {
            val viewModel = showing(chat(), history(outgoing(1)))

            assertFalse(viewModel.bubble(1).isRefusedBySlowMode)
        }

    private fun TestScope.actionsOf(
        viewModel: ChatViewModel,
        id: Long,
    ): List<MessageAction> {
        send(viewModel, ChatEvent.DismissMessageActions, ChatEvent.ShowMessageActions(id))
        return checkNotNull(viewModel.state.messageActions) { "no actions sheet" }.actions
    }

    private fun failed(
        id: Long,
        retryAt: ComparableTimeMark?,
        canRetry: Boolean = true,
    ) = outgoing(id, sendingState = SendingState.Failed(DomainError.Network, canRetry, retryAt))

    private fun refusedBySlowMode(id: Long) =
        outgoing(
            id,
            sendingState = SendingState.Failed(DomainError.SlowModeOneAtATime, canRetry = false, retryAt = null),
        )

    private fun inAlbum(message: Message) =
        message.copy(
            mediaAlbumId = 9,
            content =
                MessageContent.Photo(
                    photo = Photo(sizes = persistentListOf(), minithumbnail = null),
                    caption = text(""),
                    hasSpoiler = false,
                    isSecret = false,
                    showCaptionAboveMedia = false,
                ),
        )
}
