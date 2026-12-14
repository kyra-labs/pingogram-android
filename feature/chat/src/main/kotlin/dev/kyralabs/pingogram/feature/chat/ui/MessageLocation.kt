package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.MessageContent

/**
 * What opens this message's location or venue in a maps app, with the venue's title as the pin's name; null for other
 * messages. Shared by the conversation and the pinned messages page.
 */
internal fun MessageContent.openLocation(): ChatEffect.OpenLocation? =
    when (this) {
        is MessageContent.Location -> {
            ChatEffect.OpenLocation(location.latitude, location.longitude, label = null)
        }

        is MessageContent.Venue -> {
            ChatEffect.OpenLocation(venue.location.latitude, venue.location.longitude, venue.title.ifBlank { null })
        }

        else -> {
            null
        }
    }
