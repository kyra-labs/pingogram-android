package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import kotlinx.coroutines.flow.Flow

interface ConnectionRepository {
    /** The current status first, then every change. */
    val connectionStatus: Flow<ConnectionStatus>

    /**
     * Whether Telegram is reached through a proxy the user turned on, connected or still connecting through it: false
     * first, until the proxies are read, then every change.
     */
    val throughProxy: Flow<Boolean>
}
