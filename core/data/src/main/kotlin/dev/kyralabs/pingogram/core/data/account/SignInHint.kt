package dev.kyralabs.pingogram.core.data.account

import dev.kyralabs.pingogram.core.domain.model.AuthStep

/**
 * Whether TDLib last reported an account slot signed in, which the next start's first frame trusts before TDLib has
 * opened its database (`docs/adr/0050-start-from-the-last-known-sign-in-state.md`). TDLib's answer still decides.
 */
enum class SignInHint {
    SignedIn,
    SignedOut,
    ;

    companion object {
        /** The hint [step] gives: signed in at [AuthStep.Ready], none while TDLib starts, signed out at any other. */
        fun of(step: AuthStep): SignInHint? =
            when (step) {
                AuthStep.Initializing -> null
                AuthStep.Ready -> SignedIn
                else -> SignedOut
            }
    }
}
