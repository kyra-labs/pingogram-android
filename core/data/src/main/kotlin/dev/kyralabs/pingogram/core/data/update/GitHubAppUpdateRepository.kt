package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.datastore.AppUpdateRecord
import dev.kyralabs.pingogram.core.datastore.DataStoreAppUpdateStore
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateCheck
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [AppUpdateRepository] on the releases of Pingogram's repository: [feed] asks, [store] remembers for [build], and
 * [keepOnly] deletes what was downloaded of any other release than the one a check found.
 */
internal class GitHubAppUpdateRepository(
    private val build: InstalledBuild,
    private val conditions: UpdateConditions,
    private val feed: UpdateFeed,
    private val store: DataStoreAppUpdateStore,
    private val clock: WallClock,
    private val io: CoroutineDispatcher,
    private val keepOnly: suspend (AppUpdate?) -> Unit = {},
) : AppUpdateRepository {
    private val checking = Mutex()

    override val isActive: Flow<Boolean> = conditions.isActive

    @OptIn(ExperimentalCoroutinesApi::class)
    override val status: Flow<AppUpdateStatus> =
        isActive
            .flatMapLatest { if (it) store.record.map { record -> record.toStatus() } else flowOf(AppUpdateStatus()) }
            .distinctUntilChanged()
            // A view model collects on the main thread, and the stored release is parsed for every status.
            .flowOn(io)

    override suspend fun setChecksDaily(enabled: Boolean): Outcome<Unit> = store.setChecksDaily(enabled)

    override suspend fun check(): AppUpdateCheck = checking.withLock { ask() }

    override suspend fun checkIfDue() {
        // A check that is running already is the one that is due.
        if (!checking.tryLock()) return
        try {
            val isDue = UpdateSchedule.isCheckDue(store.record.first(), clock.now())
            if (isDue && conditions.isActive.first() && conditions.allowOwnCheck()) ask()
        } finally {
            checking.unlock()
        }
    }

    override suspend fun hideCard() {
        val update = withContext(io) { store.record.first().update() } ?: return
        store.hideCard(update.versionCode, UpdateSchedule.hiddenUntil(clock.now()))
    }

    private suspend fun ask(): AppUpdateCheck =
        when (val answer = feed.newestRelease()) {
            is UpdateFeedAnswer.Release -> save(answer.manifest)
            UpdateFeedAnswer.NoConnection -> failed(AppUpdateCheck.NoConnection)
            UpdateFeedAnswer.Unusable -> failed(AppUpdateCheck.Failed)
        }

    private suspend fun save(release: UpdateManifest): AppUpdateCheck {
        val isNewer = release.isNewerFor(build)
        val update = if (isNewer) release.updateFor(build) else null
        // A newer release without this build's file is no "up to date".
        if (isNewer && update == null) return failed(AppUpdateCheck.Failed)
        val saved = store.saveCheck(clock.now(), update?.let { release.toStoredJson(build) })
        if (saved is Outcome.Success) keepOnly(update)
        return if (saved is Outcome.Success) AppUpdateCheck.Done else AppUpdateCheck.Failed
    }

    private suspend fun failed(result: AppUpdateCheck): AppUpdateCheck {
        store.saveFailure(clock.now())
        return result
    }

    private fun AppUpdateRecord.toStatus(): AppUpdateStatus {
        val update = update()
        val isHidden =
            update == null || !checksDaily || UpdateSchedule.isCardHidden(this, update.versionCode, clock.now())
        return AppUpdateStatus(checksDaily, lastCheckedAt, update, showsCard = !isHidden)
    }

    /** The release found last, unless it was installed since. */
    private fun AppUpdateRecord.update(): AppUpdate? =
        release?.let(UpdateManifestParser::parse)?.takeIf { it.isNewerFor(build) }?.updateFor(build)
}
