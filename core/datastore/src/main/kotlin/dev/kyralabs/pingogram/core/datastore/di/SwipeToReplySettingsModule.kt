package dev.kyralabs.pingogram.core.datastore.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.datastore.DataStoreSwipeToReplySettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository

/** Which way a message is swiped to reply, in the settings file. */
@Module
@InstallIn(SingletonComponent::class)
interface SwipeToReplySettingsModule {
    @Binds
    fun swipeToReplySettingsRepository(
        repository: DataStoreSwipeToReplySettingsRepository,
    ): SwipeToReplySettingsRepository
}
