package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.text.MatchHighlight
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.bots.withPendingButtons
import dev.kyralabs.pingogram.feature.chat.ui.checklist.ChecklistChanges
import dev.kyralabs.pingogram.feature.chat.ui.checklist.withChecklists
import dev.kyralabs.pingogram.feature.chat.ui.keyword.KeywordShown
import dev.kyralabs.pingogram.feature.chat.ui.keyword.withKeywordMatch
import dev.kyralabs.pingogram.feature.chat.ui.poll.withPollChoices
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotButtonsPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChecklistPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SponsoredPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.rich.RichMessageUi
import dev.kyralabs.pingogram.feature.chat.ui.rich.withRichMessages
import dev.kyralabs.pingogram.feature.chat.ui.search.SearchHighlight
import dev.kyralabs.pingogram.feature.chat.ui.search.withSearchMatch
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import dev.kyralabs.pingogram.feature.chat.ui.transcription.withTranscripts
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleTranslation
import dev.kyralabs.pingogram.feature.chat.ui.translation.withTranslations
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * The overlay stages of the conversation's state ([OverlayCopies]), the message features' stages among them: run
 * again on every state, a stage whose items and overlay did not change gives the same list and the same copies as
 * before; a new message leaves the copies of the other bubbles as they were; an overlay that changes makes a new copy;
 * and every result equals what the stage makes without its kept copies.
 */
class OverlayStagesTest {
    private val bubbles = (10L downTo 1L).map { ChatPreviewData.bubble(it, "Hola amigo $it", time = "9:41 AM") }
    private val state = stateOf(bubbles)
    private val translations = persistentMapOf(TRANSLATED to translation("Hello friend"))
    private val search = SearchHighlight(SEARCHED, MatchHighlight(persistentListOf("amigo")))
    private val keyword = KeywordShown(SEARCHED, "amigo")
    private val ads = SponsoredState(listOf(PlacedSponsored(SponsoredPreviewData.text, TRANSLATED)), sheet = null)
    private val transcripts = persistentMapOf<Long, BubbleTranscript>(TRANSCRIBED to BubbleTranscript.Transcribing)
    private val pollChoices = persistentMapOf(VOTED to persistentSetOf(1))
    private val rich = persistentMapOf(RICH to RichMessageUi(showsAll = true))

    private fun stateOf(items: List<ChatItem>) =
        ChatUiState(content = ChatContent.Content(items.toImmutableList(), true, false, null))

    private fun translation(text: String) = BubbleTranslation.Shown(FormattedText(text, persistentListOf()), "es")

    private val ChatUiState.items get() = (content as ChatContent.Content).items

    private fun ChatUiState.entry(key: Any) = items.single { it.key == key }

    /** Each stage, with the copies it keeps. */
    private val stages = OverlayStages()

    private fun ChatUiState.overlaid(
        translations: Map<Long, BubbleTranslation> = this@OverlayStagesTest.translations,
        copies: OverlayStages = stages,
    ): ChatUiState =
        withSponsored(ads, copies.sponsored)
            .withTranslations(translations.toImmutableMap(), copies.translations)
            .withTranscripts(transcripts, canTranscribe = false, copies.transcripts)
            .withSearchMatch(search, copies.search)
            .withKeywordMatch(keyword, copies.keyword)
            .withPollChoices(pollChoices, copies.pollChoices)
            .withRichMessages(rich, copies.richMessages)

    @Test
    fun `the same items and overlays give the same list and the same copies`() {
        val first = state.overlaid()

        val again = state.overlaid()

        assertSame(first.items, again.items)
    }

    @Test
    fun `a new message leaves the other bubbles' copies as they were`() {
        val first = state.overlaid()
        val newer = stateOf(listOf(ChatPreviewData.bubble(11L, "Nuevo", time = "9:42 AM")) + bubbles)

        val next = newer.overlaid()

        assertNotSame(first.items, next.items)
        assertSame(first.entry(TRANSLATED), next.entry(TRANSLATED))
        assertSame(first.entry(SEARCHED), next.entry(SEARCHED))
        assertSame(first.entry(TRANSCRIBED), next.entry(TRANSCRIBED))
        assertSame(first.entry(VOTED), next.entry(VOTED))
        assertSame(first.entry(RICH), next.entry(RICH))
        assertSame(
            first.entry(sponsoredKey(SponsoredPreviewData.text.id)),
            next.entry(sponsoredKey(SponsoredPreviewData.text.id)),
        )
    }

    @Test
    fun `a changed translation makes a new copy`() {
        val first = state.overlaid()

        val next = state.overlaid(translations = mapOf(TRANSLATED to translation("Hi friend")))

        assertNotSame(first.entry(TRANSLATED), next.entry(TRANSLATED))
        assertEquals("Hi friend", (next.entry(TRANSLATED) as ChatItem.Bubble).text.text)
        assertSame(first.entry(SEARCHED), next.entry(SEARCHED))
    }

    @Test
    fun `kept copies give what the stages make without them`() {
        state.overlaid()
        val newer = stateOf(listOf(ChatPreviewData.bubble(11L, "Nuevo", time = "9:42 AM")) + bubbles)

        val kept = newer.overlaid()

        assertEquals(newer.overlaid(copies = OverlayStages()), kept)
    }

    @Test
    fun `a pending bot button and a checklist being changed keep their bubbles' copies from state to state`() {
        val keyboards = BotButtonsPreviewData.conversation
        val withKeyboard = keyboards.items.filterIsInstance<ChatItem.Bubble>().first { it.keyboard != null }
        val keyboardId = checkNotNull(withKeyboard.keyboard).messageId
        val pending = persistentMapOf(keyboardId to persistentSetOf(BotButtonPosition(0, 1)))
        val lists = ChecklistPreviewData.lists
        val checklist = lists.items.filterIsInstance<ChatItem.Bubble>().first { it.checklist != null }
        val changes =
            ChecklistChanges(persistentMapOf(checklist.id to persistentSetOf(1)), persistentSetOf(), persistentSetOf())

        val pressed = keyboards.withPendingButtons(pending, stages.pendingButtons)
        val ticked = lists.withChecklists(changes, stages.checklists)

        assertNotSame(keyboards.items, pressed.items)
        assertSame(pressed.items, keyboards.withPendingButtons(pending, stages.pendingButtons).items)
        assertNotSame(lists.items, ticked.items)
        assertSame(ticked.items, lists.withChecklists(changes, stages.checklists).items)
    }

    private companion object {
        const val TRANSLATED = 7L
        const val SEARCHED = 4L
        const val TRANSCRIBED = 5L
        const val VOTED = 3L
        const val RICH = 2L
    }
}
