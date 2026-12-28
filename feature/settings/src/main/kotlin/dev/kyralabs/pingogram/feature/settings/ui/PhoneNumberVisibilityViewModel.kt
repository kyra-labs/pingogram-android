package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.repository.PhoneNumberVisibilityRepository
import dev.kyralabs.pingogram.feature.settings.R
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Privacy and security's "Hide phone numbers" (`docs/audit/feature-gaps-octogram.md`, P2), off by default
 * ([PhoneNumberVisibilityRepository]): null until read, then the setting; a change that cannot be saved is an error.
 */
@HiltViewModel
class PhoneNumberVisibilityViewModel
    @Inject
    constructor(
        private val repository: PhoneNumberVisibilityRepository,
    ) : ViewModel() {
        val hidden: StateFlow<Boolean?> =
            repository.hidden.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        private val errorChannel = Channel<DomainError>(Channel.BUFFERED)
        val errors: Flow<DomainError> = errorChannel.receiveAsFlow()

        fun onCheckedChange(hidden: Boolean) {
            viewModelScope.launch { repository.setHidden(hidden).onFailure { errorChannel.trySend(it) } }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/**
 * "On screen": "Privacy screen" as a split row, which opens its page ([onOpenPrivacyScreen]) while its switch turns
 * it on and off; "Hide phone numbers" as a switch row whose summary says what it shows instead and what for, then "Show
 * IDs" ([idsShown]), whose summary says where, and "Chats in the share sheet" ([directShare]), whose summary says what
 * Android's share sheet offers either way; each once its setting is read, the group once any is.
 */
@Composable
internal fun OnScreenSection(
    hidden: Boolean?,
    onCheckedChange: (Boolean) -> Unit,
    idsShown: Boolean? = null,
    onIdsShownChange: (Boolean) -> Unit = {},
    directShare: Boolean? = null,
    onDirectShareChange: (Boolean) -> Unit = {},
    privacyScreen: Boolean? = null,
    onPrivacyScreenChange: (Boolean) -> Unit = {},
    onOpenPrivacyScreen: () -> Unit = {},
) {
    if (listOf(hidden, idsShown, directShare, privacyScreen).all { it == null }) return
    SettingsGroup(title = stringResource(R.string.settings_section_on_screen)) {
        if (privacyScreen != null) {
            item { shapes ->
                SettingsSplitRow(
                    title = stringResource(R.string.settings_privacy_screen),
                    summary = stringResource(R.string.settings_privacy_screen_summary),
                    checked = privacyScreen,
                    shapes = shapes,
                    onOpen = onOpenPrivacyScreen,
                    onCheckedChange = onPrivacyScreenChange,
                )
            }
        }
        if (hidden != null) {
            item { shapes ->
                SwitchItem(
                    title = stringResource(R.string.settings_hide_phone_numbers),
                    summary = stringResource(R.string.settings_hide_phone_numbers_summary),
                    checked = hidden,
                    shapes = shapes,
                    onCheckedChange = onCheckedChange,
                )
            }
        }
        if (idsShown != null) {
            item { shapes ->
                SwitchItem(
                    title = stringResource(R.string.settings_show_ids),
                    summary = stringResource(R.string.settings_show_ids_summary),
                    checked = idsShown,
                    shapes = shapes,
                    onCheckedChange = onIdsShownChange,
                )
            }
        }
        if (directShare != null) {
            item { shapes ->
                SwitchItem(
                    title = stringResource(R.string.settings_direct_share),
                    summary = stringResource(R.string.settings_direct_share_summary),
                    checked = directShare,
                    shapes = shapes,
                    onCheckedChange = onDirectShareChange,
                )
            }
        }
    }
}
