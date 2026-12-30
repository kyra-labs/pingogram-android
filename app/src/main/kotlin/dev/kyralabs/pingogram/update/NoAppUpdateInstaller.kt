package dev.kyralabs.pingogram.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.model.AppUpdateInstall
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/** The installer of a build that does not update itself ([NoAppUpdates]): nothing reaches it. */
internal object NoAppUpdateInstaller : AppUpdateInstaller {
    override val state: StateFlow<AppUpdateInstall> = MutableStateFlow(AppUpdateInstall.Idle)
    override val isInCall: Flow<Boolean> = flowOf(false)

    override fun isAllowed(): Boolean = false

    override fun install(update: AppUpdate) = Unit

    override fun openInstaller(update: AppUpdate): Boolean = false
}
