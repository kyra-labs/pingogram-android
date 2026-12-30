package dev.kyralabs.pingogram.feature.settings.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateCheck
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownload
import dev.kyralabs.pingogram.core.domain.model.AppUpdateDownloadResult
import dev.kyralabs.pingogram.core.domain.model.AppUpdateInstall
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloads
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import dev.kyralabs.pingogram.feature.settings.ui.AboutViewModel
import dev.kyralabs.pingogram.feature.settings.ui.SettingsTimeFormats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * The Update page (`docs/adr/0056-in-app-updater.md`): looks for an update as it opens, unless a recent check found
 * one already, then follows its download and its installation, each of which the user starts.
 */
@HiltViewModel
class UpdateViewModel
    @Inject
    constructor(
        appInfo: AppInfo,
        private val updates: AppUpdateRepository,
        private val downloads: AppUpdateDownloads,
        private val installer: AppUpdateInstaller,
        proxies: ProxyRepository,
        private val timeFormats: SettingsTimeFormats,
    ) : ViewModel() {
        /** The check by hand: null until it ended, else how. It runs as the page opens. */
        private val check = MutableStateFlow<AppUpdateCheck?>(null)
        private var checking: Job? = null
        private val isAllowed = MutableStateFlow(installer.isAllowed())

        private val releaseNotesUrl = AboutViewModel.releaseNotesUrl(appInfo.versionName)

        private val effectChannel = Channel<UpdateEffect>(Channel.BUFFERED)
        val effects: Flow<UpdateEffect> = effectChannel.receiveAsFlow()

        /** The update with how far it is; null without one. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val found: Flow<UpdateContent.Found?> =
            updates.status.map { it.update }.distinctUntilChanged().flatMapLatest { update ->
                if (update == null) flowOf(null) else steps(update).map { UpdateContent.Found(update, it) }
            }

        private val isProxyOn: Flow<Boolean> =
            proxies.proxies
                .map { saved -> (saved as? Outcome.Success)?.value.orEmpty().any { it.isEnabled } }
                .distinctUntilChanged()

        val uiState: StateFlow<UpdateUiState> =
            combine(updates.status, found, check, isProxyOn) { status, found, check, isProxyOn ->
                UpdateUiState(
                    installedVersion = appInfo.versionName,
                    content = found ?: contentWithout(check),
                    checksDaily = status.checksDaily,
                    lastChecked = status.lastCheckedAt?.let(timeFormats::lastChecked),
                    isProxyOn = isProxyOn,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UpdateUiState(appInfo.versionName))

        init {
            checking =
                viewModelScope.launch {
                    check.value = if (updates.status.first().isFresh()) AppUpdateCheck.Done else updates.check()
                }
        }

        fun onEvent(event: UpdateEvent) {
            when (event) {
                UpdateEvent.Check -> check()
                is UpdateEvent.SetChecksDaily -> viewModelScope.launch { updates.setChecksDaily(event.enabled) }
                UpdateEvent.OpenReleaseNotes -> effectChannel.trySend(UpdateEffect.OpenUrl(releaseNotesUrl))
                UpdateEvent.Download -> withUpdate(downloads::start)
                UpdateEvent.CancelDownload -> withUpdate(downloads::cancel)
                UpdateEvent.Install -> withUpdate(installer::install)
                UpdateEvent.OpenInstaller -> withUpdate(::openInstaller)
                UpdateEvent.Resumed -> isAllowed.value = installer.isAllowed()
            }
        }

        private fun withUpdate(action: (AppUpdate) -> Unit) {
            (uiState.value.content as? UpdateContent.Found)?.let { action(it.update) }
        }

        private fun openInstaller(update: AppUpdate) {
            if (!installer.openInstaller(update)) effectChannel.trySend(UpdateEffect.InstallerNotOpened)
        }

        private fun check() {
            if (checking?.isActive == true) return
            check.value = null
            checking = viewModelScope.launch { check.value = updates.check() }
        }

        /** Whether the update found last is still the newest one, as far as a check a day can tell. */
        private fun AppUpdateStatus.isFresh(): Boolean {
            val checkedAt = lastCheckedAt ?: return false
            return update != null && Duration.between(checkedAt, timeFormats.now()) < FRESH
        }

        private fun contentWithout(check: AppUpdateCheck?): UpdateContent =
            when (check) {
                null -> UpdateContent.Checking
                AppUpdateCheck.Done -> UpdateContent.UpToDate
                AppUpdateCheck.NoConnection -> UpdateContent.CheckFailed(isConnectionLost = true)
                AppUpdateCheck.Failed -> UpdateContent.CheckFailed(isConnectionLost = false)
            }

        private fun steps(update: AppUpdate): Flow<UpdateStep> =
            combine(
                downloads.download(update),
                installer.state,
                installer.isInCall,
                isAllowed,
            ) { download, install, isInCall, isAllowed ->
                when (download) {
                    is AppUpdateDownload.NotStarted -> UpdateStep.Available
                    is AppUpdateDownload.Running -> UpdateStep.Downloading(download.bytes)
                    is AppUpdateDownload.Waiting -> UpdateStep.Waiting(download.bytes)
                    is AppUpdateDownload.Failed -> UpdateStep.Failed(download.reason.toProblem(), download.bytes)
                    is AppUpdateDownload.Ready -> installStep(install, isInCall, isAllowed, download.bytes)
                }
            }.distinctUntilChanged()

        private fun installStep(
            install: AppUpdateInstall,
            isInCall: Boolean,
            isAllowed: Boolean,
            bytes: Long,
        ): UpdateStep =
            when {
                install == AppUpdateInstall.Installing -> UpdateStep.Installing

                !isAllowed -> UpdateStep.NotAllowed

                // Android's own installer would end the call too.
                isInCall -> UpdateStep.Ready(isInCall = true)

                install == AppUpdateInstall.Failed -> UpdateStep.Failed(UpdateProblem.NotInstalled, bytes)

                else -> UpdateStep.Ready(isInCall = false)
            }

        private fun AppUpdateDownloadResult.toProblem(): UpdateProblem =
            when (this) {
                AppUpdateDownloadResult.NoRoom -> UpdateProblem.NoRoom

                AppUpdateDownloadResult.NotGenuine -> UpdateProblem.NotGenuine

                // "Ready" and "offline" are no failures (AppUpdateDownload.Failed).
                AppUpdateDownloadResult.NoConnection,
                AppUpdateDownloadResult.Offline,
                AppUpdateDownloadResult.Ready,
                -> UpdateProblem.NoConnection
            }

        private companion object {
            const val STOP_TIMEOUT = 5_000L

            /** As often as the daily check. */
            val FRESH: Duration = Duration.ofDays(1)
        }
    }

private fun SettingsTimeFormats.lastChecked(at: Instant): LastChecked {
    val formatter = formatter()
    val now = now()
    return LastChecked(
        text = formatter.until(at.epochSecond, now),
        isToday = at.day(formatter.zone) == now.day(formatter.zone),
    )
}

private fun Instant.day(zone: ZoneId) = atZone(zone).toLocalDate()
