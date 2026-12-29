package dev.kyralabs.pingogram.core.notifications

import android.content.Context
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads

/**
 * Android has replaced the app, whoever installed it (`docs/adr/0056-in-app-updater.md`): "ready to install" is no
 * longer true, and the downloaded file goes. Only if Pingogram installed this version itself does it say that it is
 * updated. Android names the installer anew with each installation: nobody for adb, and its own installer for a file
 * opened by hand.
 */
suspend fun finishUpdate(
    context: Context,
    appInfo: AppInfo,
    downloads: AppUpdateDownloads,
) {
    val notification = AppUpdatedNotification(context)
    notification.clearDownloaded()
    if (appInfo.installer == context.packageName) notification.show(appInfo.versionName)
    downloads.keepOnly(null)
}
