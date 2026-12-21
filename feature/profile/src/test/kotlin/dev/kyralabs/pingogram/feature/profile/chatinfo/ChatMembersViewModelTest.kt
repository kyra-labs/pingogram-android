package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibGroupAdministrationRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibGroupInfoRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.domain.model.MemberFilter
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.profile.R
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * [ChatMembersViewModel] on the real TDLib repositories: filters by the user's rights, pages, searching after a pause,
 * the actions on a member, errors, and the filter and query kept across process death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatMembersViewModelTest : GroupViewModelTest() {
    private suspend fun TestScope.viewModel(
        handle: SavedStateHandle = SavedStateHandle(),
        filter: MemberFilter = MemberFilter.Recent,
    ): ChatMembersViewModel {
        val users = TdlibUserRepository(client, backgroundScope)
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        runCurrent()
        client.emit(TdApiFixtures.myIdOption(ME))
        client.emit(TdApiFixtures.updateUser(TdApiFixtures.user(id = ADA, firstName = "Ada", lastName = "Lovelace")))
        runCurrent()
        val viewModel =
            ChatMembersViewModel(
                chatId = CHAT,
                initialFilter = filter,
                savedStateHandle = handle,
                groupInfoRepository = TdlibGroupInfoRepository(client, backgroundScope),
                administrationRepository = TdlibGroupAdministrationRepository(client, backgroundScope),
                userRepository = users,
                chatRepository = chats,
                clock = clock,
                timePatterns = patterns,
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
                searchDelay = SEARCH_DELAY,
            )
        created += viewModel
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.effectsOf(viewModel: ChatMembersViewModel): List<ChatMembersEffect> {
        val effects = mutableListOf<ChatMembersEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
        return effects
    }

    private fun TestScope.send(
        viewModel: ChatMembersViewModel,
        vararg events: ChatMembersEvent,
    ) {
        events.forEach {
            viewModel.onEvent(it)
            runCurrent()
        }
    }

    private val ChatMembersViewModel.items
        get() = (uiState.value.list as MembersList.Content).items

    @Test
    fun `members load with the filters an admin who restricts may choose, and the actions on each`() =
        runTest {
            answerSupergroup()
            val viewModel = viewModel()

            with(viewModel.uiState.value) {
                assertEquals(
                    listOf(
                        MemberFilter.Recent,
                        MemberFilter.Administrators,
                        MemberFilter.Restricted,
                        MemberFilter.Banned,
                    ),
                    filters,
                )
                assertEquals(1, (list as MembersList.Content).totalCount)
                // An administrator who may invite users gets the top bar's person-add button.
                assertTrue(canAdd)
            }
            val ada = viewModel.items.single()
            assertEquals(UiText.Plain("Ada Lovelace"), ada.name)
            // Restricting and removing, but no promoting without that right.
            assertEquals(listOf(MemberAction.Restrict, MemberAction.Remove), ada.actions)
        }

    @Test
    fun `a member's emoji status shows after their name, and a new one at once`() =
        runTest {
            answerSupergroup()
            val viewModel = viewModel()
            assertEquals(0L, viewModel.items.single().emojiStatusId)

            val ada = TdApiFixtures.user(id = ADA, firstName = "Ada", lastName = "Lovelace")
            ada.emojiStatus = TdApi.EmojiStatus(TdApi.EmojiStatusTypeCustomEmoji(EMOJI_STATUS), 0)
            client.emit(TdApiFixtures.updateUser(ada))
            runCurrent()

            assertEquals(EMOJI_STATUS, viewModel.items.single().emojiStatusId)
        }

    @Test
    fun `a member sees no restricted or removed users, and no actions`() =
        runTest {
            answerSupergroup(status = TdApiFixtures.memberStatus())
            val viewModel = viewModel()

            assertEquals(listOf(MemberFilter.Recent, MemberFilter.Administrators), viewModel.uiState.value.filters)
            // The group's permissions do not let members add people.
            assertFalse(viewModel.uiState.value.canAdd)
            assertTrue(
                viewModel.items
                    .single()
                    .actions
                    .isEmpty(),
            )
        }

    @Test
    fun `a filter loads its members anew, and is kept across process death`() =
        runTest {
            answerSupergroup()
            val handle = SavedStateHandle()
            val viewModel = viewModel(handle)

            send(viewModel, ChatMembersEvent.SelectFilter(MemberFilter.Banned))
            assertInstanceOf(
                TdApi.SupergroupMembersFilterBanned::class.java,
                client.sentOf<TdApi.GetSupergroupMembers>().last().filter,
            )

            val restored = viewModel(handle)
            assertEquals(MemberFilter.Banned, restored.uiState.value.filter)
        }

    @Test
    fun `a search waits for typing to pause`() =
        runTest {
            answerSupergroup()
            val viewModel = viewModel()
            val before = client.sentOf<TdApi.GetSupergroupMembers>().size

            send(viewModel, ChatMembersEvent.Search("a"), ChatMembersEvent.Search("ad"))
            advanceTimeBy(SEARCH_DELAY + 1.milliseconds)
            runCurrent()

            val searches = client.sentOf<TdApi.GetSupergroupMembers>().drop(before)
            assertEquals(listOf("ad"), searches.map { (it.filter as TdApi.SupergroupMembersFilterSearch).query })
            assertEquals("ad", viewModel.uiState.value.query)
        }

    @Test
    fun `removing asks first, then bans the member and takes the row out`() =
        runTest {
            answerSupergroup()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val ada = MessageSender.User(ADA)

            send(viewModel, ChatMembersEvent.Act(ada, MemberAction.Remove))
            assertEquals(
                ada,
                viewModel.uiState.value.removing
                    ?.sender,
            )
            assertTrue(client.sentOf<TdApi.SetChatMemberStatus>().isEmpty())
            send(viewModel, ChatMembersEvent.ConfirmRemove)

            assertInstanceOf(
                TdApi.ChatMemberStatusBanned::class.java,
                client.sentOf<TdApi.SetChatMemberStatus>().single().status,
            )
            assertNull(viewModel.uiState.value.removing)
            assertEquals(MembersList.Empty, viewModel.uiState.value.list)
            assertEquals(
                listOf(ChatMembersEffect.Done(R.string.chat_info_member_removed, UiText.Plain("Ada Lovelace"))),
                effects,
            )
        }

    @Test
    fun `promoting and restricting open the rights page, a refused change is a snackbar`() =
        runTest {
            answerSupergroup()
            client.on(TdApi.SetChatMemberStatus::class, TdResult.Failure(TdError(400, "CHAT_ADMIN_REQUIRED")))
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val ada = MessageSender.User(ADA)

            send(
                viewModel,
                ChatMembersEvent.Act(ada, MemberAction.Promote),
                ChatMembersEvent.Act(ada, MemberAction.Restrict),
                ChatMembersEvent.Act(ada, MemberAction.Unrestrict),
                ChatMembersEvent.Open(ada),
            )

            assertEquals(
                listOf(
                    ChatMembersEffect.OpenRights(ADA, restrict = false),
                    ChatMembersEffect.OpenRights(ADA, restrict = true),
                    ChatMembersEffect.ShowError(DomainError.AdminRightsRequired),
                    ChatMembersEffect.OpenProfile(ADA),
                ),
                effects,
            )
        }

    @Test
    fun `a first page that fails is an error, and retrying loads it`() =
        runTest {
            answerSupergroup()
            client.on(
                TdApi.GetSupergroupMembers::class,
                TdResult.Failure(TdError(429, "Too Many Requests: retry after 5")),
            )
            val viewModel = viewModel()
            assertEquals(MembersList.Error(DomainError.FloodWait(5)), viewModel.uiState.value.list)

            client.on(
                TdApi.GetSupergroupMembers::class,
                TdResult.Success(TdApi.ChatMembers(1, arrayOf(member(ADA, TdApiFixtures.memberStatus())))),
            )
            send(viewModel, ChatMembersEvent.Retry)

            assertEquals(1, viewModel.items.size)
        }

    @Test
    fun `the list loads again after the rights page saved`() =
        runTest {
            answerSupergroup()
            val handle = SavedStateHandle()
            viewModel(handle)
            val before = client.sentOf<TdApi.GetSupergroupMembers>().size

            handle[MEMBERS_CHANGED_RESULT] = true
            runCurrent()

            assertEquals(before + 1, client.sentOf<TdApi.GetSupergroupMembers>().size)
            assertEquals(false, handle[MEMBERS_CHANGED_RESULT])
        }

    @Test
    fun `an admin who manages tags sets a member's tag, which the row then shows`() =
        runTest {
            answerSupergroup(status = TdApi.ChatMemberStatusAdministrator(true, tagRights))
            client.on(TdApi.SetChatMemberTag::class, TdResult.Success(TdApi.Ok()))
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val ada = MessageSender.User(ADA)
            assertEquals(
                MemberAction.SetTag,
                viewModel.items
                    .single()
                    .actions
                    .first(),
            )

            send(viewModel, ChatMembersEvent.Act(ada, MemberAction.SetTag))
            val editor = viewModel.uiState.value.tagging!!
            assertEquals(Triple(ada, "", false), Triple(editor.member.sender, editor.text, editor.canSave))
            send(viewModel, ChatMembersEvent.TagChanged(" Beta tester"), ChatMembersEvent.SaveTag)

            assertEquals("Beta tester", client.sentOf<TdApi.SetChatMemberTag>().single().tag)
            assertNull(viewModel.uiState.value.tagging)
            assertEquals("Beta tester", viewModel.items.single().tag)
            assertEquals(
                listOf(ChatMembersEffect.Done(R.string.chat_info_tag_saved, UiText.Plain("Ada Lovelace"))),
                effects,
            )
        }

    @Test
    fun `removing a tag sends an empty one, and a refusal stays in the sheet with what was typed`() =
        runTest {
            answerSupergroup(
                status = TdApi.ChatMemberStatusAdministrator(true, tagRights),
                members = arrayOf(member(ADA, TdApiFixtures.memberStatus()).also { it.tag = "Night owl" }),
            )
            client.on(TdApi.SetChatMemberTag::class, TdResult.Failure(TdError(400, "CHAT_ADMIN_REQUIRED")))
            val viewModel = viewModel()
            val ada = MessageSender.User(ADA)

            send(viewModel, ChatMembersEvent.Act(ada, MemberAction.SetTag), ChatMembersEvent.TagChanged("Early bird"))
            send(viewModel, ChatMembersEvent.SaveTag)
            with(viewModel.uiState.value.tagging!!) {
                assertEquals(DomainError.AdminRightsRequired, error)
                assertEquals("Early bird", text)
            }

            client.on(TdApi.SetChatMemberTag::class, TdResult.Success(TdApi.Ok()))
            send(viewModel, ChatMembersEvent.RemoveTag)

            assertEquals("", client.sentOf<TdApi.SetChatMemberTag>().last().tag)
            assertNull(viewModel.items.single().tag)
        }

    @Test
    fun `the open tag sheet and what was typed survive process death`() =
        runTest {
            answerSupergroup(status = TdApi.ChatMemberStatusAdministrator(true, tagRights))
            val handle = SavedStateHandle()
            val viewModel = viewModel(handle)
            send(
                viewModel,
                ChatMembersEvent.Act(MessageSender.User(ADA), MemberAction.SetTag),
                ChatMembersEvent.TagChanged("Beta"),
            )

            val restored = viewModel(handle)

            assertEquals(
                "Beta",
                restored.uiState.value.tagging
                    ?.text,
            )
            send(restored, ChatMembersEvent.DismissTag)
            assertNull(restored.uiState.value.tagging)
            assertNull(viewModel(handle).uiState.value.tagging)
        }

    @Test
    fun `a member sets their own tag where the group lets members, and nobody else's`() =
        runTest {
            answerSupergroup(
                status = TdApiFixtures.memberStatus(),
                members = arrayOf(member(ME, TdApiFixtures.memberStatus()), member(ADA, TdApiFixtures.memberStatus())),
            )
            client.on(
                TdApi.GetChat::class,
                TdResult.Success(
                    chat().also {
                        it.permissions =
                            TdApi.ChatPermissions().also { p -> p.canEditTag = true }
                    },
                ),
            )
            val viewModel = viewModel()

            val (me, ada) = viewModel.items
            assertEquals(listOf(MemberAction.SetTag), me.actions)
            assertTrue(ada.actions.isEmpty())
            send(viewModel, ChatMembersEvent.Act(MessageSender.User(ME), MemberAction.SetTag))
            assertEquals(
                true,
                viewModel.uiState.value.tagging
                    ?.isOwn,
            )
        }

    private val tagRights =
        TdApi.ChatAdministratorRights().also {
            it.canRestrictMembers = true
            it.canManageTags = true
        }

    private companion object {
        val SEARCH_DELAY = 300.milliseconds
        const val EMOJI_STATUS = 77L
    }
}
