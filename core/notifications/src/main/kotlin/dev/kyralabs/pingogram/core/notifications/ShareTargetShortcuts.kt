package dev.kyralabs.pingogram.core.notifications

import androidx.core.app.Person
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.BasicGroup
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.core.domain.model.WriteAccess
import dev.kyralabs.pingogram.core.domain.model.writeAccess
import dev.kyralabs.pingogram.core.domain.repository.AccountGraph
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.domain.repository.AuthRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.DirectShareRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.NotesAndNamesRepository
import dev.kyralabs.pingogram.core.domain.repository.NotesLocalChatNamesRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.domain.repository.shownName
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The Direct Share targets (`REQUIREMENTS.md` FR-N2): the [MAX_TARGETS] most recent chats of the main chat list, in
 * its order (pinned chats first), where the user can send messages, published as conversation shortcuts
 * ([ConversationShortcuts.publishShareTargets]), so the system's share sheet offers them, with their avatars
 * ([AvatarIcons]) and the names given on this phone (`REQUIREMENTS.md` FR-X20) unless a contact's. Saved Messages
 * is left out: it has no avatar of its own there, and the share sheet lists it first. Locked chats are left out too,
 * unlocked or not (`docs/adr/0029-locked-chats.md`). While Privacy and security → "Chats in the share sheet" is off
 * ([DirectShareRepository]), nothing is published, and the share targets already there are withdrawn
 * ([ConversationShortcuts.withdrawShareTargets]) as it turns off and at each start.
 *
 * It follows the chat list while someone is logged in. It works out the targets at once from what it first reads,
 * then again only once the chats, users and groups have stayed as they are for [SETTLE_DELAY] (owner decision
 * 2026-11-20), as a busy account changes them many times a second; and it publishes [PUBLISH_DELAY] after the first
 * [MAX_TARGETS] chats last changed, so a busy chat list rewrites the shortcuts rarely; logging out removes them with
 * every other conversation shortcut (`NotificationRenderer`). Android 11+ only, like the conversation shortcuts.
 *
 * The targets are the shown account's (`docs/adr/0031-multiple-accounts.md`); their shortcut ids carry its slot, so a
 * share to one opens in that account. Switching accounts keeps the process, so it follows the shown account
 * ([ShareTargetAccount]): the account left loses its targets and the other one's are published.
 *
 * `PingogramApplication` calls [start] in every process; it returns at once, all of it running on the application
 * scope.
 */
