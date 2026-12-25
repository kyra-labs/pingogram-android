package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * What the attach [menu] does with the screen around it (`docs/DESIGN_SYSTEM.md` §6 "Attach menu"): it closes once the
 * [composer] does not offer it any more, or is not there to ([enabled] false: selection mode, search, a recording);
 * back closes it, previewed with the gesture; the keyboard makes room for it ([MenuKeyboard]); and with a screen reader
 * or a keyboard the focus goes to its first option ([MenuFocus]).
 */
@Composable
internal fun AttachMenuEffects(
    menu: AttachMenuState,
    composer: ComposerUiState,
    enabled: Boolean,
) {
    if (menu.isOpen && !(enabled && composer.mayOfferMenu)) {
        LaunchedEffect(menu) { menu.close() }
    }
    MenuKeyboard(menu)
    MenuFocus(menu)
    val reducedMotion = isReducedMotion()
    PredictiveBackHandler(enabled = menu.isOpen && composer is ComposerUiState.Available) { events ->
        try {
            events.collect { event -> if (!reducedMotion) menu.previewBack(event.progress) }
            menu.close()
        } catch (cancelled: CancellationException) {
            menu.restore()
            throw cancelled
        }
    }
}

/** Whether this composer has the attach button; one not known yet may, so a menu open before a restart waits for it. */
private val ComposerUiState.mayOfferMenu: Boolean
    get() =
        this == ComposerUiState.Hidden ||
            (this is ComposerUiState.Available && attachOptions.isNotEmpty() && bar !is ComposerBar.Edit)

/**
 * Where the keyboard leaves the [menu] too little room ([AttachMenuState.isCut]: landscape, split screen, large font
 * scales), it goes down as the menu opens over it. One that comes up while the menu is open, as the user goes on
 * typing, stays, and the menu closes instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MenuKeyboard(menu: AttachMenuState) {
    val keyboard by rememberUpdatedState(LocalSoftwareKeyboardController.current)
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    LaunchedEffect(menu, target, density) {
        var openedOverKeyboard = true
        snapshotFlow { Triple(menu.isOpen, menu.isCut, target.getBottom(density) > 0) }
            .collect { (isOpen, isCut, isKeyboardUp) ->
                when {
                    !isOpen -> openedOverKeyboard = true
                    !isKeyboardUp -> openedOverKeyboard = false
                    isCut && openedOverKeyboard -> keyboard?.hide()
                    isCut -> menu.close()
                }
            }
    }
}

/**
 * The focus as the [menu] opens for a screen reader or a hardware keyboard: once the menu has grown in, its first
 * option gets it; [AttachMenuState.close] gives it back to the attach button. A touch leaves it in the field.
 */
@Composable
private fun MenuFocus(menu: AttachMenuState) {
    val context = LocalContext.current
    val inputModes = LocalInputModeManager.current
    if (menu.isOpen) {
        LaunchedEffect(menu) {
            menu.takesFocus = context.hasScreenReader() || inputModes.inputMode == InputMode.Keyboard
            if (!menu.takesFocus) return@LaunchedEffect
            snapshotFlow { menu.shown }.first { it >= 1f }
            menu.optionFocus.requestFocus()
        }
    }
}

internal fun Context.hasScreenReader(): Boolean =
    getSystemService(AccessibilityManager::class.java)?.run { isEnabled && isTouchExplorationEnabled } == true

/**
 * On the messages: while the attach [menu] is open, a tap closes it and does nothing else, and a scroll closes it and
 * scrolls. It closes as the finger lifts or scrolls, not as it touches: a back gesture from the window's edge starts
 * with a touch too, and must find the menu open to close it rather than the chat.
 */
internal fun Modifier.closesAttachMenu(menu: AttachMenuState): Modifier =
    pointerInput(menu) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (menu.isOpen && tapsOrScrolls(event)) menu.close()
            }
        }
    }

/** Whether [event] scrolls with a wheel, or starts a touch that lifts or scrolls. */
private suspend fun AwaitPointerEventScope.tapsOrScrolls(event: PointerEvent): Boolean {
    val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
    // The messages take no tap or long press of a consumed touch; the list still scrolls with it.
    down?.consume()
    return if (down == null) event.type == PointerEventType.Scroll else liftsOrScrolls(down)
}

/** Whether the touch that started [down] lifts or scrolls; false once the system takes it for a gesture of its own. */
private suspend fun AwaitPointerEventScope.liftsOrScrolls(down: PointerInputChange): Boolean {
    var result: Boolean? = null
    while (result == null) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
        val moved = change?.let { abs(it.position.y - down.position.y) } ?: 0f
        result =
            when {
                change == null -> false
                change.changedToUp() || moved > viewConfiguration.touchSlop -> true
                !change.pressed -> false
                else -> null
            }
    }
    return result
}
