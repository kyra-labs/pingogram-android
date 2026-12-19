package dev.kyralabs.pingogram.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.domain.repository.CustomEmojiRepository
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The custom emoji of emoji statuses, the profile's and those of a group's members' rows: [show] loads them through
 * [CustomEmojiRepository], whose [customEmoji] the route hands to its custom emoji renderer. Apart from the pages' own
 * view models, so a status changing or loading recomposes the statuses alone.
 */
@HiltViewModel
class EmojiStatusViewModel
    @Inject
    constructor(
        private val repository: CustomEmojiRepository,
    ) : ViewModel() {
        val customEmoji: StateFlow<ImmutableMap<Long, CustomEmoji>> get() = repository.customEmoji

        /** Loads the custom emoji [ids] not loaded yet, in one batch; 0 is no status. */
        fun show(ids: Collection<Long>) {
            val missing = ids.filter { it != 0L && it !in repository.customEmoji.value }.distinct()
            if (missing.isNotEmpty()) viewModelScope.launch { repository.load(missing) }
        }
    }
