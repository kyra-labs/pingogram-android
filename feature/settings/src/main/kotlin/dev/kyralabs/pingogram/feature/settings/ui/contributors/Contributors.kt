package dev.kyralabs.pingogram.feature.settings.ui.contributors

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.feature.settings.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * The people the Contributors page thanks, kept by hand in this file.
 *
 * People only, no organizations or bots. Whoever wrote code or the Chinese README is asked first, and is not added,
 * renamed or removed without their say; the app's translators are named as the README names them. A name is written
 * as its bearer writes it and is not translated. Whoever wrote code is under
 * [codeContributors], whoever translated the app or its texts under [translationContributors]. The order of each list
 * is the owner's, the creator first; it says nothing about who came when.
 *
 * @property name the person's name or handle, as they gave it or as the README has it.
 * @property role what they did.
 */
@Immutable
internal data class Contributor(
    val name: String,
    val role: ContributorRole,
)

/** What a [Contributor] did, as the page says it below their name. */
@Immutable
internal sealed interface ContributorRole {
    /** Work on the app, described by the text [text]. */
    data class Work(
        @StringRes val text: Int,
    ) : ContributorRole

    /** The app's translation into the language [languageTag], which the page names in the user's language. */
    data class Translation(
        val languageTag: String,
    ) : ContributorRole

    /** The README in the language [languageTag]. */
    data class Readme(
        val languageTag: String,
    ) : ContributorRole
}

/** Those who wrote Pingogram's code. */
internal val codeContributors: ImmutableList<Contributor> =
    persistentListOf(
        Contributor("YamTee", ContributorRole.Work(R.string.settings_contributors_role_creator)),
        Contributor(
            "Hillary Tumwesigye",
            ContributorRole.Work(R.string.settings_contributors_role_calls_topics_folder_tabs),
        ),
        Contributor("Marco Caceffo", ContributorRole.Work(R.string.settings_contributors_role_folder_bar_attach_video)),
        Contributor("avokadick", ContributorRole.Work(R.string.settings_contributors_role_folder_tabs)),
    )

/** Those who translate Pingogram and its texts. */
internal val translationContributors: ImmutableList<Contributor> =
    persistentListOf(
        Contributor("odbsalt", ContributorRole.Translation("pt-BR")),
        Contributor("Rafael", ContributorRole.Translation("pt-BR")),
        Contributor("Gamerplayhdn", ContributorRole.Translation("ru")),
        Contributor("柠夏", ContributorRole.Readme("zh")),
    )
