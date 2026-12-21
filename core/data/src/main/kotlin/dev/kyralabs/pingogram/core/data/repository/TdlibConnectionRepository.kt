package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toConnectionStatus
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import dev.kyralabs.pingogram.core.domain.repository.ConnectionRepository
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import javax.inject.Inject

/**
 * [ConnectionRepository] on TDLib's connection state. TDLib says nothing of a proxy once connected through it, so
 * [throughProxy] also asks the account's [ProxyRepository] whether one is enabled: read once TDLib has opened, and
 * again after every change made through it, which is how every proxy is turned on or off.
 */
@AccountScoped
class TdlibConnectionRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        private val proxies: ProxyRepository,
    ) : ConnectionRepository {
        override val connectionStatus: Flow<ConnectionStatus> = client.connectionState.map { it.toConnectionStatus() }

        override val throughProxy: Flow<Boolean> =
            combine(
                connectionStatus,
                // False until TDLib has answered, so nothing waits for it.
                flow {
                    client.awaitOpened()
                    emitAll(proxies.proxies)
                }.map { saved -> (saved as? Outcome.Success)?.value?.any { it.isEnabled } == true }
                    .onStart { emit(false) },
            ) { status, enabled -> enabled || status == ConnectionStatus.ConnectingToProxy }
                .distinctUntilChanged()
    }
