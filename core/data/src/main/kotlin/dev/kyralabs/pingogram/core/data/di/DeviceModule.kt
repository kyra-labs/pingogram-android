package dev.kyralabs.pingogram.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.data.account.AccountsSignedInUsers
import dev.kyralabs.pingogram.core.data.account.SignedInUsers
import dev.kyralabs.pingogram.core.data.backup.AndroidBackupDocuments
import dev.kyralabs.pingogram.core.data.backup.AndroidBackupKeyStore
import dev.kyralabs.pingogram.core.data.backup.BackupDocuments
import dev.kyralabs.pingogram.core.data.backup.BackupKeyStore
import dev.kyralabs.pingogram.core.data.backup.DocumentBackupFolderRepository
import dev.kyralabs.pingogram.core.data.backup.KeystoreAutomaticBackupRepository
import dev.kyralabs.pingogram.core.data.backup.LocalBackupRepository
import dev.kyralabs.pingogram.core.data.emoji.AndroidEmojiCatalogRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidBatterySaverRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidDeviceContactsRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidDeviceLanguageDetector
import dev.kyralabs.pingogram.core.data.repository.AndroidDeviceLocationRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidDeviceTextFinder
import dev.kyralabs.pingogram.core.data.repository.AndroidNetworkRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidPickedPhotoRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidPickedSongRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidPictureFiles
import dev.kyralabs.pingogram.core.data.repository.AndroidSharedStorageRepository
import dev.kyralabs.pingogram.core.data.repository.AndroidWebViewSupportRepository
import dev.kyralabs.pingogram.core.data.repository.DefaultAccountGraphs
import dev.kyralabs.pingogram.core.data.repository.DefaultAppLockRepository
import dev.kyralabs.pingogram.core.data.repository.DefaultAutoDownloadPolicy
import dev.kyralabs.pingogram.core.data.repository.DefaultDemoRepository
import dev.kyralabs.pingogram.core.data.repository.DefaultDeviceAccountsRepository
import dev.kyralabs.pingogram.core.data.repository.DefaultDevicePushRepository
import dev.kyralabs.pingogram.core.data.repository.DefaultPowerSavingPolicy
import dev.kyralabs.pingogram.core.data.repository.DocumentDownloadsFolderRepository
import dev.kyralabs.pingogram.core.data.repository.FilePhotoDrawingRepository
import dev.kyralabs.pingogram.core.data.repository.InMemoryShownChatListRepository
import dev.kyralabs.pingogram.core.data.transcription.AndroidVoiceTranscriber
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.AppLockRepository
import dev.kyralabs.pingogram.core.domain.repository.AutoDownloadPolicy
import dev.kyralabs.pingogram.core.domain.repository.AutomaticBackupRepository
import dev.kyralabs.pingogram.core.domain.repository.BackupFolderRepository
import dev.kyralabs.pingogram.core.domain.repository.BackupRepository
import dev.kyralabs.pingogram.core.domain.repository.BatterySaverRepository
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceAccountsRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceContactsRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceLanguageDetector
import dev.kyralabs.pingogram.core.domain.repository.DeviceLocationRepository
import dev.kyralabs.pingogram.core.domain.repository.DevicePushRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceTextFinder
import dev.kyralabs.pingogram.core.domain.repository.DownloadsFolderRepository
import dev.kyralabs.pingogram.core.domain.repository.EmojiCatalogRepository
import dev.kyralabs.pingogram.core.domain.repository.NetworkRepository
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import dev.kyralabs.pingogram.core.domain.repository.PickedPhotoRepository
import dev.kyralabs.pingogram.core.domain.repository.PickedSongRepository
import dev.kyralabs.pingogram.core.domain.repository.PictureFiles
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import dev.kyralabs.pingogram.core.domain.repository.SharedStorageRepository
import dev.kyralabs.pingogram.core.domain.repository.ShownChatListRepository
import dev.kyralabs.pingogram.core.domain.repository.VoiceTranscriber
import dev.kyralabs.pingogram.core.domain.repository.WebViewSupportRepository

