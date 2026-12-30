package dev.kyralabs.pingogram.core.domain.model

/** What is on the phone of an update's file: how many [bytes], and whether it is whole, checked and [isReady]. */
data class StoredAppUpdate(
    val bytes: Long,
    val isReady: Boolean,
)
