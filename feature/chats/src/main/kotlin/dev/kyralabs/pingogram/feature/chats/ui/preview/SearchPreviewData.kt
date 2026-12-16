package dev.kyralabs.pingogram.feature.chats.ui.preview

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import dev.kyralabs.pingogram.core.ui.text.MatchHighlight
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.MessageSection
import dev.kyralabs.pingogram.feature.chats.ui.NextPage
import dev.kyralabs.pingogram.feature.chats.ui.PostsPrompt
import dev.kyralabs.pingogram.feature.chats.ui.SearchChatItem
import dev.kyralabs.pingogram.feature.chats.ui.SearchContent
import dev.kyralabs.pingogram.feature.chats.ui.SearchFilter
import dev.kyralabs.pingogram.feature.chats.ui.SearchMessageItem
import dev.kyralabs.pingogram.feature.chats.ui.SearchSection
import dev.kyralabs.pingogram.feature.chats.ui.SearchUiState
import dev.kyralabs.pingogram.feature.chats.ui.TitleBadge
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Sample states of global search, shared by the previews and the screenshot tests: the suggestions, the hint, results
 * in every section with the query's words highlighted, a section still searching, a section that failed, a query
 * that found nothing, the Media filter without a query, finding photos and videos or none, and the Channels and Apps
 * tabs.
 */
internal object SearchPreviewData {
    /** The query of the results. */
    const val QUERY = "ada"

    val highlight = MatchHighlight.of(QUERY)

    private fun chat(
        id: Long,
        title: String,
        subtitle: UiText? = null,
        isOnline: Boolean = false,
        badge: TitleBadge? = null,
        isMuted: Boolean = false,
        shape: AvatarShape = AvatarShape.Circle,
        miniAppBotId: Long? = null,
    ) = SearchChatItem(
        id = id,
        title = UiText.Plain(title),
        photo = null,
        placeholderIcon = null,
        isOnline = isOnline,
        badge = badge,
        isSecret = false,
        isMuted = isMuted,
        subtitle = subtitle,
        avatarShape = shape,
        miniAppBotId = miniAppBotId,
    )

    private fun username(name: String) = UiText.resource(R.string.search_username, name)

    /** [count] members, written out as [written] ("1,204"). */
    private fun members(
        count: Int,
        written: String,
    ) = UiText.plural(R.plurals.search_members, count, written)

    /** [count] subscribers, written out as [written] ("3,480"). */
    private fun subscribers(
        count: Int,
        written: String,
    ) = UiText.plural(R.plurals.search_subscribers, count, written)

    private fun channel(
        id: Long,
        title: String,
        subtitle: UiText,
        isMuted: Boolean = false,
    ) = chat(id, title, subtitle, isMuted = isMuted, shape = AvatarShape.Channel)

    private fun message(
        chatId: Long,
        messageId: Long,
        chatTitle: String,
        preview: UiText,
        date: String,
        sender: String? = null,
        badge: TitleBadge? = null,
        shape: AvatarShape = AvatarShape.Circle,
    ) = SearchMessageItem(
        chatId = chatId,
        messageId = messageId,
        chatTitle = UiText.Plain(chatTitle),
        photo = null,
        placeholderIcon = null,
        badge = badge,
        sender = sender?.let { UiText.Plain(it).bidiIsolated() },
        preview = preview,
        date = date,
        avatarShape = shape,
    )

    val chats =
        persistentListOf(
            chat(2, "Ada Lovelace", username("ada"), isOnline = true),
            chat(-100_3, "Ada's Book Club", members(1_204, "1,204"), isMuted = true, shape = AvatarShape.Group),
        )

    private val contacts = persistentListOf(chat(4, "Adam Sedgwick", username("sedgwick")))

    private val global =
        persistentListOf(
            chat(
                -100_5,
                "Ada Developers",
                username("adadevs"),
                badge = TitleBadge.Verified,
                shape = AvatarShape.Channel,
            ),
        )

    val messages =
        persistentListOf(
            message(
                6,
                61,
                "Charles Babbage",
                UiText.Plain("Lady Ada sent her notes on the Bernoulli numbers"),
                "9:41 AM",
            ),
            message(
                chatId = -100_3,
                messageId = 31,
                chatTitle = "Ada's Book Club",
                preview = UiText.Plain("…next month we read the letters Ada wrote to Babbage about the engine"),
                date = "Mon",
                sender = "Grace",
                shape = AvatarShape.Group,
            ),
            message(
                chatId = -100_7,
                messageId = 71,
                chatTitle = "Analytical Society",
                preview =
                    UiText.resource(
                        UiR.string.preview_with_text,
                        UiText.resource(UiR.string.preview_photo),
                        UiText.Plain("Portrait of Ada, 1836"),
                    ),
                date = "Mar 17",
                badge = TitleBadge.Verified,
                shape = AvatarShape.Channel,
            ),
        )

