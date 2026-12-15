package dev.kyralabs.pingogram.core.data.account

import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.tdlib.AccountSlot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The sign-in hint each account slot keeps for the next start (ADR 0050). */
class SignInHintFilesTest {
    @TempDir
    lateinit var dir: File

    private val files get() = SignInHintFiles { slot -> dir.resolve(SignInHintFiles.fileName(slot)) }

    private val second = AccountSlot(1)

    @Test
    fun `a slot with no file has no hint, as after a backup restored on another phone`() {
        assertNull(files.read(AccountSlot.First))
        assertNull(files.read(second))
    }

    @Test
    fun `keeps each slot's hint apart, and the last one written`() {
        files.write(AccountSlot.First, SignInHint.SignedIn)
        files.write(second, SignInHint.SignedOut)
        assertEquals(SignInHint.SignedIn, files.read(AccountSlot.First))
        assertEquals(SignInHint.SignedOut, files.read(second))

        files.write(AccountSlot.First, SignInHint.SignedOut)

        assertEquals(SignInHint.SignedOut, files.read(AccountSlot.First))
        assertEquals(listOf("sign_in", "sign_in_1"), dir.list()?.sorted())
    }

    @Test
    fun `a file that is not a hint is none`() {
        dir.resolve("sign_in").writeText("signed_in\n")
        dir.resolve("sign_in_1").writeText("1\nmaybe\n")

        assertNull(files.read(AccountSlot.First))
        assertNull(files.read(second))
    }

    @Test
    fun `a slot's hint goes when it is deleted`() {
        files.write(second, SignInHint.SignedIn)

        files.delete(second)

        assertNull(files.read(second))
        assertFalse(dir.resolve("sign_in_1").exists())
    }

    @Test
    fun `the hint is signed in at ready, none while TDLib starts, and signed out at any other step`() {
        assertEquals(SignInHint.SignedIn, SignInHint.of(AuthStep.Ready))
        assertNull(SignInHint.of(AuthStep.Initializing))
        listOf(AuthStep.WaitPhoneNumber, AuthStep.WaitEmailAddress, AuthStep.LoggingOut, AuthStep.Closed).forEach {
            assertEquals(SignInHint.SignedOut, SignInHint.of(it), "$it")
        }
    }
}
