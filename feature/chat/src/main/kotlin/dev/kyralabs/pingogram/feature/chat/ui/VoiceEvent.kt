package dev.kyralabs.pingogram.feature.chat.ui

/**
 * What the user does with the composer's voice recording (`REQUIREMENTS.md` FR-C5), sent to [ChatViewModel.onEvent].
 * Holding the microphone records ([Start]); sliding toward the start cancels ([Cancel]), sliding up locks ([Lock]),
 * releasing sends ([Send]). Locked, it records hands-free until Send or Delete ([Cancel]), and can pause.
 */
sealed interface VoiceEvent : ChatEvent {
    /**
     * Start recording, the microphone permission being granted: held ([locked] false) while the finger stays on the
     * button, or [locked] at once when the button is activated without touch (a screen reader, a keyboard). A
     * [voiceOnly] recording is a voice message even while the button records video messages: the Quick compose
     * widget's "Voice" (board 33) asked for one.
     */
    data class Start(
        val locked: Boolean = false,
        val voiceOnly: Boolean = false,
    ) : VoiceEvent

    /** The microphone was pressed without the permission: a snackbar explains why it is needed, offering to ask. */
    data object PermissionNeeded : VoiceEvent

    /** The system's permission request was answered: [granted], or refused (a snackbar then offers the settings). */
    data class PermissionAnswered(
        val granted: Boolean,
    ) : VoiceEvent

    /** Slid up while holding: the recording goes on without the finger. */
    data object Lock : VoiceEvent

    data object Pause : VoiceEvent

    /** Resumes a paused recording, which keeps all of it again: a trim ends. */
    data object Resume : VoiceEvent

    /**
     * A paused recording keeps only its part from [startMillis] to [endMillis] when sent: its trim handles were moved.
     * The recorder keeps the part at least a second long and within the recording.
     */
    data class Trim(
        val startMillis: Long,
        val endMillis: Long,
    ) : VoiceEvent

    /** Released while holding, or the send button while locked: the voice message is sent, unless it is too short. */
    data object Send : VoiceEvent

    /** Slid toward the start while holding, or Delete while locked: the recording is thrown away. */
    data object Cancel : VoiceEvent

    /** The round button was tapped while it counts a slow mode's wait down: the wait is explained. */
    data object ExplainWait : VoiceEvent
}
