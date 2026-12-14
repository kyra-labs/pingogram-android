package dev.kyralabs.pingogram.feature.chat.ui.birthday

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.kyralabs.pingogram.feature.chat.ui.read
import dev.kyralabs.pingogram.feature.chat.ui.rememberOnDemand
import dev.kyralabs.pingogram.feature.chat.ui.viewModelOrNull

/** Where a birthday card gets the conversation's answers ([LocalBirthdaySuggestions]). */
@Stable
internal interface BirthdaySuggestionsSource {
    /** The answers, and where the card's buttons go. */
    @Composable
    fun host(): BirthdaySuggestionsHost
}

/**
 * The birthday suggestions of chat [chatId], whose view model the first card to show makes, not the conversation's
 * first frame: most conversations have none. From then on Telegram's refusals of an answer show in
 * [snackbarHostState] ([BirthdayErrorsEffect]).
 */
@Composable
internal fun rememberBirthdaySuggestions(
    chatId: Long,
    snackbarHostState: SnackbarHostState,
): BirthdaySuggestionsSource {
    val onDemand = rememberOnDemand<Nothing>()
    onDemand
        .viewModelOrNull(create = { birthdaySuggestions(chatId) }, deliver = { _, _ -> })
        ?.let { BirthdayErrorsEffect(it.errors, snackbarHostState) }
    return remember(onDemand, chatId) {
        object : BirthdaySuggestionsSource {
            @Composable
            override fun host(): BirthdaySuggestionsHost = onDemand.read { birthdaySuggestions(chatId) }
        }
    }
}

@Composable
private fun birthdaySuggestions(chatId: Long): BirthdaySuggestionsViewModel =
    hiltViewModel<BirthdaySuggestionsViewModel, BirthdaySuggestionsViewModel.Factory>(key = "birthdays-$chatId") {
        it.create(chatId)
    }
