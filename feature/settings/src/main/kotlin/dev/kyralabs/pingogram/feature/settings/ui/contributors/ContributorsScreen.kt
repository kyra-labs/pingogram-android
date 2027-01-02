package dev.kyralabs.pingogram.feature.settings.ui.contributors

import android.icu.text.DisplayContext
import android.icu.text.LocaleDisplayNames
import android.icu.util.ULocale
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.SettingsFooter
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroup
import dev.kyralabs.pingogram.feature.settings.ui.SettingsGroupScope
import dev.kyralabs.pingogram.feature.settings.ui.SettingsPageScaffold
import dev.kyralabs.pingogram.feature.settings.ui.SettingsRow
import kotlinx.collections.immutable.ImmutableList
import java.util.Locale

/**
 * Contributors (`REQUIREMENTS.md` FR-S1; owner decision 2026-12-30): a thank-you, then who wrote Pingogram's code and
 * who translates it ([codeContributors], [translationContributors]), each with their initials on an avatar, their name
 * and what they did, and a last line for everyone who reports problems and shares ideas.
 *
 * The list is part of the app: the page loads nothing, has no photos and no links, and its rows cannot be tapped.
 * Screen readers read a row's name and role as one item. [onBack] leaves the page.
 */
@Composable
internal fun ContributorsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    SettingsPageScaffold(
        title = stringResource(R.string.settings_contributors_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.settings_contributors_thanks),
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
        )
        SettingsGroup(title = stringResource(R.string.settings_contributors_section_code)) {
            contributorItems(codeContributors, locale)
        }
        SettingsGroup(
            title = stringResource(R.string.settings_contributors_section_translations),
            footer = stringResource(R.string.settings_contributors_everyone_else),
        ) {
            contributorItems(translationContributors, locale)
        }
    }
}

/** A row for each of [contributors]: the initials on an avatar, the name, and the role in [locale]. */
private fun SettingsGroupScope.contributorItems(
    contributors: ImmutableList<Contributor>,
    locale: Locale,
) {
    contributors.forEach { contributor ->
        item(key = contributor.name) { shapes ->
            val role = contributor.role.text(locale)
            SettingsRow(
                title = contributor.name,
                shapes = shapes,
                supportingContent = { Text(role) },
                leading = {
                    Avatar(
                        photo = null,
                        name = contributor.name,
                        id = contributor.avatarId,
                        size = MaterialTheme.sizes.avatarSmall,
                    )
                },
            )
        }
    }
}

/** What picks the avatar's shape and color: the same for a name wherever it shows. */
private val Contributor.avatarId: Long get() = name.hashCode().toLong()

/** This role as the page says it, a language named in [locale]. */
@Composable
private fun ContributorRole.text(locale: Locale): String =
    when (this) {
        is ContributorRole.Work -> {
            stringResource(text)
        }

        is ContributorRole.Translation -> {
            remember(languageTag, locale) { languageName(languageTag, locale) }
        }

        is ContributorRole.Readme -> {
            stringResource(
                R.string.settings_contributors_role_readme,
                remember(languageTag, locale) { languageName(languageTag, locale) },
            )
        }
    }

/**
 * The name of language [languageTag] in [locale], as a label ("Russian"), a regional variety by its own name where
 * [locale] has one ("Brazilian Portuguese", not "Portuguese (Brazil)").
 */
internal fun languageName(
    languageTag: String,
    locale: Locale,
): String =
    LocaleDisplayNames
        .getInstance(
            ULocale.forLocale(locale),
            DisplayContext.DIALECT_NAMES,
            DisplayContext.CAPITALIZATION_FOR_UI_LIST_OR_MENU,
        ).localeDisplayName(ULocale.forLanguageTag(languageTag))
        .ifEmpty { languageTag }

@PingogramPreviews
@Composable
private fun ContributorsScreenPreview() {
    PingogramPreview {
        ContributorsScreen(onBack = {})
    }
}