@Singleton
class ShareTargetShortcuts
    internal constructor(
        private val shown: Flow<ShareTargetAccount>,
        private val directShare: DirectShareRepository,
        private val scope: CoroutineScope,
    ) {
        @Inject
        internal constructor(
            graphs: AccountGraphs,
            directShare: DirectShareRepository,
            avatars: AccountAvatars,
            shortcuts: ConversationShortcutsFactory,
            notesAndNames: NotesAndNamesRepository,
            @ApplicationScope scope: CoroutineScope,
        ) : this(
            shown =
                graphs.shown().map { (account, others) ->
                    ShareTargetAccount(
                        repositories = account.repositories,
                        avatars = avatars.of(account.slot, account.repositories),
                        shortcuts = shortcuts.of(account.slot),
                        localNames =
                            NotesLocalChatNamesRepository(
                                account.repositories.chatNoteRepository(),
                                notesAndNames,
                            ).names,
                        others = others.map(shortcuts::of),
                    )
                },
            directShare = directShare,
            scope = scope,
        )

        /**
         * Starts following the shown account's chat list and the setting; call once per process. One coroutine
         * publishes and withdraws, so turning the setting off or switching accounts cancels a publication on its way.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun start() {
            scope.launch {
                shown
                    .flatMapLatest { account ->
                        flow<suspend () -> Unit> {
                            // The account left keeps no targets beside the shown one's.
                            emit(suspend { account.others.forEach { it.publishShareTargets(emptyList()) } })
                            emitAll(changes(account))
                        }
                    }.collectLatest { change -> change() }
            }
        }

        /** What to do for [account] as its login, the setting and its most recent chats change. */
        @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
        private fun changes(account: ShareTargetAccount): Flow<suspend () -> Unit> =
            combine(
                account.auth.authStep
                    .map { it == AuthStep.Ready }
                    .distinctUntilChanged(),
                directShare.enabled.distinctUntilChanged(),
            ) { ready, offered -> ready to offered }
                .distinctUntilChanged()
                .flatMapLatest { (ready, offered) ->
                    when {
                        // Every account's shortcuts forget what they published.
                        !offered -> {
                            flowOf<suspend () -> Unit>(
                                suspend { (account.others + account.shortcuts).forEach { it.withdrawShareTargets() } },
                            )
                        }

                        ready -> {
                            recentChats(account)
                                .distinctUntilChanged()
                                .debounce(PUBLISH_DELAY)
                                .filter { it.isNotEmpty() }
                                .map<List<Target>, suspend () -> Unit> { targets ->
                                    suspend { publish(account, targets) }
                                }
                        }

                        else -> {
                            emptyFlow()
                        }
                    }
                }

        /** The [MAX_TARGETS] most recent chats the user can write in, once what they depend on settled ([settled]). */
        private fun recentChats(account: ShareTargetAccount): Flow<List<Target>> =
            combine(
                combine(account.chats.chatList(ChatListType.Main), account.chatLock.lockedChatIds) { chats, locked ->
                    if (locked.isEmpty()) chats else chats.filterNot { it.id in locked }
                },
                // Names and icons: profiles, which no one's going online changes.
                combine(account.users.profiles, account.localNames, ::Pair),
                account.users.myUserId,
                account.groups.basicGroups,
                account.groups.supergroups,
            ) { chats, (users, names), me, basicGroups, supergroups ->
                chats to People(users, me, basicGroups, supergroups, names)
            }.settled(SETTLE_DELAY)
                .map { (chats, people) -> targetsOf(chats, people) }

        private suspend fun publish(
            account: ShareTargetAccount,
            targets: List<Target>,
        ) {
            account.shortcuts.publishShareTargets(
                targets.map { target ->
                    ShareTarget(target.chatId, target.key) { shortcutOf(account.avatars, target) }
                },
            )
        }

        private suspend fun shortcutOf(
            avatars: AvatarIcons,
            target: Target,
        ): ChatShortcut {
            val icon = avatars.icon(target.photo, target.chatId, target.title)
            val person =
                target.partner?.let { partner ->
                    Person
                        .Builder()
                        .setKey(USER_KEY + partner.userId)
                        .setName(target.title)
                        .setIcon(icon)
                        .setBot(partner.isBot)
                        .build()
                }
            return ChatShortcut(target.chatId, target.title, icon, person)
        }

        /** What a chat's shortcut needs, compared to publish only when it changed. */
        private data class Target(
            val chatId: Long,
            val title: String,
            val photo: ProfilePhoto?,
            val partner: Partner?,
        ) {
            /** What its shortcut shows, the same in every process: the title, the photo's file and the partner. */
            val key: String
                get() = "$title\u0000${photo?.small?.id}\u0000${partner?.userId}:${partner?.isBot}"

            override fun toString() = "Target(chatId=$chatId, …)"
        }

        /** The other user of a private chat. */
        private data class Partner(
            val userId: Long,
            val isBot: Boolean,
        )

        /** Who the chats' write access depends on. */
        private class People(
            val users: ImmutableMap<Long, User>,
            val myUserId: Long?,
            val basicGroups: ImmutableMap<Long, BasicGroup>,
            val supergroups: ImmutableMap<Long, Supergroup>,
            val localNames: Map<Long, String>,
        )

        private fun targetsOf(
            chats: List<Chat>,
            people: People,
        ): List<Target> =
            chats
                .asSequence()
                .filter { chat -> chat.title.isNotBlank() && !chat.isSavedMessages(people.myUserId) }
                .filter { chat -> chat.writeAccessOf(people) == WriteAccess.Allowed }
                .take(MAX_TARGETS)
                .map { chat ->
                    val partnerId = (chat.type as? ChatType.Private)?.userId
                    val partner =
                        partnerId?.let { Partner(it, isBot = people.users[it]?.type == UserType.Bot) }
                    val isContact = partnerId != null && people.users[partnerId]?.isContact == true
                    Target(chat.id, people.localNames.shownName(chat.id, isContact) ?: chat.title, chat.photo, partner)
                }.toList()

        private fun Chat.writeAccessOf(people: People): WriteAccess {
            val type = type
            val user =
                when (type) {
                    is ChatType.Private -> people.users[type.userId]
                    is ChatType.Secret -> people.users[type.userId]
                    else -> null
                }
            return writeAccess(
                user = user,
                basicGroup = (type as? ChatType.BasicGroup)?.let { people.basicGroups[it.basicGroupId] },
                supergroup = (type as? ChatType.Supergroup)?.let { people.supergroups[it.supergroupId] },
            )
        }

        private fun Chat.isSavedMessages(myUserId: Long?): Boolean =
            myUserId != null && (type as? ChatType.Private)?.userId == myUserId

        internal companion object {
            /** How many chats the system's share sheet is offered: two rows of its targets. */
            const val MAX_TARGETS = 8

            /** How long the chats, users and groups must stay as they are before the targets are worked out again. */
            val SETTLE_DELAY = 2.seconds

            /** How long the most recent chats must stay as they are before their shortcuts are published. */
            val PUBLISH_DELAY = 5.seconds

            private const val USER_KEY = "user:"
        }
    }

