package dev.kyralabs.pingogram.feature.settings.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.ThemePalette
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.model.WallpaperImage
import dev.kyralabs.pingogram.core.testing.FakeAppearanceRepository
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeWallpaperRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceViewModelTest {
    private val repository = FakeAppearanceRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val chatListSettings = FakeChatListSettingsRepository()

    private val wallpapers = FakeWallpaperRepository()

    private fun TestScope.viewModel() =
        AppearanceViewModel(repository, chatListSettings, wallpapers).also { runCurrent() }

    private fun TestScope.effectsOf(viewModel: AppearanceViewModel): List<AppearanceEffect> {
        val effects = mutableListOf<AppearanceEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
        return effects
    }

    private fun TestScope.send(
        viewModel: AppearanceViewModel,
        event: AppearanceEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    private val AppearanceViewModel.state get() = uiState.value

    @Test
    fun `is loading until the settings are read`() =
        runTest {
            assertEquals(AppearanceUiState.Loading, viewModel().state)
        }

    @Test
    fun `shows the saved settings`() =
        runTest {
            val viewModel = viewModel()

            repository.save(AppearanceSettings(themeMode = ThemeMode.Dark, amoled = true))
            runCurrent()

            assertEquals(
                AppearanceUiState.Content(AppearanceSettings(themeMode = ThemeMode.Dark, amoled = true)),
                viewModel.state,
            )
        }

    @Test
    fun `shows the account's wallpapers as TDLib announces them`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()

            wallpapers.announce(light = PHOTO, dark = null)
            runCurrent()

            val content = viewModel.state as AppearanceUiState.Content
            assertEquals(PHOTO, content.wallpapers.forTheme(dark = false))
            assertEquals(null, content.wallpapers.forTheme(dark = true))
        }

    @Test
    fun `a color theme and the group bubbles picked on the page are saved and shown`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()

            send(viewModel, AppearanceEvent.SetColorTheme(ColorThemeOption.Palette(ThemePalette.Teal)))
            send(viewModel, AppearanceEvent.SetGroupBubbles(GroupBubbles.Vibrant))

            val settings = (viewModel.state as AppearanceUiState.Content).settings
            assertEquals(ThemePalette.Teal, settings.palette)
            assertEquals(false, settings.dynamicColor)
            assertEquals(ChatAppearance(groupBubbles = GroupBubbles.Vibrant), settings.chat)
        }

    @Test
    fun `choosing the chat header saves it`() =
        runTest {
            val viewModel = viewModel()

            send(viewModel, AppearanceEvent.SetChatHeaderStyle(ChatHeaderStyle.Detailed))

            val settings = (viewModel.state as AppearanceUiState.Content).settings
            assertEquals(ChatAppearance(headerStyle = ChatHeaderStyle.Detailed), settings.chat)
        }

    @Test
    fun `shouts show at first, and turning them off saves it`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()
            assertTrue((viewModel.state as AppearanceUiState.Content).settings.chat.shouts)

            send(viewModel, AppearanceEvent.SetShouts(false))

            assertFalse((viewModel.state as AppearanceUiState.Content).settings.chat.shouts)
            assertFalse(
                repository.appearance
                    .first()
                    .chat.shouts,
            )
        }

    @Test
    fun `picking the wallpaper's colors turns dynamic color back on, keeping the theme`() =
        runTest {
            repository.save(AppearanceSettings(colorSource = ColorSource.Basic, palette = ThemePalette.Pink))
            val viewModel = viewModel()

            send(viewModel, AppearanceEvent.SetColorTheme(ColorThemeOption.Wallpaper))

            val settings = (viewModel.state as AppearanceUiState.Content).settings
            assertEquals(true, settings.dynamicColor)
            assertEquals(ThemePalette.Pink, settings.palette)
        }

    @Test
    fun `reset puts the look back to its defaults, says so, and undo brings it back`() =
        runTest {
            val custom =
                AppearanceSettings(
                    themeMode = ThemeMode.Dark,
                    colorSource = ColorSource.Basic,
                    palette = ThemePalette.Teal,
                    contrast = Contrast.High,
                    amoled = true,
                    chat =
                        ChatAppearance(
                            textScale = 1.2f,
                            groupBubbles = GroupBubbles.Tinted,
                            wallpaperDimming = 30,
                            headerStyle = ChatHeaderStyle.Detailed,
                            shouts = false,
                        ),
                )
            repository.save(custom)
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, AppearanceEvent.Reset)

            assertEquals(AppearanceUiState.Content(AppearanceSettings()), viewModel.state)
            assertEquals(listOf<AppearanceEffect>(AppearanceEffect.ResetDone), effects)

            send(viewModel, AppearanceEvent.UndoReset)

            assertEquals(AppearanceUiState.Content(custom), viewModel.state)
        }

    @Test
    fun `a reset that cannot be saved shows the error and offers no undo`() =
        runTest {
            repository.save(AppearanceSettings(themeMode = ThemeMode.Dark))
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val error = DomainError.Unknown(0, "disk full")
            repository.failure = error

            send(viewModel, AppearanceEvent.Reset)

            assertEquals(listOf<AppearanceEffect>(AppearanceEffect.ShowError(error)), effects)
            assertEquals(AppearanceUiState.Content(AppearanceSettings(themeMode = ThemeMode.Dark)), viewModel.state)
        }

    @Test
    fun `choosing a theme saves it and shows it`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()

            send(viewModel, AppearanceEvent.SetThemeMode(ThemeMode.Light))

            assertEquals(AppearanceUiState.Content(AppearanceSettings(themeMode = ThemeMode.Light)), viewModel.state)
        }

    @Test
    fun `turning AMOLED black on saves it`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()

            send(viewModel, AppearanceEvent.SetAmoled(true))

            assertEquals(AppearanceUiState.Content(AppearanceSettings(amoled = true)), viewModel.state)
        }

    @Test
    fun `choosing a contrast level saves it`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()

            send(viewModel, AppearanceEvent.SetContrast(Contrast.High))

            assertEquals(AppearanceUiState.Content(AppearanceSettings(contrast = Contrast.High)), viewModel.state)
        }

    @Test
    fun `a change that cannot be saved shows the error and changes nothing`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val error = DomainError.Unknown(0, "Disk full")
            repository.failure = error

            send(viewModel, AppearanceEvent.SetThemeMode(ThemeMode.Dark))

            assertEquals(listOf(AppearanceEffect.ShowError(error)), effects)
            assertEquals(AppearanceUiState.Content(AppearanceSettings()), viewModel.state)
        }

    @Test
    fun `saved changes show no message`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, AppearanceEvent.SetAmoled(true))

            assertTrue(effects.isEmpty())
        }

    @Test
    fun `stories show at first, and turning them off saves and shows`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()
            assertTrue((viewModel.state as AppearanceUiState.Content).chatList.showStories)

            send(viewModel, AppearanceEvent.SetShowStories(false))

            assertFalse(chatListSettings.settings.value.showStories)
            assertFalse((viewModel.state as AppearanceUiState.Content).chatList.showStories)
        }

    @Test
    fun `stories that cannot be hidden stay shown, with a snackbar`() =
        runTest {
            repository.save(AppearanceSettings())
            chatListSettings.failure = DomainError.Unknown(0, "Disk full")
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, AppearanceEvent.SetShowStories(false))

            assertTrue((viewModel.state as AppearanceUiState.Content).chatList.showStories)
            assertTrue(effects.single() is AppearanceEffect.ShowError)
        }

    @Test
    fun `chat type icons show at first, and turning them off saves and shows`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()
            assertTrue((viewModel.state as AppearanceUiState.Content).chatList.showChatTypeIcons)

            send(viewModel, AppearanceEvent.SetShowChatTypeIcons(false))

            assertFalse(chatListSettings.settings.value.showChatTypeIcons)
            assertFalse((viewModel.state as AppearanceUiState.Content).chatList.showChatTypeIcons)
        }

    @Test
    fun `holiday decorations show at first, turning them off saves and shows, and a reset leaves them off`() =
        runTest {
            repository.save(AppearanceSettings())
            val viewModel = viewModel()
            assertTrue((viewModel.state as AppearanceUiState.Content).chatList.showHolidayDecorations)

            send(viewModel, AppearanceEvent.SetShowHolidayDecorations(false))

            assertFalse(chatListSettings.settings.value.showHolidayDecorations)
            assertFalse((viewModel.state as AppearanceUiState.Content).chatList.showHolidayDecorations)

            // As the chat list's other switches: "Reset" is the look's.
            send(viewModel, AppearanceEvent.Reset)
            assertFalse(chatListSettings.settings.value.showHolidayDecorations)
        }

    private companion object {
        val PHOTO = Wallpaper.Photo(1, WallpaperImage(FileRef(10, 0)), isBlurred = false)
    }
}