/**
 * What belongs to the device rather than to an account (`docs/adr/0031-multiple-accounts.md`): the network, Battery
 * Saver, the phone's contacts and location, shared storage, the emoji the fonts draw, the passcode lock. One instance
 * for every account.
 */
@Suppress("TooManyFunctions")
@Module
@InstallIn(SingletonComponent::class)
interface DeviceModule {
    /** The passcode lock is the app's: one for every account. */
    @Binds
    fun appLockRepository(repository: DefaultAppLockRepository): AppLockRepository

    @Binds
    fun deviceAccountsRepository(repository: DefaultDeviceAccountsRepository): DeviceAccountsRepository

    @Binds
    fun accountGraphs(graphs: DefaultAccountGraphs): AccountGraphs

    /** Backups hold the settings and every account (docs/adr/0039): one for the device. */
    @Binds
    fun backupRepository(repository: LocalBackupRepository): BackupRepository

    @Binds
    fun backupDocuments(documents: AndroidBackupDocuments): BackupDocuments

    @Binds
    fun backupFolderRepository(repository: DocumentBackupFolderRepository): BackupFolderRepository

    @Binds
    fun backupKeyStore(keys: AndroidBackupKeyStore): BackupKeyStore

    @Binds
    fun automaticBackupRepository(repository: KeystoreAutomaticBackupRepository): AutomaticBackupRepository

    /** The demo is the device's: it shows instead of the accounts while it is on (docs/adr/0034). */
    @Binds
    fun demoRepository(repository: DefaultDemoRepository): DemoRepository

    @Binds
    fun devicePushRepository(repository: DefaultDevicePushRepository): DevicePushRepository

    @Binds
    fun signedInUsers(users: AccountsSignedInUsers): SignedInUsers

    @Binds
    fun deviceContactsRepository(repository: AndroidDeviceContactsRepository): DeviceContactsRepository

    @Binds
    fun pickedPhotoRepository(repository: AndroidPickedPhotoRepository): PickedPhotoRepository

    /** A photo editor's long drawing is the device's, as the editor's saved state is (docs/adr/0054). */
    @Binds
    fun photoDrawingRepository(repository: FilePhotoDrawingRepository): PhotoDrawingRepository

    @Binds
    fun pickedSongRepository(repository: AndroidPickedSongRepository): PickedSongRepository

    @Binds
    fun pictureFiles(files: AndroidPictureFiles): PictureFiles

    @Binds
    fun sharedStorageRepository(repository: AndroidSharedStorageRepository): SharedStorageRepository

    @Binds
    fun downloadsFolderRepository(repository: DocumentDownloadsFolderRepository): DownloadsFolderRepository

    @Binds
    fun deviceLocationRepository(repository: AndroidDeviceLocationRepository): DeviceLocationRepository

    @Binds
    fun webViewSupportRepository(repository: AndroidWebViewSupportRepository): WebViewSupportRepository

    @Binds
    fun emojiCatalogRepository(repository: AndroidEmojiCatalogRepository): EmojiCatalogRepository

    @Binds
    fun networkRepository(repository: AndroidNetworkRepository): NetworkRepository

    @Binds
    fun autoDownloadPolicy(policy: DefaultAutoDownloadPolicy): AutoDownloadPolicy

    @Binds
    fun batterySaverRepository(repository: AndroidBatterySaverRepository): BatterySaverRepository

    @Binds
    fun powerSavingPolicy(policy: DefaultPowerSavingPolicy): PowerSavingPolicy

    @Binds
    fun deviceLanguageDetector(detector: AndroidDeviceLanguageDetector): DeviceLanguageDetector

    @Binds
    fun deviceTextFinder(finder: AndroidDeviceTextFinder): DeviceTextFinder

    @Binds
    fun voiceTranscriber(transcriber: AndroidVoiceTranscriber): VoiceTranscriber

    /** The Chats tab's shown list is the app's, whichever account shows. */
    @Binds
    fun shownChatListRepository(repository: InMemoryShownChatListRepository): ShownChatListRepository
}