    private val recents =
        persistentListOf(
            chats.first(),
            chat(6, "Charles Babbage"),
            chat(
                -100_7,
                "Analytical Society",
                username("analytical"),
                badge = TitleBadge.Verified,
                shape = AvatarShape.Channel,
            ),
        )

    val topPeople =
        persistentListOf(
            chat(8, "Grace Hopper", isOnline = true),
            chat(6, "Charles Babbage"),
            chat(9, "Mary Somerville"),
            chat(10, "Alan Turing"),
            chat(11, "Hedy Lamarr"),
        )

    val suggestions = SearchUiState(SearchContent.Suggestions(topPeople, recents, isLoading = false))

    val hint = SearchUiState(SearchContent.Suggestions(isLoading = false))

    val results =
        SearchUiState(
            SearchContent.Results(
                query = QUERY,
                highlight = highlight,
                chats = SearchSection.Items(chats),
                contacts = SearchSection.Items(contacts),
                global = SearchSection.Items(global),
                messages = MessageSection(SearchSection.Items(messages), canLoadMore = true),
            ),
        )

    val loading =
        SearchUiState(
            SearchContent.Results(
                query = QUERY,
                highlight = highlight,
                chats = SearchSection.Items(chats),
                contacts = SearchSection.Items(contacts),
                global = SearchSection.Loading,
                messages = MessageSection(SearchSection.Loading),
            ),
        )

    val error =
        SearchUiState(
            SearchContent.Results(
                query = QUERY,
                highlight = highlight,
                chats = SearchSection.Items(chats),
                contacts = SearchSection.Items(persistentListOf()),
                global = SearchSection.Failed(DomainError.Network),
                // The next page of messages failed too: its error ends their group.
                messages =
                    MessageSection(
                        SearchSection.Items(persistentListOf(messages.first())),
                        moreError = DomainError.Network,
                    ),
            ),
        )

    val noResults =
        SearchUiState(
            SearchContent.Results(
                query = "qwxz",
                highlight = MatchHighlight.of("qwxz"),
                chats = SearchSection.Items(persistentListOf()),
                contacts = SearchSection.Items(persistentListOf()),
                global = SearchSection.Items(persistentListOf()),
                messages = MessageSection(SearchSection.Items(persistentListOf())),
            ),
        )

    private val photos =
        persistentListOf(
            messages.last(),
            message(
                chatId = 8,
                messageId = 81,
                chatTitle = "Grace Hopper",
                preview = UiText.resource(UiR.string.preview_video),
                date = "Feb 2",
            ),
        )

    private fun media(found: SearchSection<SearchMessageItem>) =
        SearchUiState(
            content =
                SearchContent.Results(
                    query = "",
                    highlight = MatchHighlight.of(""),
                    chats = SearchSection.Items(persistentListOf()),
                    contacts = SearchSection.Items(persistentListOf()),
                    global = SearchSection.Items(persistentListOf()),
                    messages = MessageSection(found),
                    filter = SearchFilter.Media,
                ),
            filter = SearchFilter.Media,
        )

    /** The Media filter without a query: every photo and video. */
    val media = media(SearchSection.Items(photos))

    /** The Media filter without a query, in chats without photos or videos. */
    val noMedia = media(SearchSection.Items(persistentListOf()))

    /** The Contacts tab without a query: every contact, by name. */
    val allContacts =
        SearchUiState(
            content =
                SearchContent.Results(
                    query = "",
                    highlight = MatchHighlight.of(""),
                    chats = SearchSection.Items(persistentListOf()),
                    contacts =
                        SearchSection.Items(
                            persistentListOf(
                                chat(4, "Adam Sedgwick", username("sedgwick")),
                                chat(10, "Alan Turing", username("turing")),
                                chat(6, "Charles Babbage"),
                                chat(12, "Emmy Noether", username("noether"), isOnline = true),
                                chat(8, "Grace Hopper", username("grace"), isOnline = true),
                                chat(11, "Hedy Lamarr"),
                                chat(13, "Katherine Johnson", username("katherine")),
                                chat(9, "Mary Somerville"),
                            ),
                        ),
                    global = SearchSection.Items(persistentListOf()),
                    messages = MessageSection(SearchSection.Items(persistentListOf())),
                    filter = SearchFilter.Contacts,
                ),
            filter = SearchFilter.Contacts,
        )

