package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.view.KeyEvent.FLAG_SOFT_KEYBOARD
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import dev.kyralabs.pingogram.core.domain.model.SendKeys
import dev.kyralabs.pingogram.core.ui.sticker.CustomEmojiRenderer
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.text.CustomEmojiField
import dev.kyralabs.pingogram.core.ui.text.TextBlocksLayout
import dev.kyralabs.pingogram.core.ui.text.customEmoji
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chat.R

/**
 * The text field (`docs/DESIGN_SYSTEM.md` §6 Composer), a [BasicTextField] with Material's text field decoration
 * ([TextFieldDefaults.decorator]): `bodyLarge`, its direction taken from what is typed ([userContent]), [placeholder]
 * ("Message") on one line while empty, ending in "…" where it does not fit. In the composer's bar ([inBar]) it has no
 * container of its own, `sizes.composerAction` (48 dp) tall at one line; it grows to [MAX_LINES] lines
 * ([MAX_LINES_LARGE_FONT] from 200% font), then scrolls, the text fading out at its top. Elsewhere (the attach
 * preview's caption, the forward and share sheets' comment) it is a filled tonal pill, `surfaceContainerHighest`, a
 * step above a sheet, at `sizes.composerField` (56 dp).
 *
 * Which Enter sends ([onSend]) follows [LocalSendKeys]: a hardware keyboard's (Shift+Enter and Ctrl+Enter then start a
 * new line; else Ctrl+Enter sends and Enter starts one), and the on-screen keyboard's, whose action key then reads
 * "Send" (else it starts a new line). The selection menu, Ctrl+B/I/U/K and screen readers' actions format the selected
 * text; "Link" asks for an address ([onLink]). [onKeyEvent] sees every key first and takes those it handles (the bot
 * command suggestions' arrows, Enter and Tab). [hint] shows after the text in the placeholder's color, an inline bot's
 * placeholder after "@gif " ([InlineHint]). Not [showKeyboardOnFocus], only a tap opens the keyboard. Tab and
 * Shift+Tab move the focus on ([tabKey]). Custom emoji in the text (a draft's, an edited message's) show their
 * pictures over their fallback emoji, as in bubbles.
 */
@Composable
internal fun ComposerField(
    text: ComposerText,
    onSend: () -> Unit,
    onLink: (TextRange) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.composer_placeholder),
    inBar: Boolean = false,
    onKeyEvent: (KeyEvent) -> Boolean = { false },
    hint: String? = null,
    showKeyboardOnFocus: Boolean = true,
    onAiEdit: (() -> Unit)? = null,
    onSnippets: (() -> Unit)? = null,
) {
    val menus = FieldMenus(text, rememberFormattingLabels(), onLink, onAiEdit, onSnippets)
    val focusManager = LocalFocusManager.current
    val sendKeys = LocalSendKeys.current
    val textLayout = remember { TextLayoutHolder() }
    val scrollState = rememberScrollState()
    val customEmoji = rememberFieldCustomEmoji(text, scrollState)
    val hasSelection by remember(text) { derivedStateOf { !text.state.selection.collapsed } }
    val history by rememberUndoHistory(text.state)
    // onFocusChanged also reports the first state, unfocused: only changes are news.
    val focus = remember { FocusReport() }
    val colors = pillColors()
    val lineLimits = fieldLineLimits(inBar)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val outputTransformation = rememberFormattingTransformation(text)
    val textStyle =
        MaterialTheme.typography.bodyLarge.userContent
            .copy(color = if (focused) colors.focusedTextColor else colors.unfocusedTextColor)
    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
        BasicTextField(
            state = text.state,
            modifier =
                modifier
                    .testTag(COMPOSER_FIELD_TEST_TAG)
                    .heightIn(min = with(MaterialTheme.sizes) { if (inBar) composerAction else composerField })
                    .onFocusChanged { state ->
                        if (state.isFocused != focus.isFocused) {
                            focus.isFocused = state.isFocused
                            onFocusChanged(state.isFocused)
                        }
                    }.onPreviewKeyEvent { event ->
                        onKeyEvent(event) || fieldKey(event, text, onSend, onLink, sendKeys) ||
                            tabKey(event, focusManager)
                    }.fieldMenus(menus, { textLayout.lineCount }, hasSelection, history),
            textStyle = textStyle,
            inputTransformation = text.inputTransformation,
            outputTransformation = outputTransformation,
            keyboardOptions = sendKeys.keyboardOptions(showKeyboardOnFocus),
            onKeyboardAction = sendKeys.keyboardAction(onSend),
            lineLimits = lineLimits,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.cursorColor),
            scrollState = scrollState,
            onTextLayout = { getResult -> textLayout.update(getResult(), customEmoji) },
            decorator =
                fieldDecorator(
                    text = text,
                    lineLimits = lineLimits,
                    scrollInBar = scrollState.takeIf { inBar },
                    outputTransformation = outputTransformation,
                    interactionSource = interactionSource,
                    colors = colors,
                    placeholder = placeholder,
                    hint = hint?.let { InlineHintText(it, textLayout) },
                    customEmoji = customEmoji,
                ),
        )
    }
}

/** The field's lines before it scrolls: fewer in the bar ([inBar]) at large fonts, so messages stay in view. */
@Composable
private fun fieldLineLimits(inBar: Boolean): TextFieldLineLimits =
    if (inBar && LocalDensity.current.fontScale >= LARGE_FONT_SCALE) LARGE_FONT_LIMITS else LINE_LIMITS

