package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.ForumTopic
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.repository.ForumTopicRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the forums' rows show of their topics, a part of [ChatListViewModel]: the topics with unread messages, which
 * their badges count instead of the messages, and the newest topics, which they name on a line of their own (owner
 * decisions 2026-11-15). td_api.tl gives a chat neither, so they come from the forum's own topics
 * ([ForumTopicRepository.recentTopics]), loaded only for the forums the list has shown ([onShown]), as Telegram's apps
 * load them (`docs/PERFORMANCE.md` §3): a forum far down the list asks TDLib for nothing. A forum the list showed once
 * keeps its topics while it is in the list, so they do not change as it scrolls back.
 */
internal class ForumRowTopics(
    private val repository: ForumTopicRepository?,
    private val groupRepository: GroupRepository,
) {
    /** The chats the list has shown, by id. */
    private val shown = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    /** The list shows the rows of chats [chatIds]. */
    fun onShown(chatIds: Set<Long>) {
        shown.update { seen -> if (seen.containsAll(chatIds)) seen else seen.addingAll(chatIds) }
    }

    /**
     * The topics of the forums among [chats] that the list showed, by chat id, those loaded so far; none at first, so
     * the list's first content never waits for them.
     */
    fun of(chats: Flow<List<Chat>>): Flow<Map<Long, ForumRowSummary>> {
        val repository = repository ?: return flowOf(emptyMap())
        // The shown forums' unread messages, which say how many of their topics to load.
        val unreadMessages = MutableStateFlow<Map<Long, Int>>(emptyMap())
        val forums =
            combine(chats, groupRepository.supergroups, shown) { list, supergroups, seen ->
                list
                    .filter { it.id in seen && it.isForum(supergroups) }
                    .associate { it.id to it.unreadCount }
            }.onEach { unreadMessages.value = it }
                .map { it.keys }
                .distinctUntilChanged()
        return channelFlow {
            val summaries = MutableStateFlow<Map<Long, ForumRowSummary>>(emptyMap())
            launch { summaries.collect { send(it) } }
            // Each forum keeps its one observation while it stays: a forum coming on screen starts its own and stops
            // no other, whose topics TDLib would otherwise load again and the rows show anew.
            val observations = HashMap<Long, Job>()
            forums.collect { shownForums ->
                (observations.keys - shownForums).forEach { id ->
                    observations.remove(id)?.cancel()
                    summaries.update { it - id }
                }
                (shownForums - observations.keys).forEach { id ->
                    observations[id] =
                        launch {
                            repository
                                .recentTopics(id, unreadMessages.map { it[id] ?: 0 })
                                .map { topics -> topics?.toSummary() }
                                .distinctUntilChanged()
                                .collect { summary ->
                                    summaries.update { if (summary == null) it - id else it + (id to summary) }
                                }
                        }
                }
            }
        }.onStart { emit(emptyMap()) }
            .distinctUntilChanged()
    }
}

/**
 * What a forum's row shows of its topics: how many have unread messages ([unreadTopicCount]), and the newest ones it
 * names ([topics], at most [SHOWN_TOPICS], which a line holds at most).
 */
internal data class ForumRowSummary(
    val unreadTopicCount: Int,
    val topics: ImmutableList<RowTopic>,
)

private fun List<ForumTopic>.toSummary() =
    ForumRowSummary(
        unreadTopicCount = count { it.unreadCount > 0 },
        topics =
            take(SHOWN_TOPICS)
                .map { topic ->
                    RowTopic(
                        id = topic.id,
                        name = topic.name,
                        color = topic.icon.color.takeUnless { topic.isGeneral },
                        isUnread = topic.unreadCount > 0,
                    )
                }.toImmutableList(),
    )

/** The most topics a forum's row names: more never fit its line. */
private const val SHOWN_TOPICS = 5

private fun Chat.isForum(supergroups: Map<Long, Supergroup>): Boolean =
    (type as? ChatType.Supergroup)?.let { supergroups[it.supergroupId]?.isForum } == true
