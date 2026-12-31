package dev.kyralabs.pingogram.core.notifications

import androidx.core.content.pm.ShortcutManagerCompat
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeAppearanceRepository
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chatPosition
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateNewChat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateUser
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.user
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration.Companion.seconds

/** Whose chats the share sheet is offered with two accounts on the device (ADR 0031). */
@OptIn(ExperimentalCoroutinesApi::class) // runCurrent, advanceTimeBy
@RunWith(RobolectricTestRunner::class)
class ShareTargetSwitchTest {
    private suspend fun SwitchedAccount.privateChat(id: Long) {
        client.emit(updateUser(user(id = id, firstName = "User $id")))
        client.emit(
            updateNewChat(
                chat(
                    id = id,
                    type = TdApi.ChatTypePrivate(id),
                    title = "User $id",
                    positions = arrayOf(chatPosition(order = 1_000)),
                    permissions = TdApi.ChatPermissions().apply { canSendBasicMessages = true },
                ),
            ),
        )
    }

    private fun TestScope.settle() {
        runCurrent()
        advanceTimeBy(ShareTargetShortcuts.SETTLE_DELAY + ShareTargetShortcuts.PUBLISH_DELAY + 1.seconds)
        runCurrent()
    }

    @Test
    fun `after a switch of accounts the share targets are the shown account's`() =
        runTest {
            val first = SwitchedAccount(this, slot = 0)
            val second = SwitchedAccount(this, slot = 1)
            val graphs = FakeAccountGraphs(persistentListOf(first.graph, second.graph), activeSlot = 0)
            val dispatcher = StandardTestDispatcher(testScheduler)
            val context = first.harness.context
            val directShare = first.harness.directShare
            val appearance = FakeAppearanceRepository(AppearanceSettings(colorSource = ColorSource.Basic))
            ShareTargetShortcuts(
                graphs = graphs,
                directShare = directShare,
                avatars = AccountAvatars(context, graphs, appearance, dispatcher),
                shortcuts = ConversationShortcutsFactory(context, dispatcher, directShare),
                notesAndNames = first.harness.notesAndNames,
                scope = backgroundScope,
            ).start()
            runCurrent()
            first.privateChat(1)
            second.privateChat(2)
            settle()
            assertEquals(
                listOf(NotificationIntents.shortcutId(1, slot = 0)),
                ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id },
            )

            graphs.active.value = 1
            settle()

            assertEquals(
                listOf(NotificationIntents.shortcutId(2, slot = 1)),
                ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id },
            )
        }
}
