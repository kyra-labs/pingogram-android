package dev.kyralabs.pingogram.feature.settings.ui.passcode

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import dev.kyralabs.pingogram.core.domain.model.PasscodeType
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.testing.withTexts
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.lockedchats.ChatUnlockScreen
import dev.kyralabs.pingogram.feature.settings.ui.lockedchats.ChatUnlockUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The buttons below a passcode's entry where their labels don't fit side by side, at the normal font size. A
 * password's submit button stands with the fingerprint button above the other one; a PIN's row stays, the other
 * button's label wrapping beside the fingerprint button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PasscodeButtonsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var inputModes: InputModeManager
    private val password = PasscodeEntryUiState(type = PasscodeType.Password)
    private val pin = PasscodeEntryUiState(type = PasscodeType.Pin)

    @Test
    fun `on the lock screen, the fingerprint and Unlock stand above Forgot passcode`() {
        setLockScreen(password)

        assertFingerprintAndSubmitAboveOther()
        assertEquals("as wide as the keypad", PIN_PAD, button(OTHER).width, 0f)
        composeRule.assertAccessible()
    }

    @Test
    @Config(qualifiers = SMALL_LANDSCAPE)
    fun `on a small phone in landscape, they stack in their half of the window`() {
        setLockScreen(password)

        assertFingerprintAndSubmitAboveOther()
        assertTrue("in the end half", button(OTHER).left >= window().center.x)
        assertTrue("inside the window", button(OTHER).right <= window().right)
    }

    @Test
    fun `before locked chats, the fingerprint and Unlock stand above Cancel`() {
        setScreen {
            val state = ChatUnlockUiState(entry = password, biometricUnlock = true)
            ChatUnlockScreen(TITLE, state, input(), onEvent = {}, onBiometricUnlock = {}, onCancel = {})
        }

        assertFingerprintAndSubmitAboveOther()
    }

    @Test
    fun `setting a passcode, Next stands above the switch to a PIN`() {
        setScreen { SetPasscodeScreen(SetPasscodeUiState(entry = password), input(), onEvent = {}, onBack = {}) }

        val submit = button(SUBMIT)
        val other = button(OTHER)
        assertEquals("the space between", SPACE, other.top - submit.bottom, 0f)
        assertEquals("equally wide", other.left to other.right, submit.left to submit.right)
    }

    @Test
    fun `without the other button, the fingerprint and Unlock stay on one line inside the window`() {
        setScreen {
            val state = ChatUnlockUiState(entry = password, biometricUnlock = true)
            ChatUnlockScreen(TITLE, state, input(), onEvent = {}, onBiometricUnlock = {}, onCancel = null)
        }

        assertFingerprintBeforeSubmit()
        assertFingerprintIsWhole()
    }

    @Test
    fun `Next alone stands at the end`() {
        texts = mapOf(R.string.settings_passcode_next to "Go")
        setScreen {
            val state = PasscodeLockUiState.Verify(password)
            PasscodeLockScreen(state, input(), onEvent = {}, onSetPasscode = {}, onBack = {})
        }

        assertEquals(window().center.x + PIN_PAD / 2, button("Go").right, 1f)
        assertTrue("only as wide as it needs", button("Go").width < PIN_PAD / 2)
    }

    @Test
    fun `below a PIN, the fingerprint button keeps its size and the text beside it wraps`() {
        setLockScreen(pin)

        assertTextWrapsBesideFingerprint()
        composeRule.assertAccessible()
    }

    @Test
    @Config(qualifiers = SMALL_LANDSCAPE)
    fun `on a small phone in landscape, a PIN's fingerprint button keeps its size too`() {
        setLockScreen(pin)

        assertTextWrapsBesideFingerprint()
        assertTrue("in the start half", button(fingerprint()).right <= window().center.x)
    }

    @Test
    fun `stacked, the Tab key goes from the fingerprint to Unlock to Forgot passcode`() {
        setLockScreen(password)

        assertTabGoesThrough(hasContentDescription(FINGERPRINT), hasText(SUBMIT), hasText(OTHER))
    }

    @Test
    fun `side by side, the Tab key goes from Forgot passcode to the fingerprint to Unlock`() {
        texts = SHORT_TEXTS
        setLockScreen(password)

        assertTabGoesThrough(hasText("Forgot?"), hasContentDescription(FINGERPRINT), hasText("Open"))
    }

    @Test
    fun `stacked, screen readers go from the fingerprint to Unlock to Forgot passcode`() {
        setLockScreen(password)

        val submit = composeRule.onNodeWithText(SUBMIT).fetchSemanticsNode()
        assertEquals(submit.id, nextForScreenReaders(fingerprint()))
        assertEquals(composeRule.onNodeWithText(OTHER).fetchSemanticsNode().id, nextForScreenReaders(submit))
    }

    @Test
    fun `while checking, Unlock keeps its size, stacked`() = assertSubmitKeepsSize(SUBMIT)

    @Test
    fun `while checking, Unlock keeps its size, side by side`() {
        texts = SHORT_TEXTS
        assertSubmitKeepsSize("Open")
        assertEquals(button("Forgot?").center.y, button(named("Open")).center.y, HALF_PIXEL)
    }

    /** The text of the button with [label] shows no more while it checks, and its name stays. */
    private fun assertSubmitKeepsSize(label: String) {
        var entry by mutableStateOf(password)
        setScreen { LockScreen(LockUiState(entry, biometricUnlock = true), input(), {}, {}) }
        val before = button(label)
        assertTrue("$before is shown", before.width > 0)

        composeRule.mainClock.autoAdvance = false
        entry = password.copy(isChecking = true)
        composeRule.mainClock.advanceTimeBy(CHECKING_MILLIS)

        assertEquals(before, button(named(label)))
    }

    private var texts =
        mapOf(
            R.string.lock_unlock to SUBMIT,
            R.string.settings_passcode_next to SUBMIT,
            R.string.lock_forgot to OTHER,
            R.string.locked_chats_cancel to OTHER,
            R.string.settings_passcode_use_pin to OTHER,
        )

    private fun setLockScreen(entry: PasscodeEntryUiState) =
        setScreen { LockScreen(LockUiState(entry, biometricUnlock = true), input(), {}, {}) }

    /** Shows [content] with labels of the test's own, those of the buttons too long for one line. */
    private fun setScreen(content: @Composable () -> Unit) =
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            val resources = composeRule.activity.resources.withTexts(texts + (R.string.lock_biometric to FINGERPRINT))
            CompositionLocalProvider(LocalResources provides resources) {
                PingogramTheme(dynamicColor = false) { content() }
            }
        }

    @Composable
    private fun input() = remember { PasscodeInput() }

    private fun assertFingerprintAndSubmitAboveOther() {
        assertFingerprintBeforeSubmit()
        assertFingerprintIsWhole()
        val submit = button(SUBMIT)
        val other = button(OTHER)
        assertEquals("the space between", SPACE, other.top - submit.bottom, 0f)
        assertEquals("equally wide", other.left to other.right, button(fingerprint()).left to submit.right)
    }

    private fun assertFingerprintBeforeSubmit() {
        val fingerprint = button(fingerprint())
        val submit = button(SUBMIT)
        assertEquals("on one line", fingerprint.center.y, submit.center.y, HALF_PIXEL)
        assertEquals("the space between", SPACE, submit.left - fingerprint.right, 0f)
        assertTrue("$submit is inside ${window()}", submit.right <= window().right)
    }

    private fun assertTextWrapsBesideFingerprint() {
        assertFingerprintIsWhole()
        val fingerprint = button(fingerprint())
        val other = button(OTHER)
        assertEquals("on one line", fingerprint.center.y, other.center.y, HALF_PIXEL)
        assertTrue("$other is before $fingerprint", other.right <= fingerprint.left)
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithText(OTHER, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("the text wraps", layouts.single().lineCount > 1)
    }

    private fun assertFingerprintIsWhole() {
        val size = fingerprint().size
        assertEquals(ICON_BUTTON to ICON_BUTTON, size.width to size.height)
        assertTrue("inside the window", button(fingerprint()).right <= window().right)
    }

    /** The Tab key moves the focus from the first of [buttons] to each next one. */
    private fun assertTabGoesThrough(vararg buttons: SemanticsMatcher) {
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        composeRule.onNode(buttons.first()).requestFocus()
        buttons.drop(1).forEach {
            composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
            composeRule.onNode(it).assertIsFocused()
        }
    }

    /** The id of the node screen readers move to after [node]. */
    private fun nextForScreenReaders(node: SemanticsNode): Int {
        val root = checkNotNull(node.root)
        root.forceAccessibilityForTesting(true)
        val provider = (root as ViewRootForTest).view.accessibilityNodeProvider
        val info = checkNotNull(provider.createAccessibilityNodeInfo(node.id))
        provider.addExtraDataToAccessibilityNodeInfo(node.id, info, TRAVERSAL_BEFORE, null)
        return info.extras.getInt(TRAVERSAL_BEFORE, -1)
    }

    private fun window(): Rect = composeRule.onRoot().fetchSemanticsNode().boundsInRoot

    private fun fingerprint(): SemanticsNode = named(FINGERPRINT)

    private fun named(name: String): SemanticsNode = composeRule.onNodeWithContentDescription(name).fetchSemanticsNode()

    private fun button(text: String): Rect = button(composeRule.onNodeWithText(text).fetchSemanticsNode())

    /** A button's place with its touch target, which is what the layout measures. */
    private fun button(node: SemanticsNode): Rect = node.touchBoundsInRoot

    private companion object {
        /** A small phone in landscape: a password's field and buttons have less than the keypad's width. */
        const val SMALL_LANDSCAPE = "w640dp-h360dp-land-xxhdpi"

        const val TITLE = "Locked"
        const val FINGERPRINT = "Fingerprint"
        const val SUBMIT = "Open everything again with the password that I have typed above"
        const val OTHER = "I no longer know what I chose, so help me get in some other way"

        val SHORT_TEXTS = mapOf(R.string.lock_unlock to "Open", R.string.lock_forgot to "Forgot?")
        const val TRAVERSAL_BEFORE = "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"

        /** `sizes.pinPadMaxWidth`, `spacing.small` and Material's small icon button at this screen's density. */
        const val PIN_PAD = 1080f
        const val SPACE = 24f
        const val ICON_BUTTON = 120
        const val HALF_PIXEL = 0.5f
        const val CHECKING_MILLIS = 500L
    }
}
