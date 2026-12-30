package dev.kyralabs.pingogram.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.BuildConfig
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.notifications.WorkManagerAppUpdateDownloads
import dev.kyralabs.pingogram.core.ui.file.ExternalFileResult
import dev.kyralabs.pingogram.core.ui.file.viewUpdateFile
import dev.kyralabs.pingogram.feature.calls.Calls
import dev.kyralabs.pingogram.update.AppUpdateReceiver
import dev.kyralabs.pingogram.update.NoAppUpdateInstaller
import dev.kyralabs.pingogram.update.NoAppUpdates
import kotlinx.coroutines.CoroutineScope
import javax.inject.Provider
import javax.inject.Singleton

/**
 * The in-app updater (`docs/adr/0056-in-app-updater.md`), real only in a build that updates itself. The real classes
 * are created here behind the constant [BuildConfig.SELF_UPDATE] and bound nowhere else, so that R8 leaves them out of
 * the others. What they need comes from providers, as the main activity asks for the updater while it starts: the
 * others create none of it.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppUpdateModule {
    @Provides
    @Singleton
    fun appUpdateRepository(
        parts: Provider<AppUpdateParts>,
        checks: Provider<AppUpdateCheckParts>,
        downloads: Provider<AppUpdateDownloads>,
    ): AppUpdateRepository =
        if (BuildConfig.SELF_UPDATE) {
            checks.get().repository(parts.get().updater()) { downloads.get().keepOnly(it) }
        } else {
            NoAppUpdates
        }

    @Provides
    @Singleton
    fun appUpdateDownloader(parts: Provider<AppUpdateParts>): AppUpdateDownloader =
        if (BuildConfig.SELF_UPDATE) parts.get().updater().downloader() else NoAppUpdates

    @Provides
    @Singleton
    fun appUpdateDownloads(
        parts: Provider<AppUpdateParts>,
        downloader: AppUpdateDownloader,
    ): AppUpdateDownloads =
        if (BuildConfig.SELF_UPDATE) {
            with(parts.get()) { WorkManagerAppUpdateDownloads(context, downloader, network.get()) }
        } else {
            NoAppUpdates
        }

    @Provides
    @Singleton
    fun appUpdateInstaller(
        parts: Provider<AppUpdateParts>,
        calls: Provider<Calls>,
        @ApplicationScope scope: CoroutineScope,
    ): AppUpdateInstaller =
        if (BuildConfig.SELF_UPDATE) {
            with(parts.get()) {
                updater().installer(AppUpdateReceiver.statusIntent(context), scope, calls.get().isInCall) { apk ->
                    context.viewUpdateFile(apk.path) == ExternalFileResult.Started
                }
            }
        } else {
            NoAppUpdateInstaller
        }
}
