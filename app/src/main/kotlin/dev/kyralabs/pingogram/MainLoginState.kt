package dev.kyralabs.pingogram

import dev.kyralabs.pingogram.core.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The main view model's login state ([uiState]) and whether it is TDLib's answer yet ([known]): a start from the
 * sign-in hint shows the app before (`docs/adr/0050-start-from-the-last-known-sign-in-state.md`).
 */
internal class MainLoginState(
    private val authRepository: AuthRepository,
) {
    private val mutableUiState = MutableStateFlow<MainActivityUiState>(MainActivityUiState.Loading)
    val uiState: StateFlow<MainActivityUiState> = mutableUiState.asStateFlow()

    private val mutableKnown = MutableStateFlow(false)
    val known: StateFlow<Boolean> = mutableKnown.asStateFlow()

    /** While TDLib has not answered, takes its current step, as [MainActivityViewModel.keepSplashScreen] explains. */
    fun takeCurrentStep() {
        if (mutableKnown.value) return
        authRepository.currentStep().toMainActivityUiState()?.let(::onAnswer)
    }

    /** TDLib's answer. */
    fun onAnswer(state: MainActivityUiState) {
        mutableUiState.value = state
        mutableKnown.value = true
    }
}