    private fun channels(
        query: String,
        mine: List<SearchChatItem>,
        public: List<SearchChatItem> = persistentListOf(),
    ) = SearchUiState(
        content =
            SearchContent.Results(
                query = query,
                highlight = MatchHighlight.of(query),
                chats = SearchSection.Items(mine.toPersistentList()),
                contacts = SearchSection.Items(persistentListOf()),
                global = SearchSection.Items(public.toPersistentList()),
                messages = MessageSection(SearchSection.Items(persistentListOf())),
                filter = SearchFilter.Channels,
            ),
        filter = SearchFilter.Channels,
    )

    /** The Channels tab without a query: the channels of the chat lists, in their order. */
    val allChannels =
        channels(
            query = "",
            mine =
                persistentListOf(
                    channel(-100_7, "Analytical Society", subscribers(3_480, "3,480")),
                    channel(-100_8, "Difference Engine News", username("engine_news"), isMuted = true),
                    channel(-100_9, "Royal Society Lectures", subscribers(48_215, "48,215")),
                    channel(-100_10, "Bernoulli Numbers Daily", subscribers(912, "912"), isMuted = true),
                ),
        )

    /** The Channels tab with a query: the user's channels, then public ones. */
    val channelResults =
        channels(
            query = QUERY,
            mine = persistentListOf(channel(-100_11, "Ada & the Engine", subscribers(3_480, "3,480"))),
            public = global,
        )

    /** The Channels tab without a query, for a user in no channel. */
    val noChannels = channels(query = "", mine = persistentListOf())

    /**
     * The Apps tab without a query: the user's bots, then popular apps, those with a main Mini App ending with "Open";
     * the next page of those failed.
     */
    val apps =
        SearchUiState(
            content =
                SearchContent.Results(
                    query = "",
                    highlight = MatchHighlight.of(""),
                    chats =
                        SearchSection.Items(
                            persistentListOf(
                                chat(31, "Engine Weather", username("engine_weather_bot"), miniAppBotId = 31),
                                chat(32, "Note Table", username("notetable_bot")),
                            ),
                        ),
                    contacts = SearchSection.Items(persistentListOf()),
                    global =
                        SearchSection.Items(
                            persistentListOf(
                                chat(
                                    33,
                                    "Loom Puzzles",
                                    username("loompuzzles_bot"),
                                    badge = TitleBadge.Verified,
                                    miniAppBotId = 33,
                                ),
                                chat(34, "Punch Cards", username("punchcards_bot")),
                                chat(35, "Orbit Trivia", username("orbittrivia_bot"), miniAppBotId = 35),
                            ),
                        ),
                    messages = MessageSection(SearchSection.Items(persistentListOf())),
                    filter = SearchFilter.Apps,
                    globalMore = NextPage(error = DomainError.Network),
                ),
            filter = SearchFilter.Apps,
        )

    private fun posts(
        prompt: PostsPrompt,
        found: SearchSection<SearchMessageItem> = SearchSection.Items(persistentListOf()),
        left: UiText? = null,
    ) = SearchUiState(
        content =
            SearchContent.Results(
                query = "android",
                highlight = MatchHighlight.of("android"),
                chats = SearchSection.Items(persistentListOf()),
                contacts = SearchSection.Items(persistentListOf()),
                global = SearchSection.Items(persistentListOf()),
                messages = MessageSection(found),
                filter = SearchFilter.Posts,
                posts = prompt,
                postsLeft = left,
            ),
        filter = SearchFilter.Posts,
    )

    /** The Posts filter before searching: the search offered, 7 of the day's 10 free searches left. */
    val postsOffer = posts(PostsPrompt.Offer(left = 7, daily = 10))

    /** The Posts filter with the day's free searches used up. */
    val postsExhausted = posts(PostsPrompt.Exhausted(daily = 10, nextFree = "6:40 PM"))

    /** The posts found, with how many free searches are left. */
    val postsFound =
        posts(
            prompt = PostsPrompt.None,
            found =
                SearchSection.Items(
                    persistentListOf(
                        message(
                            chatId = -100_21,
                            messageId = 2101,
                            chatTitle = "Android Developers",
                            preview = UiText.Plain("Android 17 is here: adaptive layouts by default and more"),
                            date = "9:12 AM",
                            badge = TitleBadge.Verified,
                            shape = AvatarShape.Channel,
                        ),
                        message(
                            chatId = -100_22,
                            messageId = 2201,
                            chatTitle = "Compose Weekly",
                            preview =
                                UiText.Plain(
                                    "Material 3 Expressive on Android: what changed in the motion scheme",
                                ),
                            date = "Mon",
                            shape = AvatarShape.Channel,
                        ),
                    ),
                ),
            left = UiText.plural(R.plurals.search_posts_left, 6, 6, 10),
        )

    /** What the search field holds for [state]: its query, none for the suggestions. */
    fun queryOf(state: SearchUiState): String = (state.content as? SearchContent.Results)?.query.orEmpty()
}
