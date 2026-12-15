package dev.kyralabs.pingogram.core.ui.memory

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration

/**
 * Runs [trim] on the main thread whenever Android trims the app's memory at [ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN]
 * or above: once its screens are out of sight, and again when memory runs short after that (the running levels are
 * deprecated since Android 14 and no longer sent; `docs/PERFORMANCE.md` §3). A cache made on demand registers itself as
 * it is made, so the app never makes one only to trim it. [trim] stays registered for the process, as the caches do.
 */
fun Context.trimWhenUiHidden(trim: () -> Unit) {
    applicationContext.registerComponentCallbacks(UiHiddenTrim(trim))
}

private class UiHiddenTrim(
    private val trim: () -> Unit,
) : ComponentCallbacks2 {
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) trim()
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Android sends onTrimMemory instead; this one is no longer called on its own.")
    override fun onLowMemory() = Unit
}