/**
 * What the share targets need of the shown account: its repositories, its avatars and shortcuts, its names for chats,
 * and the shortcuts of the device's other accounts ([others]), whose share targets go while this one shows.
 */
@Suppress("LongParameterList") // One per repository.
internal class ShareTargetAccount(
    val auth: AuthRepository,
    val chats: ChatRepository,
    val users: UserRepository,
    val groups: GroupRepository,
    val chatLock: ChatLockRepository,
    val avatars: AvatarIcons,
    val shortcuts: ConversationShortcuts,
    val localNames: Flow<Map<Long, String>> = flowOf(emptyMap()),
    val others: List<ConversationShortcuts> = emptyList(),
) {
    constructor(
        repositories: AccountRepositories,
        avatars: AvatarIcons,
        shortcuts: ConversationShortcuts,
        localNames: Flow<Map<Long, String>>,
        others: List<ConversationShortcuts>,
    ) : this(
        auth = repositories.authRepository(),
        chats = repositories.chatRepository(),
        users = repositories.userRepository(),
        groups = repositories.groupRepository(),
        chatLock = repositories.chatLockRepository(),
        avatars = avatars,
        shortcuts = shortcuts,
        localNames = localNames,
        others = others,
    )
}

/** The shown account and the slots of the device's other accounts, each time either changes. */
private fun AccountGraphs.shown(): Flow<Pair<AccountGraph, Set<Int>>> =
    combine(accounts, activeSlot) { accounts, slot ->
        accounts.firstOrNull { it.slot == slot }?.let { shown -> shown to accounts.mapTo(HashSet()) { it.slot } - slot }
    }.filterNotNull()
        .distinctUntilChanged { old, new ->
            old.first.slot == new.first.slot && old.first.repositories === new.first.repositories &&
                old.second == new.second
        }

/**
 * This flow's first value at once, then each later one only once no other followed it within [delay]: the latest of a
 * burst, after it ended. A new collection starts over, its first value at once again.
 */
@OptIn(FlowPreview::class)
internal fun <T> Flow<T>.settled(delay: Duration): Flow<T> =
    flow {
        var first = true
        emitAll(
            debounce {
                if (first) {
                    first = false
                    Duration.ZERO
                } else {
                    delay
                }
            },
        )
    }
