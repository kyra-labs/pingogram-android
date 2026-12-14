package dev.kyralabs.pingogram.core.data.account

import dev.kyralabs.pingogram.core.tdlib.AccountSlot
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Each account slot's [SignInHint], in a small file of `noBackupFilesDir` of its own ("sign_in" for the first slot,
 * "sign_in_1" for the second), as each account writes its own. Never backed up, by Android or by Pingogram's backup: a
 * backup restored on another phone has no TDLib session, so it starts as a signed-out user does. Blocking: off the main
 * thread.
 */
class SignInHintFiles(
    private val file: (AccountSlot) -> File,
) {
    /** [slot]'s hint, or null for a file that is missing or unreadable: the start then waits for TDLib, as before. */
    fun read(slot: AccountSlot): SignInHint? =
        try {
            val f = file(slot)
            if (f.isFile) parse(f.readText()) else null
        } catch (ignored: IOException) {
            null
        }

    /**
     * Replaces [slot]'s file in one step, so a crash never leaves half of it. If it cannot be written, the old hint
     * goes, so a start never trusts one TDLib has since contradicted.
     */
    fun write(
        slot: AccountSlot,
        hint: SignInHint,
    ) {
        val f = file(slot)
        try {
            f.parentFile?.mkdirs()
            val temporary = File(f.path + ".tmp")
            FileOutputStream(temporary).use { output ->
                output.write(format(hint).toByteArray())
                output.fd.sync()
            }
            Files.move(
                temporary.toPath(),
                f.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (ignored: IOException) {
            f.delete()
        }
    }

    /** Deletes [slot]'s hint, with the rest of what an account left on the device. */
    fun delete(slot: AccountSlot) {
        file(slot).delete()
    }

    companion object {
        private const val VERSION = "1"
        private const val SIGNED_IN = "signed_in"
        private const val SIGNED_OUT = "signed_out"

        /** "sign_in" for the first slot, "sign_in_1" for the second, and so on. */
        fun fileName(slot: AccountSlot) = if (slot.index == 0) "sign_in" else "sign_in_${slot.index}"

        internal fun format(hint: SignInHint) =
            "$VERSION\n${if (hint == SignInHint.SignedIn) SIGNED_IN else SIGNED_OUT}\n"

        /** Null for anything that is not a hint in this format. */
        internal fun parse(text: String): SignInHint? {
            val lines = text.lines()
            if (lines.firstOrNull() != VERSION) return null
            return when (lines.getOrNull(1)) {
                SIGNED_IN -> SignInHint.SignedIn
                SIGNED_OUT -> SignInHint.SignedOut
                else -> null
            }
        }
    }
}
