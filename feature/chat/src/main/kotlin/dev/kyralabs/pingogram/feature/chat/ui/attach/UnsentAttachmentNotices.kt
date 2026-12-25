package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * The snackbars of what a conversation left meanwhile could not send ([UnsentAttachments]), in [snackbarHostState], the
 * app shell's: that nothing went, and why; one after the other.
 */
@Composable
internal fun UnsentAttachmentNotices(
    snackbarHostState: SnackbarHostState,
    viewModel: UnsentAttachmentsViewModel = hiltViewModel(),
) {
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.errors.collect { error ->
            val reason = errorMessage(resources, error, showErrorDetails)
            // An error that shows nothing (`DomainError.Silent`) leaves the reason out.
            val message = resources.getString(R.string.attach_unsent, reason).trim()
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Long)
        }
    }
}

/** [UnsentAttachments] for [UnsentAttachmentNotices], kept by the shell that shows them. */
@HiltViewModel
class UnsentAttachmentsViewModel
    @Inject
    constructor(
        unsent: UnsentAttachments,
    ) : ViewModel() {
        /** The refusals, as they come. */
        internal val errors: Flow<DomainError> = unsent.errors
    }
