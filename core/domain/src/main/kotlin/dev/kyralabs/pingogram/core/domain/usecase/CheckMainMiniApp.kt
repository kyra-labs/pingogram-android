package dev.kyralabs.pingogram.core.domain.usecase

/**
 * Whether a bot's Mini App opens from a tap: its "Open", a link to it, or its button in a chat (`REQUIREMENTS.md`
 * FR-X30, ADR 0044). Only while Settings' "Mini Apps" is on, which it is not by default; then only where Android
 * System WebView runs Mini Apps, asked only then; and never for a bot restricted for the user, for which TDLib is not
 * asked. It opens and sends nothing itself: the caller opens the Mini App screen on [MiniAppCheck.Open]. Each entry
 * point asks it, so they agree.
 */
interface CheckMainMiniApp {
    /** Whether bot [botUserId]'s Mini App opens now, or why not. */
    suspend fun check(botUserId: Long): MiniAppCheck
}
