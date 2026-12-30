package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.demo.PictureChoice
import dev.kyralabs.pingogram.feature.settings.ui.demo.PictureChoices
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableList

/**
 * Where a message's menu opens (`docs/DESIGN_SYSTEM.md` §13.10 "Message menu"), chosen by a drawn phone for each choice
 * ([MenuSample]) in [PictureChoices], both menus without what is [switchedOff] ([MenuContents]). Picking one plays its
 * phone's demo once, picking it again plays it again.
 */
@Composable
internal fun MessageMenuChoices(
    chosen: MessageMenuStyle,
    switchedOff: ImmutableSet<MessageMenuItem>,
    onChoose: (MessageMenuStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val contents = rememberMenuContents(switchedOff)
    PictureChoices(Choices, chosen, onChoose, modifier.padding(MaterialTheme.spacing.large)) { style, plays, frame ->
        val demo = remember { MenuDemo() }
        LaunchedEffect(plays) { if (plays > 0) demo.play(motion) }
        MenuSample(style, demo, contents, frame)
    }
}

private val Choices = MessageMenuStyle.entries.map { PictureChoice(it, it.nameRes, it.textRes) }.toImmutableList()
