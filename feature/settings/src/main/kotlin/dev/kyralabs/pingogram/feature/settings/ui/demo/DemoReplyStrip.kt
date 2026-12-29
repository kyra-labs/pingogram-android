package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.R as UiR

/** The strip above the message field that says what is being answered. */
@Composable
internal fun DemoReplyStrip() {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Row(
        modifier =
            Modifier
                .background(colors.secondaryContainer, MaterialTheme.shapes.largeIncreased)
                .padding(horizontal = spacing.medium, vertical = spacing.small),
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(UiR.drawable.ic_reply), contentDescription = null, tint = colors.onSecondaryContainer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            DemoLine(SHORT_LINE, colors.onSecondaryContainer)
            DemoLine(1f, colors.onSecondaryContainer)
        }
        Icon(painterResource(UiR.drawable.ic_close), contentDescription = null, tint = colors.onSecondaryContainer)
    }
}

private const val SHORT_LINE = 0.6f
