package dev.kyralabs.pingogram.startup

import dev.kyralabs.pingogram.core.data.account.SignInHint
import dev.kyralabs.pingogram.core.data.di.Accounts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the start may show the shown account signed in before TDLib has opened its database
 * (`docs/adr/0050-start-from-the-last-known-sign-in-state.md`): null until [read], once per process as
 * `PingogramApplication` starts, then whether its sign-in hint says signed in. False without a hint, and for the demo.
 */
@Singleton
class LoginHint internal constructor(
    private val hint: suspend () -> SignInHint?,
) {
    @Inject
    constructor(accounts: Accounts) : this(accounts::activeSignInHint)

    private val mutableSignedIn = MutableStateFlow<Boolean?>(null)
    val signedIn: StateFlow<Boolean?> = mutableSignedIn.asStateFlow()

    suspend fun read() {
        mutableSignedIn.value = hint() == SignInHint.SignedIn
    }
}