/**
 * The custom emoji of the field's text (a draft's, a message being edited), drawn over their fallback emoji from the
 * field's layout as bubbles draw theirs ([customEmoji]), with the text's entities and the field's scroll; null where
 * the screen draws no custom emoji ([LocalCustomEmoji]).
 */
@Composable
private fun rememberFieldCustomEmoji(
    text: ComposerText,
    scrollState: ScrollState,
): FieldCustomEmoji? {
    val renderer = LocalCustomEmoji.current ?: return null
    val color = MaterialTheme.colorScheme.onSurface
    return remember(renderer, text, scrollState, color) {
        FieldCustomEmoji(
            renderer = renderer,
            layout = TextBlocksLayout(),
            tint = { color },
            field = CustomEmojiField(entities = { text.content.entities }, scrollOffset = { scrollState.value }),
        )
    }
}

/** What the field's [customEmoji] modifier draws with. */
internal class FieldCustomEmoji(
    val renderer: CustomEmojiRenderer,
    val layout: TextBlocksLayout,
    val tint: ColorProducer,
    val field: CustomEmojiField,
)

/** The text field's latest text layout, for what is drawn after its text ([InlineHint]). */
@Stable
internal class TextLayoutHolder {
    var result by mutableStateOf<TextLayoutResult?>(null)

    /** The field's lines in its last layout; 0 before the first. */
    val lineCount: Int get() = result?.lineCount ?: 0

    /** Keeps the field's new layout [result], for [customEmoji] too. */
    fun update(
        result: TextLayoutResult?,
        customEmoji: FieldCustomEmoji?,
    ) {
        this.result = result
        if (result != null) customEmoji?.layout?.onTextLayout(result)
    }
}

/** Material's tonal text field colors on `surfaceContainerHighest`, focused or not. */
@Composable
private fun pillColors(): TextFieldColors {
    val container = MaterialTheme.colorScheme.surfaceContainerHighest
    return TextFieldDefaults.tonalColors().copy(focusedContainerColor = container, unfocusedContainerColor = container)
}

/** Whether the text field had the focus when it last reported it; read in callbacks only, so not snapshot state. */
private class FocusReport(
    var isFocused: Boolean = false,
)

/**
 * Enter pressed on a hardware keyboard, without Alt or Meta. The on-screen keyboard sends its Enter as a key event too,
 * flagged as its own, which its action ([LocalSendKeys]) handles instead.
 */
private fun KeyEvent.isHardwareEnter(): Boolean =
    type == KeyEventType.KeyDown &&
        (key == Key.Enter || key == Key.NumPadEnter) &&
        !isAltPressed &&
        !isMetaPressed &&
        nativeKeyEvent.flags and FLAG_SOFT_KEYBOARD == 0

/**
 * What the field does with [event] itself; true if handled. Enter sends ([onSend]) where [SendKeys.hardwareKeyboard],
 * and Ctrl+Enter starts a new line, which the field would not; else Ctrl+Enter sends. Enter and Shift+Enter left to the
 * field start a new line. Ctrl shortcuts format [text].
 */
private fun fieldKey(
    event: KeyEvent,
    text: ComposerText,
    onSend: () -> Unit,
    onLink: (TextRange) -> Unit,
    sendKeys: SendKeys,
): Boolean {
    if (!event.isHardwareEnter()) return formattingShortcut(event, text, onLink)
    val enterSends = sendKeys.hardwareKeyboard
    val ctrl = event.isCtrlPressed && !event.isShiftPressed
    val plain = !event.isCtrlPressed && !event.isShiftPressed
    return when {
        if (enterSends) plain else ctrl -> true.also { onSend() }
        enterSends && ctrl -> true.also { text.insert("\n") }
        else -> false
    }
}

/** The on-screen keyboard's options: sentences, and a "Send" action key where [SendKeys.onScreenKeyboard]. */
private fun SendKeys.keyboardOptions(showOnFocus: Boolean) =
    KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        imeAction = if (onScreenKeyboard) ImeAction.Send else ImeAction.Default,
        showKeyboardOnFocus = showOnFocus,
    )

/** What the on-screen keyboard's action key does: sends where [SendKeys.onScreenKeyboard], else the field's default. */
private fun SendKeys.keyboardAction(onSend: () -> Unit): KeyboardActionHandler? =
    if (onScreenKeyboard) KeyboardActionHandler { onSend() } else null

/**
 * Tab and Shift+Tab move the focus on to the next or previous control, as they do from Android's text fields, rather
 * than typing a tab: a message has no use for one, and the keyboard would be stuck in the field
 * (`docs/DESIGN_SYSTEM.md` §9 "Keyboard & mouse"). True if handled.
 */
private fun tabKey(
    event: KeyEvent,
    focusManager: FocusManager,
): Boolean {
    val withModifier = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
    if (event.key != Key.Tab || withModifier) return false
    if (event.type == KeyEventType.KeyDown) {
        focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
    }
    return true
}

/** The lines the text field grows to before it scrolls, and in the bar from [LARGE_FONT_SCALE] on. */
private const val MAX_LINES = 6
private const val MAX_LINES_LARGE_FONT = 4
private const val LARGE_FONT_SCALE = 2f

private val LINE_LIMITS = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES)
private val LARGE_FONT_LIMITS = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES_LARGE_FONT)

/** The composer's field, for `benchmark/`'s journeys (`MainActivity` shows test tags as resource ids). */
internal const val COMPOSER_FIELD_TEST_TAG = "composer_field"
