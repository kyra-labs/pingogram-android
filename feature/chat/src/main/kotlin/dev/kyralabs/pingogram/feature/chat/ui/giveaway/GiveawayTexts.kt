package dev.kyralabs.pingogram.feature.chat.ui.giveaway

import android.content.res.Resources
import android.icu.text.DateFormat
import android.icu.text.ListFormatter
import android.icu.util.TimeZone
import androidx.annotation.StringRes
import dev.kyralabs.pingogram.core.domain.model.GiveawayParameters
import dev.kyralabs.pingogram.core.domain.model.GiveawayPrize
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.regionName
import java.text.NumberFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale

// How giveaways are worded, for the bubbles, the details sheet and screen readers alike.

/**
 * [epochSeconds] (Unix time) as a date and time in [zone]: the platform's best pattern for the abbreviated month, the
 * day, the year and the time in [locale]'s clock, from ICU's data rather than the JDK's, so it reads the same on every
 * device and build machine.
 */
internal fun giveawayDateText(
    epochSeconds: Long,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val format = DateFormat.getInstanceForSkeleton(DATE_TIME_SKELETON, locale)
    format.timeZone = TimeZone.getTimeZone(zone.id)
    return format.format(Date(epochSeconds * MILLIS_PER_SECOND))
}

/** The year, the abbreviated month and the day, and the hour in the locale's clock with its minutes. */
private const val DATE_TIME_SKELETON = "yMMMdjm"

private const val MILLIS_PER_SECOND = 1_000L

/** The names of the countries of ISO 3166-1 alpha-2 [codes], as one list in [locale] ("Germany, India and Peru"). */
internal fun countriesText(
    codes: List<String>,
    locale: Locale,
): String = ListFormatter.getInstance(locale).format(codes.map { regionName(it, locale) })

/** [count] with the digits of [locale]. */
internal fun giveawayNumber(
    count: Long,
    locale: Locale,
): String = NumberFormat.getIntegerInstance(locale).format(count)

/** A count of Telegram Stars as a plural's quantity, which the plural rules take as an Int. */
internal fun Long.toPluralCount(): Int = coerceIn(0, Int.MAX_VALUE.toLong()).toInt()

/** Who takes part, of the one channel or the several channels the giveaway is for: all their subscribers or new ones. */
@StringRes
internal fun GiveawayParameters.whoText(): Int =
    if (chatIds.size == 1) {
        if (onlyNewMembers) R.string.giveaway_who_new_channel else R.string.giveaway_who_all_channel
    } else {
        if (onlyNewMembers) R.string.giveaway_who_new_channels else R.string.giveaway_who_all_channels
    }

/** The prize as a phrase: "Telegram Premium for 3 months", "500 Telegram Stars". */
internal fun Resources.prizeText(
    prize: GiveawayPrize,
    locale: Locale,
): String =
    when (prize) {
        is GiveawayPrize.Premium -> {
            getString(
                R.string.giveaway_premium_for,
                getQuantityString(R.plurals.giveaway_premium_months, prize.monthCount, prize.monthCount),
            )
        }

        is GiveawayPrize.Stars -> {
            getQuantityString(
                R.plurals.giveaway_stars_amount,
                prize.starCount.toPluralCount(),
                giveawayNumber(prize.starCount, locale),
            )
        }
    }

/** "3 people won Telegram Premium for 3 months". */
internal fun Resources.winnersWonText(
    winnerCount: Int,
    prize: GiveawayPrize,
    locale: Locale,
): String = getQuantityString(R.plurals.giveaway_winners_won, winnerCount, winnerCount, prizeText(prize, locale))
