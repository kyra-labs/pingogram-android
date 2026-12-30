package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateCheck
import dev.kyralabs.pingogram.core.domain.model.AppUpdateFile
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNoteKind
import dev.kyralabs.pingogram.core.domain.model.AppUpdateNotes
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate

/** [AppUpdateRepository] in memory: a check answers [onCheck], which may change [status]; the calls are counted. */
class FakeAppUpdateRepository(
    status: AppUpdateStatus = AppUpdateStatus(),
    isActive: Boolean = true,
) : AppUpdateRepository {
    override val isActive = MutableStateFlow(isActive)
    override val status = MutableStateFlow(status)

    var onCheck: suspend () -> AppUpdateCheck = { AppUpdateCheck.Done }
    var checks = 0
        private set
    var dailyChecks = 0
        private set

    override suspend fun setChecksDaily(enabled: Boolean): Outcome<Unit> {
        status.update { it.copy(checksDaily = enabled) }
        return Outcome.Success(Unit)
    }

    override suspend fun check(): AppUpdateCheck {
        checks++
        return onCheck()
    }

    override suspend fun checkIfDue() {
        dailyChecks++
    }

    override suspend fun hideCard() {
        status.update { it.copy(showsCard = false) }
    }
}

/** An update for tests and previews: version 2.10.0 of 5 January, 54 MB, with changes of every kind. */
val sampleAppUpdate: AppUpdate =
    AppUpdate(
        versionName = "2.10.0",
        versionCode = 2_100_000,
        date = LocalDate.of(2027, 1, 5),
        notes =
            persistentListOf(
                AppUpdateNotes(
                    AppUpdateNoteKind.Added,
                    persistentListOf("Swipe a message to reply, in the direction you choose", "Pictures in Settings"),
                ),
                AppUpdateNotes(AppUpdateNoteKind.Changed, persistentListOf("Settings search finds every switch")),
                AppUpdateNotes(AppUpdateNoteKind.Fixed, persistentListOf("Buttons no longer squeeze each other")),
            ),
        file = AppUpdateFile("pingogram-2.10.0-arm64-v8a.apk", size = 54_147_624, sha256 = "0".repeat(64)),
    )
