package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.domain.repository.HolidaySnowRepository
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

/** [HolidaySnowRepository] in memory; it never snowed at first. With [saves] off, no day is saved. */
class FakeHolidaySnowRepository : HolidaySnowRepository {
    override val lastFell = MutableStateFlow<LocalDate?>(null)

    var saves = true

    override suspend fun setLastFell(day: LocalDate) {
        if (saves) lastFell.value = day
    }
}
