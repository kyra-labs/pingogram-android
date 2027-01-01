package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Opens the settings page of voice message transcription, which downloads speech languages, from a voice message while
 * none is ready (`feature:chat`, which cannot depend on `feature:settings`); the app provides this. Null in previews
 * and tests, where the link does nothing.
 */
val LocalTranscriptionSettingsLauncher = staticCompositionLocalOf<(() -> Unit)?> { null }
