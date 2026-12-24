package dev.kyralabs.pingogram.core.domain.holiday

import java.time.LocalDate
import java.time.Month
import java.time.MonthDay

/**
 * Whether [date], the day where the user is, falls in the holidays: 24 December to 1 January, both days included, every
 * year (owner decision 2026-12-24). The app's holiday decorations show then only.
 */
fun isHolidaySeason(date: LocalDate): Boolean {
    val day = MonthDay.from(date)
    return day >= FIRST_DAY || day <= LAST_DAY
}

private val FIRST_DAY = MonthDay.of(Month.DECEMBER, 24)
private val LAST_DAY = MonthDay.of(Month.JANUARY, 1)
