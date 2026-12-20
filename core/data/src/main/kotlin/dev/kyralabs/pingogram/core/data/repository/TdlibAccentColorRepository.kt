package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.domain.model.AccentColorOption
import dev.kyralabs.pingogram.core.domain.model.ProfileAccentColor
import dev.kyralabs.pingogram.core.domain.repository.AccentColorRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import kotlin.reflect.KClass

/**
 * [AccentColorRepository] on TDLib: a [TdlibUpdateCache] of `updateAccentColors` and `updateProfileAccentColors`, which
 * TDLib sends once per start and again when Telegram changes its colors; each available name color keeps the built-in
 * color it is drawn like, each profile color the first color of its palettes.
 */
@AccountScoped
class TdlibAccentColorRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        @ApplicationScope scope: CoroutineScope,
    ) : AccentColorRepository,
        TdlibUpdateCache {
        private val store = UpdateStore(client, scope, ACCENT_UPDATES, BUILT_IN, ::reduce)

        private val profileStore =
            UpdateStore<ImmutableList<ProfileAccentColor>>(
                client,
                scope,
                PROFILE_UPDATES,
                persistentListOf(),
                ::reduceProfile,
            )

        override val options: StateFlow<List<AccentColorOption>> = store.state

        override val profileColors: StateFlow<ImmutableList<ProfileAccentColor>> = profileStore.state

        override suspend fun setAccentColor(id: Int): Outcome<Unit> = client.request(TdApi.SetAccentColor(id, 0)).map {}
    }

/** The seven built-in colors, each drawn as itself. */
private val BUILT_IN = (0 until AccentColorOption.BUILT_IN_ACCENT_COLORS).map { AccentColorOption(it, it) }

/** The colors [update] makes available, in its order; the same list for other updates. */
private fun reduce(
    options: List<AccentColorOption>,
    update: TdApi.Update,
): List<AccentColorOption> {
    if (update !is TdApi.UpdateAccentColors) return options
    val builtInOf = update.colors.associate { it.id to it.builtInAccentColorId }
    return update.availableAccentColorIds.map { id -> AccentColorOption(id, builtInOf[id] ?: id) }
}

/** The profile colors [update] announces, in its order; the same list for other updates. */
private fun reduceProfile(
    colors: ImmutableList<ProfileAccentColor>,
    update: TdApi.Update,
): ImmutableList<ProfileAccentColor> {
    if (update !is TdApi.UpdateProfileAccentColors) return colors
    return update.colors
        .map { color ->
            ProfileAccentColor(
                id = color.id,
                lightPaletteColor = color.lightThemeColors.firstPaletteColor(),
                darkPaletteColor = color.darkThemeColors.firstPaletteColor(),
            )
        }.toImmutableList()
}

private fun TdApi.ProfileAccentColors?.firstPaletteColor(): Int? = this?.paletteColors?.firstOrNull()

/** The updates its stores' reducers handle. */
private val ACCENT_UPDATES: Set<KClass<out TdApi.Update>> = setOf(TdApi.UpdateAccentColors::class)
private val PROFILE_UPDATES: Set<KClass<out TdApi.Update>> = setOf(TdApi.UpdateProfileAccentColors::class)
