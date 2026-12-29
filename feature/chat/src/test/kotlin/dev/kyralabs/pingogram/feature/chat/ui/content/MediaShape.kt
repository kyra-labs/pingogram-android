package dev.kyralabs.pingogram.feature.chat.ui.content

/** The dimensions of a medium, as TDLib gives them. */
internal data class MediaShape(
    val name: String,
    val width: Int,
    val height: Int,
) {
    override fun toString() = name
}
