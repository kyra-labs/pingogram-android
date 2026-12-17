package dev.kyralabs.pingogram.feature.chats.ui.preview

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.feature.chats.ui.SearchUiState

/** Every state of global search for its previews, named in the preview pane. */
internal class SearchPreviewStates : PreviewParameterProvider<SearchUiState> {
    private val states =
        listOf(
            "Suggestions" to SearchPreviewData.suggestions,
            "Hint" to SearchPreviewData.hint,
            "Results" to SearchPreviewData.results,
            "Searching" to SearchPreviewData.loading,
            "Section error" to SearchPreviewData.error,
            "No results" to SearchPreviewData.noResults,
            "Media" to SearchPreviewData.media,
            "No media" to SearchPreviewData.noMedia,
            "Contacts" to SearchPreviewData.allContacts,
            "Channels" to SearchPreviewData.allChannels,
            "Channels found" to SearchPreviewData.channelResults,
            "No channels" to SearchPreviewData.noChannels,
            "Apps" to SearchPreviewData.apps,
            "Posts offered" to SearchPreviewData.postsOffer,
            "Posts used up" to SearchPreviewData.postsExhausted,
            "Posts found" to SearchPreviewData.postsFound,
        )

    override val values: Sequence<SearchUiState> = states.asSequence().map { it.second }

    override fun getDisplayName(index: Int): String = states[index].first
}
