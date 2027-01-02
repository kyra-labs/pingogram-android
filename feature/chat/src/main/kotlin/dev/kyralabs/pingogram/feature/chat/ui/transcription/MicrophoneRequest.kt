package dev.kyralabs.pingogram.feature.chat.ui.transcription

import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.TranscriptionEffect

/** The microphone permission Android's recognizer needs: explained first, and what needed it goes on once granted. */
internal class MicrophoneRequest(
    private val onEffect: (ChatEffect) -> Unit,
) {
    private var next: (() -> Unit)? = null

    /** Explains the permission; [next] runs once it is granted. */
    fun explain(next: () -> Unit) {
        this.next = next
        onEffect(TranscriptionEffect.ExplainMicrophone)
    }

    fun onAnswered(granted: Boolean) {
        val next = next
        this.next = null
        if (granted) next?.invoke() else onEffect(TranscriptionEffect.MicrophoneDenied)
    }
}
