package dev.kyralabs.pingogram.feature.chat.ui.transcription

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

/**
 * The speech languages of a transcript, where two or more are [ready] (BCP 47 tags): the one it was made in ([made],
 * null for a transcript from before Pingogram kept it), the one it is being made again in ([working]), and the one that
 * failed just now ([failed]), which left the text as it was.
 */
@Immutable
data class TranscriptLanguages(
    val made: String?,
    val ready: ImmutableList<String>,
    val working: String? = null,
    val failed: String? = null,
)
