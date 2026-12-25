package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import dev.kyralabs.pingogram.core.ui.text.clockText
import java.util.Locale

/**
 * The time left of a slow mode's wait, short enough for the round button: `m:ss` under ten minutes, above that whole
 * minutes or hours rounded up in the language's narrow form ("15m", "1h"), so it never promises too little.
 */
internal fun sendWaitText(
    seconds: Long,
    locale: Locale,
): String {
    if (seconds < LONG_WAIT_SECONDS) return clockText(seconds, locale)
    val minutes = (seconds + MINUTE - 1) / MINUTE
    val measure =
        if (minutes <
            MINUTE
        ) {
            Measure(minutes, MeasureUnit.MINUTE)
        } else {
            Measure((minutes + MINUTE - 1) / MINUTE, MeasureUnit.HOUR)
        }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.NARROW).format(measure)
}

/** From here up the seconds are left out: ten minutes. */
private const val LONG_WAIT_SECONDS = 600L

/** Seconds in a minute, and minutes in an hour. */
private const val MINUTE = 60L
