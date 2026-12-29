package dev.kyralabs.pingogram.feature.chat.ui.content

/** Which lines of an [InfoRow] somebody wrote, so the privacy screen holds them back; the rest are the app's words. */
internal enum class InfoCover(
    val title: Boolean,
    val subtitle: Boolean,
) {
    None(title = false, subtitle = false),
    Title(title = true, subtitle = false),
    Subtitle(title = false, subtitle = true),
    Both(title = true, subtitle = true),
}
