package dev.kyralabs.pingogram.core.datastore.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.datastore.DataStoreMessageMenuSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository

/** Where a message's actions open, in the settings file. */
@Module
@InstallIn(SingletonComponent::class)
interface MessageMenuSettingsModule {
    @Binds
    fun messageMenuSettingsRepository(repository: DataStoreMessageMenuSettingsRepository): MessageMenuSettingsRepository
}
