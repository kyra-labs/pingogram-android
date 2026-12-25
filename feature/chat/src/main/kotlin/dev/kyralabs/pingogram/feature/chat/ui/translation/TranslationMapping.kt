package dev.kyralabs.pingogram.feature.chat.ui.translation

import android.content.res.Resources
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.OverlayCopies
import dev.kyralabs.pingogram.feature.chat.ui.SummaryEvent
import dev.kyralabs.pingogram.feature.chat.ui.TranslationEffect
import dev.kyralabs.pingogram.feature.chat.ui.TranslationEvent
import dev.kyralabs.pingogram.feature.chat.ui.composer.CaptionPlace
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import java.util.Locale

/**
 * The state with each bubble of [translations] showing its translation in place of its text, its meta shown for the
 * label; the items of every other bubble stay as they are, so only the bubbles that change compose again. A bubble
 * whose item and translation did not change is the copy made for the last state ([copies]), not a new one.
 */
internal fun ChatUiState.withTranslations(
    translations: ImmutableMap<Long, BubbleTranslation>,
    copies: OverlayCopies = OverlayCopies(),
): ChatUiState {
    val content = content as? ChatContent.Content
    if (translations.isEmpty() || content == null) return this
    var changed = false
    val items =
        content.items.map { item ->
            val translation = (item as? ChatItem.Bubble)?.let { translations[it.id] }
            if (item !is ChatItem.Bubble || translation == null) {
                item
            } else {
                changed = true
                copies.entry(item.key, item, translation) {
                    item.copy(text = translation.shownText ?: item.text, translation = translation, showsTime = true)
                }
            }
        }
    return if (changed) copy(content = content.copy(items = copies.list(items))) else this
}

/**
 * The [translations] with the [summaries] over them: a bubble the user chose to see summarized shows its summary, not a
 * translation.
 */
internal fun withSummaries(
    translations: ImmutableMap<Long, BubbleTranslation>,
    summaries: ImmutableMap<Long, BubbleTranslation>,
): ImmutableMap<Long, BubbleTranslation> =
    when {
        summaries.isEmpty() -> translations
        translations.isEmpty() -> summaries
        else -> (translations + summaries).toImmutableMap()
    }

/**
 * "Translated from Spanish", or "Translated" without a language; "Translating…" while it is on its way; "Summary by
 * Telegram" and "Summarizing…" for a summary. The language is named in [locale], the screen's.
 */
internal fun translationLabel(
    resources: Resources,
    translation: BubbleTranslation,
    locale: Locale,
): String =
    when (translation) {
        BubbleTranslation.Translating -> {
            resources.getString(R.string.translation_translating)
        }

        is BubbleTranslation.Shown -> {
            translation.fromLanguage?.let { resources.getString(R.string.translation_from, languageName(it, locale)) }
                ?: resources.getString(R.string.translation_translated)
        }

        BubbleTranslation.Summarizing -> {
            resources.getString(R.string.summary_summarizing)
        }

        is BubbleTranslation.Summary -> {
            resources.getString(R.string.summary_by_telegram)
        }
    }

/** The name of language [languageTag] in [locale] ("Spanish", "Brazilian Portuguese" stays "Portuguese"). */
internal fun languageName(
    languageTag: String,
    locale: Locale,
): String =
    Locale
        .forLanguageTag(languageTag)
        .getDisplayLanguage(locale)
        .ifEmpty { languageTag }
        .replaceFirstChar { it.titlecase(locale) }

/** The snackbar of an error ([ChatEffect.ShowError]) or of message translation ([translationNotice]). */
internal fun failureNotice(
    resources: Resources,
    effect: ChatEffect,
    showErrorDetails: Boolean,
): String =
    when (effect) {
        is TranslationEffect -> {
            translationNotice(resources, effect, showErrorDetails)
        }

        is ChatEffect.ShowError -> {
            val why = errorMessage(resources, effect.error, showErrorDetails)
            when (effect.caption) {
                null -> why
                CaptionPlace.BelowText -> resources.getString(R.string.attach_caption_below_text, why).trim()
                CaptionPlace.BehindEdit -> resources.getString(R.string.attach_caption_behind_edit, why).trim()
            }
        }

        else -> {
            ""
        }
    }

/**
 * The snackbar of [effect]: why Telegram did not translate (a flood wait's time, no network, Telegram Premium), that
 * translation failed where Telegram gave no reason (TDLib's own text in debug builds, [showDetails]), or that the bar
 * was closed.
 */
internal fun translationNotice(
    resources: Resources,
    effect: TranslationEffect,
    showDetails: Boolean,
): String =
    when (effect) {
        is TranslationEffect.Failed -> {
            if (effect.error is DomainError.Unknown && !showDetails) {
                resources.getString(R.string.translation_failed)
            } else {
                errorMessage(resources, effect.error, showDetails)
            }
        }

        TranslationEffect.BarHidden -> {
            resources.getString(R.string.translation_bar_hidden)
        }

        is TranslationEffect.SummaryFailed -> {
            if (effect.error is DomainError.Unknown && !showDetails) {
                resources.getString(R.string.summary_failed)
            } else {
                errorMessage(resources, effect.error, showDetails)
            }
        }
    }

/** "Show original" on a translated bubble, "Show full text" on a summarized one; null on the others. */
internal fun originalTextAction(
    resources: Resources,
    bubble: ChatItem.Bubble,
): Pair<String, ChatEvent>? =
    when (bubble.translation) {
        is BubbleTranslation.Shown -> {
            resources.getString(R.string.message_action_show_original) to TranslationEvent.ShowOriginal(bubble.id)
        }

        is BubbleTranslation.Summary -> {
            resources.getString(R.string.message_action_show_full_text) to SummaryEvent.ShowFullText(bubble.id)
        }

        else -> {
            null
        }
    }
