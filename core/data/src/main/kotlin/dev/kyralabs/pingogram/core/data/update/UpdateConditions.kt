package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.NetworkType
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.NetworkRepository
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Where the updater works, and when it may ask GitHub by itself (`docs/adr/0056-in-app-updater.md`).
 *
 * @param network asked for only when a check is due ([AppUpdater]).
 * @param proxies the active account's proxies, asked for each time, as another account may be active by then.
 */
internal class UpdateConditions(
    private val appInfo: AppInfo,
    private val demo: DemoRepository,
    private val network: () -> NetworkRepository,
    private val proxies: () -> ProxyRepository,
) {
    val isActive: Flow<Boolean> = demo.isDemo.map { isDemo -> !isDemo && !appInfo.isUpdatedByAnotherApp }

    /**
     * Online and without a proxy: the updater's connection does not go through one, so it would show GitHub the
     * address that the user hides. Proxies that cannot be read count as one.
     */
    suspend fun allowOwnCheck(): Boolean {
        if (network().networkStatus.value.type == NetworkType.None) return false
        val saved = proxies().proxies.first()
        return saved is Outcome.Success && saved.value.none { it.isEnabled }
    }
}
