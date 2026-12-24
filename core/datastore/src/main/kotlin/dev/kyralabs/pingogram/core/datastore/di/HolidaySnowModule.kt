package dev.kyralabs.pingogram.core.datastore.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.datastore.DataStoreHolidaySnowRepository
import dev.kyralabs.pingogram.core.domain.repository.HolidaySnowRepository

/** The day the holidays' snow last fell in the Chats header, in the app's settings file of [DataStoreModule]. */
@Module
@InstallIn(SingletonComponent::class)
interface HolidaySnowModule {
    @Binds
    fun holidaySnowRepository(repository: DataStoreHolidaySnowRepository): HolidaySnowRepository
}
