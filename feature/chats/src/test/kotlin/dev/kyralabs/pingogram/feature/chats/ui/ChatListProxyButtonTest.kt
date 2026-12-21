package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Chats header's proxy button (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar", `REQUIREMENTS.md` FR-X27): only
 * while a proxy carries the connection, named for screen readers with what a tap does, opening the Proxy page; with
 * goldens of the header with and without it in every look the audit asks for.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatListProxyButtonTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var proxiesOpened = 0
    private val actions =
        ChatListHeaderActions(
            search = GlobalSearchState(),
            searchOpen = mutableStateOf(false),
            openSearch = {},
            openAccount = {},
            openProxies = { proxiesOpened++ },
        )

    private val proxyOn get() = string(R.string.chat_list_proxy_on)

    @Test
    fun `while no proxy is on the header has no proxy button`() {
        show(ScreenshotVariant.Light, throughProxy = false)

        composeRule.onNodeWithContentDescription(proxyOn).assertDoesNotExist()
    }

    @Test
    fun `while a proxy is on the header says so, a button that says what a tap does and opens the Proxy page`() {
        show(ScreenshotVariant.Light, throughProxy = true)

        composeRule
            .onNodeWithContentDescription(proxyOn)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(
                SemanticsMatcher("taps to open the proxy settings") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == string(R.string.chat_list_proxy_open)
                },
            ).performClick()
        assertEquals(1, proxiesOpened)
        composeRule.assertAccessible()
    }

    @Test
    fun onLight() = capture(ScreenshotVariant.Light, "on.light", throughProxy = true)

    @Test
    fun offLight() = capture(ScreenshotVariant.Light, "off.light", throughProxy = false)

    @Test
    fun onDark() = capture(ScreenshotVariant.Dark, "on.dark", throughProxy = true)

    @Test
    fun offDark() = capture(ScreenshotVariant.Dark, "off.dark", throughProxy = false)

    @Test
    fun onAmoled() = capture(ScreenshotVariant.Amoled, "on.amoled", throughProxy = true)

    @Test
    fun offAmoled() = capture(ScreenshotVariant.Amoled, "off.amoled", throughProxy = false)

    @Test
    fun onHighContrast() = capture(ScreenshotVariant.HighContrast, "on.highContrast", throughProxy = true)

    @Test
    fun offHighContrast() = capture(ScreenshotVariant.HighContrast, "off.highContrast", throughProxy = false)

    @Test
    fun onRtl() = capture(ScreenshotVariant.Rtl, "on.rtl", throughProxy = true)

    @Test
    fun offRtl() = capture(ScreenshotVariant.Rtl, "off.rtl", throughProxy = false)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun onFontScale200() = capture(ScreenshotVariant.Light, "on.fontScale200", throughProxy = true)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun offFontScale200() = capture(ScreenshotVariant.Light, "off.fontScale200", throughProxy = false)

    @Test
    @Config(qualifiers = LANDSCAPE_PHONE)
    fun onLandscape() = capture(ScreenshotVariant.Light, "on.landscape", throughProxy = true)

    @Test
    @Config(qualifiers = LANDSCAPE_PHONE)
    fun offLandscape() = capture(ScreenshotVariant.Light, "off.landscape", throughProxy = false)

    private fun capture(
        variant: ScreenshotVariant,
        name: String,
        throughProxy: Boolean,
    ) {
        show(variant, throughProxy)
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private fun show(
        variant: ScreenshotVariant,
        throughProxy: Boolean,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatListScreen(
                    state = if (throughProxy) ChatListPreviewData.throughProxy else ChatListPreviewData.content,
                    onEvent = {},
                    summary = { ChatListPreviewData.summary },
                    headerActions = actions,
                    onEditFolder = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        /** A phone on its side. */
        const val LANDSCAPE_PHONE = "w891dp-h411dp-land-xxhdpi"
    }
}
