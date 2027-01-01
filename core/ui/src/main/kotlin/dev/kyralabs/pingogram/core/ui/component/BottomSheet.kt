package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import dev.kyralabs.pingogram.core.ui.haptics.WindowHaptics

/**
 * Material's [ModalBottomSheet], which never rises behind the status bar: every sheet of the app goes through it.
 *
 * material3 1.5 lays a modal sheet out in an edge-to-edge window of its own and pads only its content by the status
 * bar, so a tall sheet's surface reached the top of the screen, the status bar's icons over it. Here the sheet lays
 * out below the status bar (and a display cutout at the top), so expanded it stops there, as it did before.
 *
 * Material also makes the sheet taller by any keyboard on the screen, so one opened over the message field's keyboard
 * rose above it and fell back as it closed. Here only the sheet's own keyboard counts ([SheetKeyboard]).
 *
 * Compose's own vibrations in it go through the app's player ([WindowHaptics]).
 *
 * Everything else is Material's, unchanged.
 *
 * The status bar is the screen's ([LocalScreenTopInset]), not that of the window the sheet is called from: a dialog
 * destination's window is only as tall as its content, which is the sheet's own window, so it lies in the middle of
 * the screen with no inset at all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PingogramBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(SheetValue.Hidden),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) = PingogramBottomSheet(
    onDismissRequest = onDismissRequest,
    topInset = screenTopInset(),
    modifier = modifier,
    sheetState = sheetState,
    properties = properties,
    content = content,
)

/**
 * Where the top edge of the [PingogramBottomSheet] of [sheetState] is in the window, for what moves with the sheet;
 * null before it was first laid out. Read it in the draw phase: it changes in every frame the sheet moves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSheetTop(sheetState: SheetState): () -> Float? {
    val inset = screenTopInset()
    val density = LocalDensity.current
    return remember(sheetState, inset, density) {
        { if (sheetState.hasExpandedState) inset.getTop(density) + sheetState.requireOffset() else null }
    }
}

@Composable
private fun screenTopInset(): WindowInsets =
    LocalScreenTopInset.current ?: WindowInsets.safeDrawing.only(WindowInsetsSides.Top)

/** [PingogramBottomSheet] kept below [topInset]: the status bar in the app, a fixed inset in tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PingogramBottomSheet(
    onDismissRequest: () -> Unit,
    topInset: WindowInsets,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(SheetValue.Hidden),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val keyboard = remember { SheetKeyboard() }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        // Outside Material's own modifiers: its anchors count from below the inset, so expanded the sheet stops there
        // and hidden it is still off screen; the content's top inset is consumed here.
        modifier = Modifier.windowInsetsPadding(topInset).then(modifier),
        sheetState = sheetState,
        contentWindowInsets = { keyboard.contentInsets() },
        properties = properties,
    ) {
        WindowHaptics { InterceptPlatformTextInput(keyboard) { content() } }
    }
}

/**
 * Whose keyboard is on the screen: the sheet's from the first time one of its text fields takes input, until then that
 * of the screen below, which closes behind the sheet. It stays the sheet's when the field is done, so the sheet comes
 * down with its keyboard.
 */
private class SheetKeyboard : PlatformTextInputInterceptor {
    private var isOwn by mutableStateOf(false)

    override suspend fun interceptStartInputMethod(
        request: PlatformTextInputMethodRequest,
        nextHandler: PlatformTextInputSession,
    ): Nothing {
        isOwn = true
        nextHandler.startInputMethod(request)
    }

    /** Material's insets of the sheet's content, without a keyboard that isn't the sheet's. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun contentInsets(): WindowInsets =
        if (isOwn) {
            BottomSheetDefaults.modalWindowInsets
        } else {
            WindowInsets.systemBars
                .union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Top + WindowInsetsSides.Bottom)
        }
}

/**
 * The top of the screen that sheets stay below: the status bar and a display cutout of the activity's window, which
 * covers the screen. `PingogramTheme` provides it where it is first applied, in the activity's composition, and
 * windows composed from there (dialogs, sheets) inherit it. Null outside the theme.
 */
val LocalScreenTopInset: ProvidableCompositionLocal<WindowInsets?> = staticCompositionLocalOf { null }
