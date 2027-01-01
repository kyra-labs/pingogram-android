package dev.kyralabs.pingogram.core.notifications

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.BirthdayReminder
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.domain.model.KeywordAlert
import dev.kyralabs.pingogram.core.domain.model.KeywordAlertSettings
import dev.kyralabs.pingogram.core.domain.model.KeywordHit
import dev.kyralabs.pingogram.core.domain.model.MessageReminder
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import dev.kyralabs.pingogram.core.testing.FakeAppearanceRepository
import dev.kyralabs.pingogram.core.testing.FakeKeywordAlertsRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds

/**
 * Whose files the pictures of a message reminder, a birthday reminder and a keyword alert are read from, with several
 * accounts on the device (`docs/adr/0031-multiple-accounts.md`): the files of the notification's own account,
 * whichever account or demo the screens show.
 */
@OptIn(ExperimentalCoroutinesApi::class) // runCurrent, advanceTimeBy
@RunWith(RobolectricTestRunner::class)
class NotificationAccountPicturesTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val reminder =
        MessageReminder(chatId = SwitchedAccount.CHAT, messageId = 1, at = Instant.ofEpochSecond(5_000), "Call back")
    private val birthday = BirthdayReminder(userId = SwitchedAccount.USER, day = 24, month = 11)

    @Before
    fun setUp() {
        context.registerLauncherActivity()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels(context).ensureCreated()
        // A birthday's ring schedules next year's.
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun TestScope.avatarsOf(graphs: FakeAccountGraphs) =
        AccountAvatars(
            context,
            graphs,
            FakeAppearanceRepository(AppearanceSettings(colorSource = ColorSource.Basic)),
            StandardTestDispatcher(testScheduler),
        )

    private suspend fun <W : CoroutineWorker> run(
        worker: Class<W>,
        input: Data,
        create: (Context, WorkerParameters) -> W,
    ) {
        val factory =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ) = create(appContext, workerParameters)
            }
        val built = TestListenableWorkerBuilder.from(context, worker).setInputData(input).setWorkerFactory(factory)
        assertEquals(ListenableWorker.Result.success(), built.build().doWork())
    }

    /** The message reminder of the account in [slot] rings. */
    private suspend fun ringReminder(
        slot: Int,
        graphs: FakeAccountGraphs,
        avatars: AccountAvatars,
    ) = run(ReminderWorker::class.java, ReminderWorker.inputOf(slot, reminder)) { appContext, parameters ->
        ReminderWorker(appContext, parameters, graphs, ReminderNotificationBuilder(appContext), avatars)
    }

    /** The birthday reminder of the account in [slot] rings, on the day. */
    private suspend fun ringBirthday(
        slot: Int,
        graphs: FakeAccountGraphs,
        avatars: AccountAvatars,
    ) = run(BirthdayReminderWorker::class.java, BirthdayReminderWorker.inputOf(slot, birthday)) { appContext, work ->
        val builder = BirthdayReminderNotificationBuilder(appContext)
        BirthdayReminderWorker(appContext, work, graphs, builder, BirthdayMorning, avatars)
    }

    /** A muted chat of [account] matches a keyword. */
    private suspend fun TestScope.alertKeyword(
        account: SwitchedAccount,
        graphs: FakeAccountGraphs,
        avatars: AccountAvatars,
    ) {
        val settings = FakeKeywordAlertsRepository(KeywordAlertSettings(words = persistentListOf("launch")))
        KeywordAlertNotifier(context, graphs, settings, avatars, backgroundScope).start()
        runCurrent()
        account.announceChat()
        runCurrent()
        account.keywordHits.emit(
            KeywordAlert(
                hit = KeywordHit(chatId = SwitchedAccount.CHAT, messageId = 10, word = "launch", date = 1_800_000_000),
                text = "The launch is today",
                start = 4,
                end = 10,
                isMuted = true,
            ),
        )
        runCurrent()
        // Past the wait for a picture that is not downloaded yet.
        advanceTimeBy(5.seconds)
        runCurrent()
    }

    private fun TestScope.twoAccounts() = SwitchedAccount(this, slot = 0) to SwitchedAccount(this, slot = 1)

    private fun assertOnlyAsked(
        asked: SwitchedAccount,
        vararg others: SwitchedAccount,
    ) = assertEquals(
        "Asked for the picture: the notification's account, then the others",
        listOf(true) + others.map { false },
        listOf(asked.photoAsked) + others.map { it.photoAsked },
    )

    @Test
    fun `after a switch of accounts a message reminder's picture is read from its own account's files`() =
        runTest {
            val (first, second) = twoAccounts()
            second.reminders.set(reminder)
            val graphs = FakeAccountGraphs(persistentListOf(first.graph, second.graph), activeSlot = 0)
            val avatars = avatarsOf(graphs)
            graphs.active.value = 1

            ringReminder(slot = 1, graphs, avatars)

            assertOnlyAsked(second, first)
        }

    @Test
    fun `after a switch of accounts a birthday reminder's picture is read from its own account's files`() =
        runTest {
            val (first, second) = twoAccounts()
            second.birthdays.set(birthday)
            val graphs = FakeAccountGraphs(persistentListOf(first.graph, second.graph), activeSlot = 0)
            val avatars = avatarsOf(graphs)
            graphs.active.value = 1

            ringBirthday(slot = 1, graphs, avatars)

            assertOnlyAsked(second, first)
        }

    @Test
    fun `after a switch of accounts a keyword alert's picture is read from its own account's files`() =
        runTest {
            val (first, second) = twoAccounts()
            val graphs = FakeAccountGraphs(persistentListOf(first.graph, second.graph), activeSlot = 0)
            val avatars = avatarsOf(graphs)
            graphs.active.value = 1

            alertKeyword(second, graphs, avatars)

            assertOnlyAsked(second, first)
        }

    @Test
    fun `an account that is not on the screens gets its pictures too`() =
        runTest {
            val (first, second) = twoAccounts()
            second.reminders.set(reminder)
            second.birthdays.set(birthday)
            val graphs = FakeAccountGraphs(persistentListOf(first.graph, second.graph), activeSlot = 0)

            val avatars = avatarsOf(graphs)

            ringReminder(slot = 1, graphs, avatars)
            ringBirthday(slot = 1, graphs, avatars)
            alertKeyword(second, graphs, avatars)

            assertOnlyAsked(second, first)
        }

    @Test
    fun `while the demo shows, an account's notifications still take their pictures from the account's files`() =
        runTest {
            // The accounts' graphs never hold the demo, and name the account behind it as the shown one.
            val account = SwitchedAccount(this, slot = 0)
            val demo = SwitchedAccount(this, slot = DEMO_SLOT)
            account.reminders.set(reminder)
            account.birthdays.set(birthday)
            val graphs = FakeAccountGraphs(persistentListOf(account.graph), activeSlot = 0)
            val avatars = avatarsOf(graphs)

            ringReminder(slot = 0, graphs, avatars)
            ringBirthday(slot = 0, graphs, avatars)
            alertKeyword(account, graphs, avatars)

            assertOnlyAsked(account, demo)
        }

    private object BirthdayMorning : WallClock {
        private val now = Instant.parse("2026-11-24T09:00:00Z")
        override val minutes = MutableStateFlow(now)

        override fun now(): Instant = now

        override fun zone(): ZoneId = ZoneOffset.UTC
    }

    private companion object {
        const val DEMO_SLOT = -1
    }
}
