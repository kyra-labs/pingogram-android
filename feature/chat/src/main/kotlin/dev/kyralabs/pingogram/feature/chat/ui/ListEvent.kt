package dev.kyralabs.pingogram.feature.chat.ui

/** Where the message list is, reported by the screen for the messages the conversation keeps loaded ([ChatWindow]). */
sealed interface ListEvent : ChatEvent

internal fun ListEvent.dispatch(window: ChatWindow) =
    when (this) {
        is ChatEvent.NearOldestChanged -> window.onNearOldestChanged(isNearOldest, loadId)
        is ChatEvent.NearNewestChanged -> window.onNearNewestChanged(isNearNewest, loadId)
        is ChatEvent.Rested -> if (window.state.value.preview != Preview.Untouched) window.place.rested(place) else Unit
        ChatEvent.ListTouched -> window.preview.onTouched()
    }
