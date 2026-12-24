package dev.kyralabs.pingogram.feature.chats.ui.catchup

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chats.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chats.ui.FakeGroupRepository
import dev.kyralabs.pingogram.feature.chats.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.chats.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.chats.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chats.ui.goldenPath
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.Locale

/**
 * Catch-up on 25 December (`REQUIREMENTS.md` FR-X31), from its view model: "All caught up" and the empty state with
 * the winter picture, and, with Appearance → "Holiday decorations" off, against the goldens of the rest of the year
 * ([CatchUpScreenshotTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class CatchUpHolidaysScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun doneLight() = capture(done, ScreenshotVariant.Light, golden("doneLight"))

    @Test
    fun doneDark() = capture(done, ScreenshotVariant.Dark, golden("doneDark"))

    @Test
    @Config(qualifiers = "w411dp-h1400dp-xxhdpi", fontScale = FONT_SCALE_200)
    fun doneFontScale200() = capture(done, ScreenshotVariant.Light, golden("doneFontScale200"))

    @Test
    fun emptyLight() = capture(empty, ScreenshotVariant.Light, golden("emptyLight"))

    @Test
    fun emptyDark() = capture(empty, ScreenshotVariant.Dark, golden("emptyDark"))

    @Test
    fun `with the decorations off, all caught up looks as it does the rest of the year`() =
        capture(done, ScreenshotVariant.Light, restOfTheYear("doneLight"), decorations = false)

    @Test
    fun `with the decorations off, all caught up in dark looks as it does the rest of the year`() =
        capture(done, ScreenshotVariant.Dark, restOfTheYear("doneDark"), decorations = false)

    @Test
    fun `with the decorations off, the empty state looks as it does the rest of the year`() =
        capture(empty, ScreenshotVariant.Light, restOfTheYear("emptyLight"), decorations = false)

    private fun golden(name: String) = goldenPath(javaClass, name)

    private fun restOfTheYear(name: String) = goldenPath(CatchUpScreenshotTest::class.java, name)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        round: CatchUpRound,
        variant: ScreenshotVariant,
        path: String,
        decorations: Boolean = true,
    ) {
        val viewModel = viewModel(round, ChatListSettings(showHolidayDecorations = decorations))
        composeRule.setContent {
            ScreenshotTheme(variant) { CatchUpRoute(onBack = {}, onOpenChat = {}, viewModel = viewModel) }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(path)
    }

    private fun viewModel(
        round: CatchUpRound,
        chatListSettings: ChatListSettings,
    ): CatchUpViewModel {
        val chats = FakeChatRepository()
        val clock = FakeWallClock(DECEMBER_25)
        return CatchUpViewModel(
            savedStateHandle = SavedStateHandle().also(round::saveTo),
            catchUpChats =
                CatchUpChats(chats, FakeChatListSettingsRepository(chatListSettings), FakeChatLockRepository()),
            sources = CatchUpSources(chats, FakeMessageRepository(), FakeUserRepository(), FakeGroupRepository()),
            clock = clock,
            cardMapper = CatchUpCardMapper(clock, FakeTimePatterns(), locale = { Locale.US }),
            dispatcher = Dispatchers.Unconfined,
        )
    }

    private companion object {
        val DECEMBER_25: Instant = Instant.parse("2026-12-25T09:00:00Z")

        /** The round of [CatchUpPreviewData.done], begun four minutes ago. */
        val done =
            CatchUpRound(
                queue = emptyList(),
                total = 12,
                read = (1L..9L).toList(),
                replied = listOf(10L, 11L),
                skipped = listOf(12L),
                startedAt = DECEMBER_25.minusSeconds(240).toEpochMilli(),
            )

        /** Catch-up opened with nothing unread. */
        val empty = CatchUpRound(queue = emptyList(), total = 0, startedAt = DECEMBER_25.toEpochMilli())
    }
}
