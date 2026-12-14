package dev.kyralabs.pingogram.startup

import dev.kyralabs.pingogram.core.data.account.SignInHint
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The shown account's sign-in hint as the start reads it (ADR 0050). */
class LoginHintTest {
    @Test
    fun `is unknown until read`() {
        assertNull(LoginHint { SignInHint.SignedIn }.signedIn.value)
    }

    @Test
    fun `is signed in only where the hint says so`() =
        runTest {
            val read =
                listOf(SignInHint.SignedIn, SignInHint.SignedOut, null).map { hint ->
                    LoginHint { hint }.apply { read() }.signedIn.value
                }

            // No hint (a first start, another phone's backup, the demo) is today's path: wait for TDLib.
            assertEquals(listOf(true, false, false), read)
        }
}
