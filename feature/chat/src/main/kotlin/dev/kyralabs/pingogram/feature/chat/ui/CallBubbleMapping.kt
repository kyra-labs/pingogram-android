package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.CallDiscardReason
import dev.kyralabs.pingogram.core.domain.model.CallOutcome
import dev.kyralabs.pingogram.core.domain.model.ServiceAction
import dev.kyralabs.pingogram.core.ui.text.clockText

/** A call's bubble, from the user's side: the caller is the call message's sender. */
internal fun ItemInputs.serviceCall(call: ServiceAction.Call): ChatItem.ServiceCall {
    val outcome = call.outcome(message.isOutgoing)
    return ChatItem.ServiceCall(
        isOutgoing = message.isOutgoing,
        isVideo = call.isVideo,
        outcome = outcome,
        duration = clockText(call.duration.toLong()).takeIf { outcome == CallOutcome.Answered },
        time = timeFormatter.time(message.date),
    )
}

/** How [this] call went, as the call history words it: unanswered is cancelled when the user made it, else missed. */
internal fun ServiceAction.Call.outcome(isOutgoing: Boolean): CallOutcome =
    when {
        discardReason == CallDiscardReason.Declined -> {
            CallOutcome.Declined
        }

        discardReason == CallDiscardReason.Missed || duration <= 0 -> {
            if (isOutgoing) CallOutcome.Cancelled else CallOutcome.Missed
        }

        else -> {
            CallOutcome.Answered
        }
    }
