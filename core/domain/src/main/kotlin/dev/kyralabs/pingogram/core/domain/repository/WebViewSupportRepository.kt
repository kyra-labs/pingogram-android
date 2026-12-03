package dev.kyralabs.pingogram.core.domain.repository

/**
 * Whether the device's Android System WebView can run Mini Apps (`docs/adr/0044-mini-apps.md` point 5): the bridge
 * needs a web message listener and document-start scripts, which an outdated WebView lacks. Each entry point asks
 * before it opens a Mini App; without them, it opens none and a snackbar asks to update WebView.
 */
interface WebViewSupportRepository {
    /**
     * Whether WebView has both features. Loads WebView the first time, off the main thread, so it is asked when the
     * user opens a Mini App, never as the app starts (point 7). False where the device has no WebView.
     */
    suspend fun runsMiniApps(): Boolean
}
