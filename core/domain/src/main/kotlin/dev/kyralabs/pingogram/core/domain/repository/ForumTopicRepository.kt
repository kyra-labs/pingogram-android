package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ForumTopic
import dev.kyralabs.pingogram.core.domain.model.ForumTopicList
import dev.kyralabs.pingogram.core.domain.model.TopicColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The topics of forum supergroups (`REQUIREMENTS.md` FR-C9), for the forum's topic list and the conversation of a
 * topic, loaded a page at a time and kept up to date with TDLib's updates while someone observes them. Everything is
 * dropped when nobody does any more, and when TDLib closes (logout).
 *
 * While someone observes [topics] or [topic], as the forum's own screens do, the forum counts as open: once all its
 * topics are read, TDLib is told that it is, or its chat would keep an unread count (issue 1587). [recentTopics] tells
 * nothing.
 *
 * It also manages them, for members with the right (td_api.tl `chatAdministratorRights.can_manage_topics`, the
 * creator of a topic for their own, `chatPermissions.can_create_topics` to create): the changes come back through
 * the same updates, so the topics observed follow them. Telegram's refusals map to `DomainError`s:
 * `AdminRightsRequired` without the right, `TitleInvalid` for a name Telegram does not take, `NotFound` for a topic
 * that is gone, `FloodWait`, `Network`, ….
 */
@Suppress("TooManyFunctions") // Reading, counting and one function per change td_api.tl offers.
interface ForumTopicRepository {
    /**
     * The topics of forum [chatId] loaded so far, then every change, for as long as it is collected. Observing loads
     * nothing: [loadMore] loads the pages, so the caller sees every failure.
     */
    fun topics(chatId: Long): Flow<ForumTopicList>

    /**
     * Loads the next page of the forum's topics, the first one when none is loaded; nothing once every topic is.
     * Calls while a page loads share it. TDLib may take minutes to answer, and the page still comes then, also after
     * its callers have left; [isRetry], the user's "Try again", asks for it once more if it takes long. Fails with
     * `DomainError.FloodWait`, … leaving the topics as they were.
     */
    suspend fun loadMore(
        chatId: Long,
        isRetry: Boolean = false,
    ): Outcome<Unit>

    /**
     * The loaded topics of forum [chatId], the newest message first, from which the chat list counts the topics with
     * unread messages and names the newest, as Telegram's apps do, then every change, for as long as it is collected.
     * Collecting it loads the forum's first page of topics, and more until the loaded topics hold the forum's
     * [unreadMessages] (its chat's unread count), up to 500 topics more: unread topics past them are not loaded. Null
     * until the first page is there, and when it cannot be loaded.
     */
    fun recentTopics(
        chatId: Long,
        unreadMessages: Flow<Int>,
    ): Flow<List<ForumTopic>?>

    /**
     * Topic [topicId] of forum [chatId], then every change, for as long as it is collected: from the loaded topics, or
     * fetched from TDLib (`getForumTopic`) when it is not loaded. Null while it is on its way, and when it cannot be
     * fetched (deleted, no access, offline).
     */
    fun topic(
        chatId: Long,
        topicId: Int,
    ): Flow<ForumTopic?>

    /**
     * As [topic], with why it could not be fetched: `DomainError.NotFound` for one that is gone, `DomainError.Network`
     * where no answer came. Nothing while it is on its way.
     */
    fun topicOrError(
        chatId: Long,
        topicId: Int,
    ): Flow<Outcome<ForumTopic>> =
        topic(chatId, topicId).map { topic ->
            if (topic == null) Outcome.Failure(DomainError.NotFound) else Outcome.Success(topic)
        }

    /**
     * Creates a topic named [name] (trimmed; blank fails with `DomainError.TitleInvalid` before TDLib is asked) with an
     * icon in [color] in forum [chatId] (`createForumTopic`), and returns its id.
     */
    suspend fun createTopic(
        chatId: Long,
        name: String,
        color: TopicColor,
    ): Outcome<Int>

    /**
     * Renames topic [topicId] (`editForumTopic`, the icon kept); [name] is trimmed, and blank fails with
     * `DomainError.TitleInvalid` before TDLib is asked. Telegram keeps a topic's color: it cannot be changed.
     */
    suspend fun renameTopic(
        chatId: Long,
        topicId: Int,
        name: String,
    ): Outcome<Unit>

    /** Closes topic [topicId], where only administrators may then write, or reopens it (`toggleForumTopicIsClosed`). */
    suspend fun setClosed(
        chatId: Long,
        topicId: Int,
        isClosed: Boolean,
    ): Outcome<Unit>

    /** Pins topic [topicId] at the top of the list, or unpins it (`toggleForumTopicIsPinned`). */
    suspend fun setPinned(
        chatId: Long,
        topicId: Int,
        isPinned: Boolean,
    ): Outcome<Unit>

    /**
     * Puts the pinned topics of forum [chatId] in the order of [topicIds], every pinned topic once
     * (`setPinnedForumTopics`); the topics observed take the order at once once TDLib took it.
     */
    suspend fun reorderPinned(
        chatId: Long,
        topicIds: List<Int>,
    ): Outcome<Unit>

    /**
     * Deletes topic [topicId] with all of its messages, for everyone (`deleteForumTopic`); it leaves the topics
     * observed once TDLib did it.
     */
    suspend fun deleteTopic(
        chatId: Long,
        topicId: Int,
    ): Outcome<Unit>

    /** Hides the General topic of forum [chatId] from the list of its members, or shows it again. */
    suspend fun setGeneralHidden(
        chatId: Long,
        isHidden: Boolean,
    ): Outcome<Unit>
}
