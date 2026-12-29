package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettings
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.EXPANDED
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.settings.ui.captureScreen
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Folder tabs page (owner decision 2026-12-28): the default settings, counters off, icons alone at the bottom,
 * each tab style, the tabs at the bottom, no folders, loading, an expanded window, 200% font scale, and the audit's
 * variants (`docs/DESIGN_SYSTEM.md` §12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class FolderTabsScreenshotTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture("light", ThemeMode.Light, content())

    @Test
    fun dark() = capture("dark", ThemeMode.Dark, content())

    @Test
    fun countersOffLight() =
        capture("countersOffLight", ThemeMode.Light, content(ChatListSettings(showFolderTabCounters = false)))

    @Test
    fun iconsBottomDark() = capture("iconsBottomDark", ThemeMode.Dark, content(iconsBottom))

    @Test
    fun iconsAndNamesLight() =
        capture(
            "iconsAndNamesLight",
            ThemeMode.Light,
            content(ChatListSettings(folderTabStyle = FolderTabStyle.IconAndText)),
        )

    @Test
    fun tabsAtBottomLight() =
        capture("tabsAtBottomLight", ThemeMode.Light, content(ChatListSettings(folderTabsAtBottom = true)))

    @Test
    fun noFoldersLight() = capture("noFoldersLight", ThemeMode.Light, noFolders)

    @Test
    fun noFoldersDark() = capture("noFoldersDark", ThemeMode.Dark, noFolders)

    @Test
    @Config(qualifiers = TALL, fontScale = FONT_SCALE_200)
    fun fontScale200() = capture("fontScale200", ThemeMode.Light, content())

    @Test
    fun amoled() = captureAudit(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = captureAudit(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = captureAudit(ScreenshotVariant.Rtl)

    @Test
    @Config(qualifiers = EXPANDED)
    fun expandedLight() = capture("expandedLight", ThemeMode.Light, content())

    @Test
    fun loading() = capture("loading", ThemeMode.Light, FolderTabsUiState.Loading)

    private val iconsBottom =
        ChatListSettings(
            folderTabStyle = FolderTabStyle.Icon,
            folderTabsAtBottom = true,
            showEditFoldersButton = false,
            folderTabCountersIncludeMuted = true,
        )

    private val folders =
        persistentListOf(
            SampleFolder("Work", "Work"),
            SampleFolder("Family", "Favorite"),
            SampleFolder("News", "Channels"),
        )

    private val noFolders = FolderTabsUiState.Content(ChatListSettings())

    private fun content(settings: ChatListSettings = ChatListSettings()) = FolderTabsUiState.Content(settings, folders)

    private fun captureAudit(variant: ScreenshotVariant) =
        composeRule.captureScreen(javaClass, variant.goldenName, variant) {
            FolderTabsScreen(content(), onEvent = {}, onBack = {})
        }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        state: FolderTabsUiState,
    ) = composeRule.captureScreen(javaClass, name, themeMode) {
        FolderTabsScreen(state, onEvent = {}, onBack = {})
    }
}

/** A phone as [COMPACT], tall enough for the whole page at twice the font size. */
private const val TALL = "w411dp-h1600dp-xxhdpi"
