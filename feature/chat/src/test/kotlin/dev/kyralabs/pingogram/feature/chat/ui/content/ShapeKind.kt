package dev.kyralabs.pingogram.feature.chat.ui.content

import dev.kyralabs.pingogram.core.domain.model.MessageContent

/** A photo, a video or a GIF of a given shape, as a message holds it. */
internal enum class ShapeKind {
    Photo,
    Video,
    Gif,
    ;

    fun content(shape: MediaShape): MessageContent =
        when (this) {
            Photo -> {
                ContentPreviewData.photo(null, shape.width, shape.height)
            }

            Video -> {
                ContentPreviewData.video(null, shape.width, shape.height)
            }

            Gif -> {
                ContentPreviewData.animation(null).let {
                    it.copy(animation = it.animation.copy(width = shape.width, height = shape.height))
                }
            }
        }
}
