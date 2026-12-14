package dev.kyralabs.pingogram.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.BuildConfig
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import dev.kyralabs.pingogram.core.domain.repository.StickerSettingsRepository
import dev.kyralabs.pingogram.core.ui.memory.trimWhenUiHidden
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LottieStickerDecoder
import dev.kyralabs.pingogram.core.ui.sticker.StickerFileDecoder
import dev.kyralabs.pingogram.core.ui.sticker.VideoStickerDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Singleton

/**
 * The player of animated stickers (`core:ui` [AnimatedStickers], `docs/adr/0008-lottie-for-animated-stickers.md`),
 * which `MainActivity` hands to the composition. It plays the active account's files, and forgets its animations
 * whenever that changes or a TDLib closes, as the image loader does: file ids belong to one TDLib instance. Power
 * saving holds them at their first frame (`PowerSaving.stillStickers`), and video stickers also while it turns
 * autoplay off (`PowerSaving.noAutoplay`), as they are videos too. With "Loop animated stickers" off each plays once
 * (`StickerSettings.loop`). Once the app's screens are out of sight, it keeps a quarter of its caches
 * ([trimWhenUiHidden]).
 */
@Module
@InstallIn(SingletonComponent::class)
object AnimatedStickersModule {
    @Provides
    @Singleton
    fun animatedStickers(
        @ApplicationContext context: Context,
        graphs: AccountGraphs,
        powerSaving: PowerSavingPolicy,
        stickerSettings: StickerSettingsRepository,
        @ApplicationScope scope: CoroutineScope,
    ): AnimatedStickers =
        AnimatedStickers(
            files = ActiveAccountFiles(graphs),
            decoder = StickerFileDecoder(animated = LottieStickerDecoder(), video = VideoStickerDecoder()),
            still =
                powerSaving.inEffect
                    .map { it.stillStickers }
                    .stateIn(scope, SharingStarted.Eagerly, initialValue = false),
            loop =
                stickerSettings.settings
                    .map { it.loop }
                    .stateIn(scope, SharingStarted.Eagerly, initialValue = true),
            videoStill =
                powerSaving.inEffect
                    .map { it.stillStickers || it.noAutoplay }
                    .stateIn(scope, SharingStarted.Eagerly, initialValue = false),
            videoPlayable = { VideoStickerDecoder.playsHere },
            logProblems = BuildConfig.DEBUG,
            onUiHidden = context::trimWhenUiHidden,
        ).also { stickers ->
            scope.launch { graphs.staleAccountFiles().collect { stickers.clear() } }
        }
}
