package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.ui.ChatListScreen
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chats.ui.focus.ChatListFocus
import dev.kyralabs.pingogram.feature.chats.ui.focus.FocusPill
import dev.kyralabs.pingogram.feature.chats.ui.focus.LocalChatListFocus
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlin.coroutines.EmptyCoroutineContext

/** The Chats tab with the holidays' snow, as its route sets it up; the test controls all that the snow heeds. */
internal class HolidaySnowScaffold : LifecycleOwner {
    override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }

    val snow = HolidaySnow(background = EmptyCoroutineContext)
    val rules = mutableStateOf(HolidaySnowUiState(isAllowed = true))

    /** How often the snow said it started. */
    var starts = 0

    var state by mutableStateOf(ChatListPreviewData.contentWithFolders)
    var summary by mutableStateOf(ChatListPreviewData.summary)
    var focusPill by mutableStateOf<FocusPill?>(null)
    var isPaused by mutableStateOf(false)
    val searchOpen = mutableStateOf(false)
    var searches = 0

    /** Follows the rules, as the route does once the list shows chats. */
    fun follow() =
        snow.follow(rules) {
            starts++
            rules.value = rules.value.copy(untilNextOpening = true)
        }

    @Composable
    fun Content(variant: ScreenshotVariant = ScreenshotVariant.Light) {
        val actions = remember { ChatListHeaderActions(GlobalSearchState(), searchOpen, { searches++ }, {}) }
        val focus = remember { ChatListFocus(pill = { focusPill }, onOpen = {}) }
        ScreenshotTheme(variant) {
            CompositionLocalProvider(
                LocalHolidaySnow provides snow,
                LocalAnimationsPaused provides { isPaused },
                LocalLifecycleOwner provides this,
                LocalChatListFocus provides focus,
            ) {
                ChatListScreen(
                    state = state,
                    onEvent = {},
                    summary = { summary },
                    headerActions = actions,
                )
            }
        }
    }
}
