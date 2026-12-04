package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Opens Android System WebView's app page, to update it, from the snackbar a bot's Mini App shows while WebView is too
 * old to run it (`docs/adr/0044-mini-apps.md` point 5, `feature:chat`, `feature:profile` and the app's links): Google
 * Play's page in the `gms` flavor, the system's app details otherwise; the app provides this. Null in previews and
 * tests, where the snackbar has no "Update".
 */
val LocalWebViewUpdateLauncher = staticCompositionLocalOf<(() -> Unit)?> { null }
