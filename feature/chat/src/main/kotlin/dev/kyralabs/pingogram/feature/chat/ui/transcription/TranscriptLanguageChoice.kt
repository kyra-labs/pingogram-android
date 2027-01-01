package dev.kyralabs.pingogram.feature.chat.ui.transcription

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.component.PausableLoadingIndicator
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.haptics.performChoice
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ai.languageName
import kotlinx.collections.immutable.ImmutableList
import java.text.Collator
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The language a transcript was made in, an extra-small tonal button in the bubble's block colors that opens the
 * languages that are ready, by name; choosing another makes the text again. While that runs, it names the new one and a
 * loading indicator takes the translate symbol's place.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TranscriptLanguageChoice(
    languages: TranscriptLanguages,
    colors: BubbleColors,
    onChoose: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    var open by rememberSaveable { mutableStateOf(false) }
    val height = ButtonDefaults.ExtraSmallContainerHeight
    val shown = languages.working ?: languages.made
    Box(modifier) {
        FilledTonalButton(
            onClick = { open = true },
            modifier = Modifier.heightIn(height),
            shapes = ButtonDefaults.shapesFor(height),
            colors =
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.block,
                    contentColor = colors.blockContent,
                ),
            contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true, hasEndIcon = true),
        ) {
            val iconSize = ButtonDefaults.iconSizeFor(height)
            if (languages.working == null) {
                Icon(painterResource(UiR.drawable.ic_translate), null, Modifier.size(iconSize))
            } else {
                PausableLoadingIndicator(Modifier.size(iconSize), LocalContentColor.current)
            }
            Text(
                text =
                    shown?.let { languageName(it, locale) } ?: stringResource(R.string.transcription_choose_language),
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = ButtonDefaults.iconSpacingFor(height)),
                style = ButtonDefaults.textStyleFor(height),
            )
            Icon(painterResource(UiR.drawable.ic_keyboard_arrow_down), null, Modifier.size(iconSize))
        }
        LanguageMenu(
            open = open,
            ready = languages.ready,
            current = shown,
            onDismiss = { open = false },
            onChoose = {
                open = false
                onChoose(it)
            },
        )
    }
}

/** The languages [ready], by name, with a check on the [current] one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LanguageMenu(
    open: Boolean,
    ready: ImmutableList<String>,
    current: String?,
    onDismiss: () -> Unit,
    onChoose: (String) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val locale = LocalLocale.current.platformLocale
    val named =
        remember(ready, locale) {
            ready
                .map { it to languageName(it, locale) }
                .sortedWith(compareBy(Collator.getInstance(locale)) { (_, name) -> name })
        }
    DropdownMenuPopup(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
            named.forEachIndexed { index, (language, name) ->
                DropdownMenuItem(
                    onClick = {
                        haptics.performChoice(isChosen = language == current)
                        onChoose(language)
                    },
                    text = { Text(name) },
                    modifier = Modifier.semantics { selected = language == current },
                    shape = MenuDefaults.itemShape(index, named.size).shape,
                    trailingContent = {
                        if (language == current) {
                            Icon(
                                painter = painterResource(UiR.drawable.ic_check),
                                contentDescription = null,
                                modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                            )
                        }
                    },
                )
            }
        }
    }
}

/** The text could not be made in [language]: the one above stays. */
@Composable
internal fun LanguageFailed(
    language: String,
    colors: BubbleColors,
) {
    val name = languageName(language, LocalLocale.current.platformLocale)
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .padding(top = MaterialTheme.spacing.extraSmall)
                .semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_error),
            contentDescription = null,
            tint = colors.content,
            modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
        )
        Text(
            text = stringResource(R.string.transcription_failed_in, name),
            color = colors.content,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
