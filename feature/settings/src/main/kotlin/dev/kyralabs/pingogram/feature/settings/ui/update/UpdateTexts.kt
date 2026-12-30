package dev.kyralabs.pingogram.feature.settings.ui.update

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.feature.settings.R
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "54 MB · January 5", or the size alone when the release names no date. */
@Composable
internal fun sizeAndDate(update: AppUpdate): String {
    val size = stringResource(R.string.settings_update_size, megabytes(update.file.size, locale()))
    val date = update.date?.let { dayAndMonth(it, locale()) } ?: return size
    return stringResource(R.string.settings_update_parts, size, date)
}

/** "31 of 54 MB". */
@Composable
internal fun megabytesOf(
    bytes: Long,
    size: Long,
): String = stringResource(R.string.settings_update_progress, megabytes(bytes, locale()), megabytes(size, locale()))

/** Whole megabytes of [bytes] as Android counts them, 1000 kilobytes each. */
internal fun megabytes(
    bytes: Long,
    locale: Locale,
): String = NumberFormat.getIntegerInstance(locale).format(bytes / MEGABYTE)

/** The free space an update of [size] bytes needs while [bytes] of it are there: the rest and Android's copy. */
@Composable
internal fun megabytesNeeded(
    size: Long,
    bytes: Long,
): String = megabytes(size * 2 - bytes + MEGABYTE - 1, locale())

private fun dayAndMonth(
    date: LocalDate,
    locale: Locale,
): String = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale).format(date)

@Composable
private fun locale(): Locale = LocalLocale.current.platformLocale

private const val MEGABYTE = 1_000_000L
