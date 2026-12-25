package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.ui.component.GrowingVisibility
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedThumbnail
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedThumbnailTile
import dev.kyralabs.pingogram.feature.chat.ui.pinned.forTile
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What the composer's link preview strip shows (`REQUIREMENTS.md` FR-C5): the [site] and the page's [title], either
 * of which may be empty, and its small [picture], if it has one. `toString()` leaves out what it shows.
 */
@Immutable
data class ComposerLinkStrip(
    val site: String,
    val title: String,
    val picture: PinnedThumbnail.Picture? = null,
) {
    constructor(preview: LinkPreview) : this(
        site = preview.siteName.ifBlank { preview.displayUrl },
        title = preview.title,
        picture =
            preview.photo
                ?.sizes
                ?.forTile()
                ?.let { PinnedThumbnail.Picture(it.file.id) },
    )

    override fun toString() = "ComposerLinkStrip(…)"
}

/**
 * The link preview strip of the composer's bar while there is one, under the reply or edit strip and laid out as
 * it: it grows in on the motion scheme's springs, the bar growing with it, and the last one shown stays while it
 * leaves. [onRemove] is its close button.
 */
@Composable
internal fun LinkStripArea(
    strip: ComposerLinkStrip?,
    onRemove: () -> Unit,
) {
    var shown by remember { mutableStateOf(strip) }
    if (strip != null) shown = strip
    GrowingVisibility(visible = strip != null) {
        shown?.let {
            val gap = MaterialTheme.spacing.small
            ComposerLinkStripRow(it, onRemove, Modifier.padding(start = gap, top = gap, end = gap))
        }
    }
}

/**
 * The strip itself, in the reply strip's colors and shape: the page's small picture, or a link symbol without one,
 * the site over one line of the title, and "Remove link preview". Screen readers hear "Link preview" and the title
 * when they reach it, never by itself while the user types.
 */
@Composable
internal fun ComposerLinkStripRow(
    strip: ComposerLinkStrip,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val label = stringResource(R.string.composer_link_preview, strip.title.ifBlank { strip.site })
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(start = spacing.medium, top = spacing.small, bottom = spacing.small)
                        .clearAndSetSemantics { contentDescription = label },
                horizontalArrangement = Arrangement.spacedBy(spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (val picture = strip.picture) {
                    null -> Icon(painter = painterResource(UiR.drawable.ic_link), contentDescription = null)
                    else -> PinnedThumbnailTile(picture)
                }
                LinkTexts(strip)
            }
            IconButton(onClick = onRemove) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_close),
                    contentDescription = stringResource(R.string.composer_link_preview_remove),
                )
            }
        }
    }
}

/** The site over one line of the title; one line alone where the page gives only one of them. */
@Composable
private fun LinkTexts(strip: ComposerLinkStrip) {
    Column {
        if (strip.site.isNotBlank()) {
            Text(
                text = strip.site,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.userContent,
            )
        }
        if (strip.title.isNotBlank()) {
            Text(
                text = strip.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.userContent,
            )
        }
    }
}

@PingogramPreviews
@Composable
private fun ComposerLinkStripPreview() {
    PingogramPreview {
        ComposerLinkStripRow(ComposerLinkStrip("Example", "How to bake bread at home, step by step"), onRemove = {})
    }
}
