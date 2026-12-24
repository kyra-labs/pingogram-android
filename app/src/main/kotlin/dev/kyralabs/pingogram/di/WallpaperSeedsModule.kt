package dev.kyralabs.pingogram.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.domain.repository.FillSeeds
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.domain.repository.WallpaperRepository
import dev.kyralabs.pingogram.core.domain.repository.WallpaperSeedRepository
import dev.kyralabs.pingogram.core.ui.theme.WallpaperFillSeeds
import dev.kyralabs.pingogram.core.ui.wallpaper.ChatWallpapers
import javax.inject.Provider

/**
 * What wallpapers' colors need across the layers: a fill's seed for the data layer, from `core:ui`'s port of Material
 * Color Utilities, and the chats' wallpapers for the screens.
 */
@Module
@InstallIn(SingletonComponent::class)
object WallpaperSeedsModule {
    @Provides
    fun fillSeeds(): FillSeeds = WallpaperFillSeeds

    /**
     * The repositories through their providers: they are the shown account's, so asking for them as the activity is
     * injected would wait for the account registry's file on a cold start.
     */
    @Provides
    fun chatWallpapers(
        wallpapers: Provider<WallpaperRepository>,
        seeds: WallpaperSeedRepository,
        users: Provider<UserRepository>,
    ): ChatWallpapers = ChatWallpapers(wallpapers::get, seeds) { users.get().myUserId }
}
