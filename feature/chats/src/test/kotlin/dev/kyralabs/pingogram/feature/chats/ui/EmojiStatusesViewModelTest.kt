package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.testing.EmojiStatusFakes
import dev.kyralabs.pingogram.core.testing.FakeCustomEmojiRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EmojiStatusesViewModelTest {
    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val repository = FakeCustomEmojiRepository(known = EmojiStatusFakes.all)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the rows' statuses load in one batch, once each, and no status loads nothing`() {
        val viewModel = EmojiStatusesViewModel(repository)

        viewModel.show(listOf(EmojiStatusFakes.STAR, 0L, EmojiStatusFakes.HEART, EmojiStatusFakes.STAR))
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.show(listOf(EmojiStatusFakes.STAR, EmojiStatusFakes.HEART))
        viewModel.show(listOf(0L))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(setOf(EmojiStatusFakes.STAR, EmojiStatusFakes.HEART)), repository.loads)
        assertEquals(EmojiStatusFakes.all.keys, viewModel.customEmoji.value.keys)
    }

    @Test
    fun `a status new to the list loads alone`() {
        val viewModel = EmojiStatusesViewModel(repository)
        viewModel.show(listOf(EmojiStatusFakes.STAR))
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.show(listOf(EmojiStatusFakes.STAR, EmojiStatusFakes.HEART))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(setOf(EmojiStatusFakes.STAR), setOf(EmojiStatusFakes.HEART)), repository.loads)
    }
}
