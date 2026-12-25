package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * Why "Send" sent nothing, or it or "Next" waits, above the button or the field beside it (`docs/DESIGN_SYSTEM.md` §6
 * "Forward sheet", "Attach preview", "New story"): [refusal] with the error icon on `errorContainer`, so it is not told
 * by color alone. It grows in on the motion scheme's spring, keeps its text while it leaves, and screen readers
 * announce it politely.
 *
 * A [refusal] whose text changes while it shows, such as a number that follows the typing, gives an [announcement] that
 * doesn't: screen readers say that once, before the text, instead of every change.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RefusalLine(
    refusal: UiText?,
    modifier: Modifier = Modifier,
    announcement: UiText? = null,
) {
    var shown by remember { mutableStateOf(refusal to announcement) }
    if (refusal != null) shown = refusal to announcement
    val (text, announced) = shown
    val spoken = announced?.resolve()
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = refusal != null,
        modifier = modifier,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        val scheme = MaterialTheme.colorScheme
        val spacing = MaterialTheme.spacing
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.medium)
                    .padding(top = spacing.small)
                    .background(scheme.errorContainer, MaterialTheme.shapes.medium)
                    .padding(horizontal = spacing.medium, vertical = spacing.small)
                    .semantics { if (spoken == null) liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_error),
                contentDescription = null,
                modifier =
                    Modifier.size(MaterialTheme.sizes.inlineIcon).semantics {
                        if (spoken != null) {
                            contentDescription = spoken
                            liveRegion = LiveRegionMode.Polite
                        }
                    },
                tint = scheme.onErrorContainer,
            )
            Text(
                text = text?.resolve().orEmpty(),
                color = scheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
