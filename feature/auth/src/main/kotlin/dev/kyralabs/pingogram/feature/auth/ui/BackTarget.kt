package dev.kyralabs.pingogram.feature.auth.ui

import dev.kyralabs.pingogram.core.domain.model.AuthStep

/** Where system back leads within the flow; null when back leaves it. */
internal enum class BackTarget {
    Welcome,
    CloseCountryPicker,
    StopChangingNumber,
    ChangeNumber,
    LeaveRecovery,
    CloseTermsOfService,
    StopChangingEmail,
    CancelQrCode,

    /** Leaves an added account's sign-in; the app opens again on the account shown before. */
    LeaveAddingAccount,
}

internal fun AuthModel.backTarget(): BackTarget? =
    when {
        restarting -> null
        (step == AuthStep.WaitPhoneNumber || editingPhone) && phone.isPickerOpen -> BackTarget.CloseCountryPicker
        isWelcomeOverLaterStep -> null
        else -> stepBackTarget()
    }

/**
 * The welcome screen while TDLib still waits for a later step (a code, say): back went there from phone number entry,
 * which back from that step had opened. "Start messaging" returns to the number, which stays as typed; back leaves the
 * app, as from the welcome screen at the start.
 */
internal val AuthModel.isWelcomeOverLaterStep: Boolean
    get() = editingPhone && !welcomeDone && !addingAccount

private fun AuthModel.stepBackTarget(): BackTarget? =
    when (step) {
        AuthStep.Initializing, AuthStep.Closed, AuthStep.LoggingOut, AuthStep.Ready -> {
            null
        }

        AuthStep.WaitPhoneNumber -> {
            if (addingAccount) BackTarget.LeaveAddingAccount else BackTarget.Welcome.takeIf { welcomeDone }
        }

        is AuthStep.WaitOtherDeviceConfirmation -> {
            BackTarget.CancelQrCode
        }

        else -> {
            laterStepBackTarget()
        }
    }

private fun AuthModel.laterStepBackTarget(): BackTarget =
    when {
        editingPhone && phoneReachedByBack -> if (addingAccount) BackTarget.LeaveAddingAccount else BackTarget.Welcome
        editingPhone -> BackTarget.StopChangingNumber
        step is AuthStep.WaitPassword && password.recovery != RecoveryStage.None -> BackTarget.LeaveRecovery
        step is AuthStep.WaitRegistration && registration.isTermsOpen == true -> BackTarget.CloseTermsOfService
        step is AuthStep.WaitEmailCode && editingEmail -> BackTarget.StopChangingEmail
        else -> BackTarget.ChangeNumber
    }

/**
 * The model after going back to [target], without the requests some targets start ([AuthViewModel] sends them): the
 * view model applies it, and the UI state derives the screen back leads to from it ([AuthUiState.backStep]).
 */
internal fun AuthModel.afterBack(target: BackTarget): AuthModel =
    when (target) {
        BackTarget.Welcome -> copy(welcomeDone = false, phone = phone.copy(error = null))

        BackTarget.CloseCountryPicker -> copy(phone = phone.copy(isPickerOpen = false, pickerQuery = ""))

        BackTarget.StopChangingNumber -> copy(editingPhone = false, phoneReachedByBack = false)

        BackTarget.ChangeNumber -> changingNumberByBack()

        BackTarget.LeaveRecovery -> copy(password = PasswordForm(password = password.password))

        BackTarget.CloseTermsOfService -> copy(registration = registration.copy(isTermsOpen = false))

        BackTarget.StopChangingEmail -> copy(editingEmail = false)

        // TDLib restarts (AuthViewModel cancels the QR login), and the flow continues with phone number entry.
        BackTarget.CancelQrCode -> copy(restarting = true, pendingAction = AuthAction.CancelQrCode)

        // The flow itself does not move: the app leaves it (AuthViewModel hands it to the device's accounts).
        BackTarget.LeaveAddingAccount -> this
    }

/**
 * Phone number entry on top of a later step, reached by back ("Change number" clears that in [AuthViewModel]). It is
 * past the welcome screen even where the login resumed at a later step without it, so only back from it shows it.
 */
private fun AuthModel.changingNumberByBack() =
    copy(editingPhone = true, phoneReachedByBack = true, welcomeDone = true, phone = phone.copy(error = null))
