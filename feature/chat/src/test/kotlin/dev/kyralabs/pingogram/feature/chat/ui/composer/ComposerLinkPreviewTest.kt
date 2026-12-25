package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewRepository
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [ComposerLinkPreview] on its own: when a preview is asked for, what shows, removing it and its options. */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerLinkPreviewTest {
    private val first = "https://example.com/a"
    private val second = "https://example.com/b"
    private val firstStrip = ComposerLinkStrip("Example", "Bread")
    private val secondStrip = ComposerLinkStrip("Example", "Rolls")
    private val repository =
        FakeLinkPreviewRepository().apply {
            previews[first] = page(first, title = "Bread")
            previews[second] = page(second, title = "Rolls")
        }
    private val text = ComposerText()
    private val savedState = SavedStateHandle()

    private fun page(
        url: String,
        siteName: String = "Example",
        title: String = "Bread",
    ) = LinkPreview(
        url = url,
        displayUrl = "example.com/page",
        siteName = siteName,
        title = title,
        description = FormattedText("", persistentListOf()),
        photo = null,
        showLargeMedia = false,
        showAboveText = false,
    )

    private fun TestScope.following(
        canAdd: Flow<Boolean> = flowOf(true),
        field: ComposerText = text,
    ): ComposerLinkPreview {
        val preview = ComposerLinkPreview(CHAT, repository, backgroundScope, savedState, canAdd)
        preview.follow(field)
        runCurrent()
        return preview
    }

    private fun TestScope.type(typed: String) {
        text.state.edit { replace(0, length, typed) }
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private fun TestScope.pause(millis: Long = ComposerLinkPreview.PAUSE_MILLIS) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun TestScope.typeAndPause(typed: String) {
        type(typed)
        pause()
    }

    private suspend fun ComposerLinkPreview.options() = optionsFor(text.content)()

    @Test
    fun `the preview is asked only once typing paused`() =
        runTest {
            following()

            type(first)
            pause(ComposerLinkPreview.PAUSE_MILLIS - 1)
            type("$first now")
            pause(ComposerLinkPreview.PAUSE_MILLIS - 1)

            assertEquals(emptyList<String>(), repository.asked)
            pause(1)
            assertEquals(listOf("$first now"), repository.asked)
        }

    @Test
    fun `nothing more is asked while the first link stays the same`() =
        runTest {
            following()

            typeAndPause(first)
            typeAndPause("$first and more words")
            typeAndPause("$first and $second")

            assertEquals(listOf(first), repository.asked)
        }

    @Test
    fun `a changed first link cancels the request still awaited and asks for the new one`() =
        runTest {
            repository.gate = CompletableDeferred()
            following()

            typeAndPause(first)
            typeAndPause(second)

            assertEquals(1, repository.cancelled)
            assertEquals(listOf(first, second), repository.asked)
        }

    @Test
    fun `more typed after a link whose answer is still awaited neither asks again nor cancels`() =
        runTest {
            repository.gate = CompletableDeferred()
            following()
            typeAndPause(first)

            typeAndPause("$first and more")

            assertEquals(0, repository.cancelled)
            assertEquals(listOf(first), repository.asked)
        }

    @Test
    fun `going back to an earlier link shows its preview again without asking`() =
        runTest {
            val preview = following()
            typeAndPause(first)
            typeAndPause(second)

            typeAndPause(first)

            assertEquals(firstStrip, preview.strip.value)
            assertEquals(listOf(first, second), repository.asked)
        }

    @Test
    fun `nothing shows until there is an answer`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            repository.gate = gate
            val preview = following()

            typeAndPause(first)
            assertNull(preview.strip.value)
            gate.complete(Unit)
            runCurrent()

            assertEquals(firstStrip, preview.strip.value)
        }

    @Test
    fun `a link without a preview shows nothing`() =
        runTest {
            val preview = following()

            typeAndPause("https://example.com/none")

            assertNull(preview.strip.value)
            assertEquals(1, repository.asked.size)
        }

    @Test
    fun `a failed request shows nothing`() =
        runTest {
            repository.failure = DomainError.Network
            val preview = following()

            typeAndPause(first)

            assertNull(preview.strip.value)
            assertEquals(1, repository.asked.size)
        }

    @Test
    fun `nothing is asked or shown where link previews may not be added`() =
        runTest {
            val preview = following(canAdd = flowOf(false))

            typeAndPause(first)

            assertNull(preview.strip.value)
            assertEquals(emptyList<String>(), repository.asked)
        }

    @Test
    fun `nothing is asked before the chat said whether previews may be added`() =
        runTest {
            val canAdd = MutableSharedFlow<Boolean>(replay = 1)
            val preview = following(canAdd = canAdd)
            typeAndPause(first)
            assertEquals(emptyList<String>(), repository.asked)

            canAdd.tryEmit(true)
            runCurrent()

            assertEquals(listOf(first), repository.asked)
            assertEquals(firstStrip, preview.strip.value)
        }

    @Test
    fun `a removed preview stays removed while more is typed after the same link`() =
        runTest {
            val preview = following()
            typeAndPause(first)

            preview.remove()
            typeAndPause("$first and more")

            assertTrue(preview.isRemoved)
            assertNull(preview.strip.value)
            assertEquals(listOf(first), repository.asked)
        }

    @Test
    fun `a removed preview is back once the first link changes`() =
        runTest {
            val preview = following()
            typeAndPause(first)
            preview.remove()

            typeAndPause(second)

            assertFalse(preview.isRemoved)
            assertEquals(secondStrip, preview.strip.value)
            assertEquals(listOf(first, second), repository.asked)
        }

    @Test
    fun `a removed preview is back after the field was emptied and a link typed again`() =
        runTest {
            val preview = following()
            typeAndPause(first)
            preview.remove()

            type("")
            typeAndPause(first)

            assertFalse(preview.isRemoved)
            assertEquals(firstStrip, preview.strip.value)
        }

    @Test
    fun `removing survives process death`() =
        runTest {
            val preview = following()
            typeAndPause(first)
            preview.remove()

            val field = ComposerText(text.content)
            val restored = following(field = field)
            pause()

            assertTrue(restored.isRemoved)
            assertNull(restored.strip.value)
            assertEquals(true, restored.optionsFor(field.content)()?.isDisabled)
        }

    @Test
    fun `a plain text has no options`() =
        runTest {
            val preview = following()

            typeAndPause("Hello")

            assertNull(preview.options())
        }

    @Test
    fun `a removed preview disables the options`() =
        runTest {
            val preview = following()
            typeAndPause(first)

            preview.remove()

            assertEquals(LinkPreviewOptions(isDisabled = true), preview.options())
        }

    @Test
    fun `the adopted options are kept, also once the preview is removed`() =
        runTest {
            val above = LinkPreviewOptions(showAboveText = true)
            val preview = following()
            preview.adopt(above)
            typeAndPause(first)

            assertEquals(above, preview.options())
            preview.remove()
            assertEquals(above.copy(isDisabled = true), preview.options())
        }

    @Test
    fun `a link changed within the pause after removing is not disabled`() =
        runTest {
            val preview = following()
            typeAndPause(first)
            preview.remove()

            type(second)

            assertNull(preview.options())
        }

    @Test
    fun `a message's own preview shows at once without asking`() =
        runTest {
            val preview = following()

            preview.adopt(options = null, preview = page(first))

            assertEquals(firstStrip, preview.strip.value)
            typeAndPause(first)
            assertEquals(firstStrip, preview.strip.value)
            assertEquals(emptyList<String>(), repository.asked)
        }

    @Test
    fun `a caption has no preview`() =
        runTest {
            val preview = following()

            preview.adopt(options = null, preview = page(first), isCaption = true)
            typeAndPause(first)

            assertNull(preview.strip.value)
            assertEquals(emptyList<String>(), repository.asked)
        }

    @Test
    fun `a caption typed into an empty field has no preview`() =
        runTest {
            val preview = following()
            typeAndPause("A caption")

            preview.adopt(options = null, isCaption = true)
            type("")
            typeAndPause(first)

            assertNull(preview.strip.value)
            assertEquals(emptyList<String>(), repository.asked)
        }

    @Test
    fun `adopting options without a preview shows nothing and keeps the removal for the first link`() =
        runTest {
            val preview = following()

            preview.adopt(LinkPreviewOptions(isDisabled = true), preview = page(first))
            typeAndPause(first)

            assertNull(preview.strip.value)
            assertTrue(preview.isRemoved)
            assertEquals(emptyList<String>(), repository.asked)
            typeAndPause(second)
            assertEquals(secondStrip, preview.strip.value)
        }

    @Test
    fun `the strip takes the site name and the title`() {
        assertEquals(firstStrip, ComposerLinkStrip(page(first)))
    }

    @Test
    fun `the strip falls back to the shown address without a site name`() {
        assertEquals("example.com/page", ComposerLinkStrip(page(first, siteName = " ")).site)
    }

    @Test
    fun `the strip's string form leaves out what it shows`() {
        val shown = ComposerLinkStrip(page(first)).toString()

        assertFalse("Example" in shown)
        assertFalse("Bread" in shown)
    }

    private companion object {
        const val CHAT = 1L
    }
}
