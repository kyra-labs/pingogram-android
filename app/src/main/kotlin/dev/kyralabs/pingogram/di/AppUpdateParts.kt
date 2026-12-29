package dev.kyralabs.pingogram.di

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.BuildConfig
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.data.update.AppUpdater
import dev.kyralabs.pingogram.core.datastore.AppUpdateStoreFactory
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.NetworkRepository
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Inject
import javax.inject.Provider

/** What every part of the in-app updater needs ([AppUpdateModule]). */
class AppUpdateParts
    @Inject
    constructor(
        @param:ApplicationContext val context: Context,
        val network: Provider<NetworkRepository>,
        private val appInfo: AppInfo,
        @param:Dispatcher(PingogramDispatchers.IO) private val io: CoroutineDispatcher,
    ) {
        fun updater() = AppUpdater(context, appInfo, network::get, io, feed = BuildConfig.UPDATE_FEED)
    }

/** What only the check for updates needs ([AppUpdateModule]). */
class AppUpdateCheckParts
    @Inject
    constructor(
        private val stores: AppUpdateStoreFactory,
        private val clock: WallClock,
        private val demo: DemoRepository,
        private val proxies: Provider<ProxyRepository>,
    ) {
        /** @param keepOnly as [AppUpdater.repository]'s. */
        fun repository(
            updater: AppUpdater,
            keepOnly: suspend (AppUpdate?) -> Unit,
        ): AppUpdateRepository = updater.repository(stores.create(), clock, demo, proxies::get, keepOnly)
    }
