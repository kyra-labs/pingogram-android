package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.compositionLocalOf

/**
 * Opens the Update page (`docs/adr/0056-in-app-updater.md`, `:feature:settings`) from a screen of another feature,
 * which cannot depend on it. Null where Pingogram doesn't update itself, and in previews and tests: a screen then opens
 * GitHub's release page, or leaves its button out. Not static: the app learns a moment after its start whether it does.
 */
val LocalUpdateLauncher = compositionLocalOf<(() -> Unit)?> { null }
