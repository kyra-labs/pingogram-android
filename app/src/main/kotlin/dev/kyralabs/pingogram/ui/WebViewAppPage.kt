package dev.kyralabs.pingogram.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.WebView

/**
 * Opens the app page of the WebView this device uses (Android System WebView, or Chrome where it provides WebView), to
 * update it when it is too old for Mini Apps (`docs/adr/0044-mini-apps.md` point 5): the store's page where the flavor
 * has one (`webViewStorePage`, Google Play in `gms`), else, or where no store opens it, the system's app details.
 */
internal fun Context.openWebViewAppPage() {
    val packageName = WebView.getCurrentWebViewPackage()?.packageName ?: ANDROID_SYSTEM_WEBVIEW
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    listOfNotNull(webViewStorePage.intent(packageName), details).firstOrNull { intent ->
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

/** A store's page of an app, by its package name; null where the flavor has no store. */
internal fun interface StorePage {
    fun intent(packageName: String): Intent?
}

private const val ANDROID_SYSTEM_WEBVIEW = "com.google.android.webview"
