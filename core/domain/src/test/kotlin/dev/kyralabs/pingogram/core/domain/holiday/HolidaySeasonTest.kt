package dev.kyralabs.pingogram.core.domain.holiday

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** The holidays ([isHolidaySeason]): 24 December to 1 January, both days included, in any year. */
class HolidaySeasonTest {
    @Test
    fun `the season starts on 24 December`() {
        assertEquals(false, isHolidaySeason(LocalDate.of(2026, 12, 23)))
        assertEquals(true, isHolidaySeason(LocalDate.of(2026, 12, 24)))
    }

    @Test
    fun `the season ends after 1 January`() {
        assertEquals(true, isHolidaySeason(LocalDate.of(2027, 1, 1)))
        assertEquals(false, isHolidaySeason(LocalDate.of(2027, 1, 2)))
    }

    @Test
    fun `the season is nine days long, every year`() {
        for (year in listOf(2024, 2026, 2031)) {
            val start = LocalDate.of(year, 7, 1)
            val days = start.datesUntil(start.plusYears(1)).filter(::isHolidaySeason).toList()

            assertEquals((24..31).map { LocalDate.of(year, 12, it) } + LocalDate.of(year + 1, 1, 1), days)
        }
    }
}
