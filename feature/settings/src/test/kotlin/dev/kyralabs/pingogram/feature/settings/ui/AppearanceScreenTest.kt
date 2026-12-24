package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaper
import dev.kyralabs.pingogram.core.domain.model.ColorSource
import dev.kyralabs.pingogram.core.domain.model.Contrast
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.ThemePalette
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.model.WallpaperImage
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.themeColorScheme
import dev.kyralabs.pingogram.feature.settings.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What the Appearance page shows and sends: the theme and contrast choices, the switches (whole rows, read as
 * switches), dynamic color only where the device has it, and the contrast level that follows the system on Android
 * 14+. The screen is stateless: these check its events.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AppearanceScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<AppearanceEvent>()
    private var themeOpened = 0
    private var chatAppearanceOpened = 0
    private var wallpaperOpened = 0
    private val performedHaptics = mutableListOf<HapticFeedbackType>()
    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                performedHaptics += hapticFeedbackType
            }
        }

    /** A stand-in for the wallpaper's colors, which Robolectric has none of. */
    private val wallpaper =
        WallpaperSchemes(
            light = themeColorScheme(ThemePalette.Blue, dark = false, Contrast.Standard),
            dark = themeColorScheme(ThemePalette.Blue, dark = true, Contrast.Standard),
        )

    private fun setScreen(
        settings: AppearanceSettings = AppearanceSettings(),
        wallpapers: AccountWallpapers = AccountWallpapers(),
        wallpaperSchemes: WallpaperSchemes? = wallpaper,
        systemContrast: Contrast? = null,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    AppearanceScreen(
                        state = AppearanceUiState.Content(settings, wallpapers = wallpapers),
                        onEvent = { events += it },
                        onBack = {},
                        pages =
                            AppearancePages(
                                onOpenColorTheme = { themeOpened++ },
                                onOpenChatAppearance = { chatAppearanceOpened++ },
                                onOpenWallpaper = { wallpaperOpened++ },
                            ),
                        wallpaperSchemes = wallpaperSchemes,
                        systemContrast = systemContrast,
                    )
                }
            }
        }
    }

    private fun fallbackNote(
        @StringRes theme: Int,
    ) = RuntimeEnvironment.getApplication().getString(R.string.settings_contrast_fallback_theme, string(theme))

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private fun node(
        @StringRes id: Int,
    ) = composeRule.onNodeWithText(string(id), useUnmergedTree = false)

    /** A color theme's chip, named [name] for screen readers. */
    private fun chip(
        @StringRes name: Int,
    ) = composeRule.onNodeWithContentDescription(string(name))

    /** The row of a switch: the node with the switch's role and [title]. */
    private fun switchRow(
        @StringRes title: Int,
    ) = composeRule.onNode(
        hasText(string(title)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
    )

    @Test
    fun `shows the saved theme mode selected`() {
        setScreen(AppearanceSettings(themeMode = ThemeMode.Dark))

        node(R.string.settings_theme_dark).assertIsSelected()
        node(R.string.settings_theme_system).assertIsNotSelected()
    }

    @Test
    fun `the theme modes are cards side by side, which screen readers hear as radio buttons`() {
        setScreen()

        val system = node(R.string.settings_theme_system).getUnclippedBoundsInRoot()
        val light = node(R.string.settings_theme_light).getUnclippedBoundsInRoot()
        assertEquals(system.top, light.top)
        node(R.string.settings_theme_light)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @Test
    fun `choosing another theme mode saves it with a segment tick`() {
        setScreen()

        node(R.string.settings_theme_light).performClick()

        assertEquals(listOf(AppearanceEvent.SetThemeMode(ThemeMode.Light)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), performedHaptics)
    }

    @Test
    fun `the AMOLED row toggles AMOLED black with a toggle-on haptic`() {
        setScreen()

        switchRow(R.string.settings_amoled).assertIsOff().performClick()

        assertEquals(listOf(AppearanceEvent.SetAmoled(true)), events)
        assertEquals(listOf(HapticFeedbackType.ToggleOn), performedHaptics)
    }

    @Test
    fun `a color theme's chip picks it, and All themes opens the Theme page`() {
        setScreen(AppearanceSettings(colorSource = ColorSource.Basic, palette = ThemePalette.Teal))

        chip(R.string.settings_color_theme_teal).assertIsSelected()
        chip(R.string.settings_color_theme_purple).performScrollTo().performClick()
        node(R.string.settings_color_theme_all).performClick()

        assertEquals(
            listOf(AppearanceEvent.SetColorTheme(ColorThemeOption.Palette(ThemePalette.Purple))),
            events,
        )
        assertEquals(1, themeOpened)
    }

    @Test
    fun `with dynamic color the wallpaper's colors are the chosen chip`() {
        setScreen(AppearanceSettings(colorSource = ColorSource.PhoneWallpaper, palette = ThemePalette.Teal))

        chip(R.string.settings_color_theme_wallpaper).assertIsSelected()
        chip(R.string.settings_color_theme_teal).assertIsNotSelected()
    }

    @Test
    fun `below Android 12 the generated theme is chosen and no wallpaper chip shows`() {
        setScreen(AppearanceSettings(colorSource = ColorSource.PhoneWallpaper), wallpaperSchemes = null)

        chip(R.string.settings_color_theme_pingogram).assertIsSelected()
        chip(R.string.settings_color_theme_wallpaper).assertDoesNotExist()
    }

    @Test
    fun `Reset at the top bar's end resets the look`() {
        setScreen()

        node(R.string.settings_appearance_reset).performClick()

        assertEquals(listOf(AppearanceEvent.Reset), events)
    }

    @Test
    fun `group bubbles are chosen on the page`() {
        setScreen()

        node(R.string.settings_group_bubbles_tinted).performScrollTo().performClick()

        assertEquals(listOf(AppearanceEvent.SetGroupBubbles(GroupBubbles.Tinted)), events)
    }

    @Test
    fun `holiday decorations are listed and on by default, and the row turns them off`() {
        setScreen()

        switchRow(R.string.settings_holiday_decorations).performScrollTo().assertIsOn().performClick()

        assertEquals(listOf(AppearanceEvent.SetShowHolidayDecorations(false)), events)
    }

    @Test
    fun `shouts are on by default, with a preview screen readers skip, and the row turns them off`() {
        setScreen()

        switchRow(R.string.settings_shouts).performScrollTo().assertIsOn()
        composeRule.onNodeWithText(string(R.string.settings_shouts_sample)).assertDoesNotExist()
        composeRule
            .onNodeWithText(string(R.string.settings_shouts_sample), useUnmergedTree = true)
            .assertIsDisplayed()
        switchRow(R.string.settings_shouts).performClick()

        assertEquals(listOf(AppearanceEvent.SetShouts(false)), events)
        assertEquals(listOf(HapticFeedbackType.ToggleOff), performedHaptics)
    }

    @Test
    fun `with shouts off the row is off and its preview shows the word in a bubble`() {
        setScreen(AppearanceSettings(chat = ChatAppearance(shouts = false)))

        switchRow(R.string.settings_shouts).performScrollTo().assertIsOff().performClick()
        composeRule
            .onNodeWithText(string(R.string.settings_shouts_sample), useUnmergedTree = true)
            .assertIsDisplayed()

        assertEquals(listOf(AppearanceEvent.SetShouts(true)), events)
    }

    @Test
    fun `the chat header is compact by default and chosen on the page`() {
        setScreen()

        node(R.string.settings_chat_header_compact_summary).performScrollTo().assertExists()
        node(R.string.settings_chat_header_detailed).performScrollTo().performClick()

        assertEquals(listOf(AppearanceEvent.SetChatHeaderStyle(ChatHeaderStyle.Detailed)), events)
    }

    @Test
    fun `the Chat appearance row sums up the text size and corners, leaving the wallpaper to its own row`() {
        setScreen(AppearanceSettings(chat = ChatAppearance(textScale = 1.2f, wallpaper = ChatWallpaper.Primary)))
        val row = hasText(string(R.string.settings_chat_appearance))

        composeRule.onNode(row and hasText("120% text", substring = true)).performScrollTo().assertExists()
        composeRule
            .onNode(row and hasText(string(R.string.settings_chat_wallpaper_primary), substring = true))
            .assertDoesNotExist()
        node(R.string.settings_chat_appearance).performScrollTo().performClick()

        assertEquals(1, chatAppearanceOpened)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `with no account wallpaper the Chat wallpaper row names the theme color and opens the page`() {
        setScreen(AppearanceSettings(chat = ChatAppearance(wallpaper = ChatWallpaper.Primary)))

        composeRule
            .onNode(
                hasText(string(R.string.settings_chat_wallpaper_row)) and
                    hasText(string(R.string.settings_chat_wallpaper_primary)),
            ).performScrollTo()
            .performClick()

        assertEquals(1, wallpaperOpened)
        assertEquals(0, chatAppearanceOpened)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `the Chat wallpaper row names the account's wallpaper for the theme the page is in`() {
        setScreen(wallpapers = AccountWallpapers(light = PHOTO, dark = null))

        composeRule
            .onNode(
                hasText(string(R.string.settings_chat_wallpaper_row)) and
                    hasText(string(R.string.settings_wallpaper_summary_photo)),
            ).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `choosing a contrast level saves it`() {
        setScreen()

        node(R.string.settings_contrast_high).assertIsEnabled().performClick()

        assertEquals(listOf(AppearanceEvent.SetContrast(Contrast.High)), events)
    }

    @Test
    fun `on Android 14 and later the contrast follows the system and cannot be changed`() {
        setScreen(AppearanceSettings(contrast = Contrast.Standard), systemContrast = Contrast.Medium)

        node(R.string.settings_contrast_follows_system).assertExists()
        node(R.string.settings_contrast_medium).assertIsOn().assertIsNotEnabled()
        node(R.string.settings_contrast_high).assertIsNotEnabled().performClick()
        assertTrue(events.isEmpty())
    }

    @Test
    fun `medium contrast with dynamic color names the theme it uses instead`() {
        setScreen(
            AppearanceSettings(
                colorSource = ColorSource.PhoneWallpaper,
                palette = ThemePalette.Teal,
                contrast = Contrast.Medium,
            ),
        )

        composeRule.onNodeWithText(fallbackNote(R.string.settings_color_theme_teal)).assertExists()
    }

    @Test
    fun `standard contrast needs no note`() {
        setScreen(AppearanceSettings(contrast = Contrast.Standard))

        composeRule.onNodeWithText(fallbackNote(R.string.settings_color_theme_pingogram)).assertDoesNotExist()
        node(R.string.settings_contrast_follows_system).assertDoesNotExist()
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at a font scale where the contrast's buttons are too narrow they are radio buttons that work alike`() {
        setScreen()

        // One below the other rather than side by side.
        val standard = node(R.string.settings_contrast_standard).performScrollTo().getUnclippedBoundsInRoot()
        val medium = node(R.string.settings_contrast_medium).getUnclippedBoundsInRoot()
        assertTrue(medium.top >= standard.bottom)
        node(R.string.settings_contrast_standard).assertIsSelected()
        node(R.string.settings_contrast_high).performScrollTo().performClick()

        assertEquals(listOf(AppearanceEvent.SetContrast(Contrast.High)), events)
    }

    @Test
    fun `the switches are read as switches`() {
        setScreen()

        switchRow(R.string.settings_amoled).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
    }

    @Test
    fun `the page holds only looks, with the text size on Chat appearance and the folder tabs on Chat folders`() {
        setScreen()

        node(R.string.settings_chat_type_icons).performScrollTo().assertExists()
        node(R.string.settings_group_bubbles).performScrollTo().assertExists()
        for (moved in listOf(
            R.string.settings_chat_text_size,
            R.string.settings_double_tap,
            R.string.settings_snippets,
            R.string.settings_enter_sends_hardware,
            R.string.settings_transcription,
            R.string.settings_raise_to_listen,
            R.string.settings_skip_silence,
            R.string.settings_swipe_actions,
            R.string.shown_first_title,
            R.string.settings_folder_tabs,
            R.string.settings_edit_folders_button,
        )) {
            node(moved).assertDoesNotExist()
        }
    }

    private companion object {
        val PHOTO = Wallpaper.Photo(1, WallpaperImage(FileRef(10, 0)), isBlurred = false)
    }
}
