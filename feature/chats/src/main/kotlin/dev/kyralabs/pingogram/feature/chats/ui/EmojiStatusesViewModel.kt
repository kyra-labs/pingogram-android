package dev.kyralabs.pingogram.feature.chats.ui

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
 * The custom emoji of the emoji statuses the chat list's rows show after a user's name: [show] loads those not loaded,
 * in one batch, through [CustomEmojiRepository], whose [customEmoji] the route hands to its custom emoji renderer.
 * Apart from [ChatListViewModel], so a status loading redraws the statuses alone.
 */
@HiltViewModel
class EmojiStatusesViewModel
    @Inject
    constructor(
        private val repository: CustomEmojiRepository,
    ) : ViewModel() {
        val customEmoji: StateFlow<ImmutableMap<Long, CustomEmoji>> get() = repository.customEmoji

        /** Loads the custom emoji [ids] not loaded yet; 0 is no status. */
        fun show(ids: Collection<Long>) {
            val missing = ids.filter { it != 0L && it !in repository.customEmoji.value }.distinct()
            if (missing.isNotEmpty()) viewModelScope.launch { repository.load(missing) }
        }
    }
