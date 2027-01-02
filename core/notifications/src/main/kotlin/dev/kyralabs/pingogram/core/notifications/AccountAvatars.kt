package dev.kyralabs.pingogram.core.notifications

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.domain.repository.AppearanceRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Each account's avatars ([AvatarIcons]), drawn from its own files (`docs/adr/0031-multiple-accounts.md`): a file id
 * names another file in each account, so a notification's pictures come from the account it is about, whichever
 * account or demo the screens show. Kept per slot while the same account holds it ([SlotCache]).
 */
@Singleton
internal class AccountAvatars
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val graphs: AccountGraphs,
        private val appearance: AppearanceRepository,
        @param:Dispatcher(IO) private val ioDispatcher: CoroutineDispatcher,
    ) {
        private val bySlot = SlotCache<AccountRepositories, AvatarIcons>()
        private val shown = SlotCache<FileRepository, AvatarIcons>()

        /** The avatars of the account in [slot]; null when it is not on the device. */
        fun of(slot: Int): AvatarIcons? = graphs.repositories(slot)?.let { of(slot, it) }

        /** The avatars of [account], which holds [slot]. */
        fun of(
            slot: Int,
            account: AccountRepositories,
        ): AvatarIcons =
            bySlot.get(slot, account) { AvatarIcons(context, account.fileRepository(), appearance, ioDispatcher) }

        /** The avatars over [files], the files of what the screens show now: for the demo, which holds no slot. */
        fun ofShown(files: FileRepository): AvatarIcons =
            shown.get(0, files) { AvatarIcons(context, files, appearance, ioDispatcher) }
    }
