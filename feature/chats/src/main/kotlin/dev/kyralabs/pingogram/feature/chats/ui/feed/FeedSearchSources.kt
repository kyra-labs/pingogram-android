package dev.kyralabs.pingogram.feature.chats.ui.feed

import dev.kyralabs.pingogram.core.domain.model.BasicGroup
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import javax.inject.Inject

/**
 * What [FeedSearchViewModel] reads besides the search itself: the people and groups its rows name ([people]), and the
 * locked channels it leaves out until the passcode opens them ([hiddenChannels], `docs/adr/0029-locked-chats.md`).
 */
class FeedSearchSources
    @Inject
    constructor(
        userRepository: UserRepository,
        groupRepository: GroupRepository,
        chatLock: ChatLockRepository,
    ) {
        internal val people: Flow<FeedSearchPeople> =
            combine(
                userRepository.users,
                groupRepository.supergroups,
                groupRepository.basicGroups,
                userRepository.myUserId,
                ::FeedSearchPeople,
            )

        internal val hiddenChannels: Flow<Set<Long>> = chatLock.hiddenChatIds.filterNotNull()
    }

/** The people and groups Feed search's rows name, and the user's own id. */
internal class FeedSearchPeople(
    val users: ImmutableMap<Long, User>,
    val supergroups: ImmutableMap<Long, Supergroup>,
    val basicGroups: ImmutableMap<Long, BasicGroup>,
    val myUserId: Long?,
)
