package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Opens the Downloads page (`:feature:chats`, `REQUIREMENTS.md` "Downloads") from Settings → Data and storage, which
 * cannot depend on it, from one pane or beside Settings home alike. Data and storage shows its row only where the app
 * provides one. Null in previews and tests.
 */
val LocalDownloadsLauncher = staticCompositionLocalOf<(() -> Unit)?> { null }
