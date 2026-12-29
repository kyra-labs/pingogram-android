package dev.kyralabs.pingogram.core.data.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.kyralabs.pingogram.core.common.WallClock
import dev.kyralabs.pingogram.core.datastore.DataStoreAppUpdateStore
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateDownloader
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateInstaller
import dev.kyralabs.pingogram.core.domain.repository.AppUpdateRepository
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.NetworkRepository
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Makes the in-app updater's parts (`docs/adr/0056-in-app-updater.md`) by hand. `:app` creates it only in a build that
 * updates itself: R8 then leaves it and all it makes out of the others, which a binding of Hilt's would keep.
 *
 * @param feed where `update.json` and the APKs are, for a test build; empty for GitHub.
 */
class AppUpdater(
    private val context: Context,
    private val appInfo: AppInfo,
    private val network: NetworkRepository,
    private val io: CoroutineDispatcher,
    feed: String,
) {
    private val addresses = UpdateAddresses(feed)
    private val http = UpdateHttp(addresses)
    private val files = UpdateFiles(File(context.noBackupFilesDir, UpdateFiles.FOLDER))

    /** @param keepOnly deletes what was downloaded of every version but this one. */
    fun repository(
        settings: DataStore<Preferences>,
        clock: WallClock,
        demo: DemoRepository,
        proxies: () -> ProxyRepository,
        keepOnly: suspend (AppUpdate?) -> Unit,
    ): AppUpdateRepository =
        GitHubAppUpdateRepository(
            build =
                InstalledBuild(
                    versionCode = appInfo.versionCode,
                    flavor = appInfo.flavor,
                    sdk = Build.VERSION.SDK_INT,
                    abis = Build.SUPPORTED_ABIS.toList(),
                ),
            conditions = UpdateConditions(appInfo, demo, network, proxies),
            feed = UpdateFeed(addresses, http, io),
            store = DataStoreAppUpdateStore(settings),
            clock = clock,
            io = io,
            keepOnly = keepOnly,
        )

    fun downloader(): AppUpdateDownloader =
        HttpUpdateDownloader(
            transfer = UpdateTransfer(addresses, http, files),
            files = files,
            isGenuine = UpdateVerifier(ApkReader(context))::isGenuine,
            network = network,
            io = io,
        )

    /**
     * @param answers the broadcast Android answers with; its receiver hands it to [UpdateInstallAnswers].
     * @param openFile opens an APK in Android's own installer; false when nothing can.
     */
    fun installer(
        answers: Intent,
        scope: CoroutineScope,
        isInCall: Flow<Boolean>,
        openFile: (File) -> Boolean,
    ): AppUpdateInstaller = SessionUpdateInstaller(context, files, answers, scope, isInCall, openFile)
}
