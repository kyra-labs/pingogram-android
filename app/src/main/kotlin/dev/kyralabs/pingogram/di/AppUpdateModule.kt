package dev.kyralabs.pingogram.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.update.NoAppUpdateInstaller
import dev.kyralabs.pingogram.update.NoAppUpdates

/** The in-app updater (`docs/adr/0056-in-app-updater.md`). */
@Module
@InstallIn(SingletonComponent::class)
object AppUpdateModule {
    @Provides
    fun appUpdateRepository(): AppUpdateRepository = NoAppUpdates

    @Provides
    fun appUpdateDownloader(): AppUpdateDownloader = NoAppUpdates

    @Provides
    fun appUpdateDownloads(): AppUpdateDownloads = NoAppUpdates

    @Provides
    fun appUpdateInstaller(): AppUpdateInstaller = NoAppUpdateInstaller
}
