package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.ThumbnailFormat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [DocumentOpening]: the viewer or another app, and the one read of a picture without a thumbnail. */
@OptIn(ExperimentalCoroutinesApi::class)
class DocumentOpeningTest {
    private val pictures = FakePictureFiles()
    private val opened = mutableListOf<String>()

    private fun document(
        mimeType: String,
        hasThumbnail: Boolean = false,
    ): Document {
        val thumbnail = Thumbnail(ThumbnailFormat.Jpeg, 29, 320, FileRef(2, 4)).takeIf { hasThumbnail }
        return Document("file", mimeType, null, thumbnail, FileRef(1, 4))
    }

    private fun DocumentOpening.tap(document: Document) =
        open(document, PATH, inViewer = { opened += "viewer" }, elsewhere = { opened += "elsewhere" })

    private fun TestScope.scope() = CoroutineScope(StandardTestDispatcher(testScheduler))

    @Test
    fun `another file opens elsewhere at once, without a read`() =
        runTest {
            DocumentOpening(pictures, scope()).tap(document("application/pdf", hasThumbnail = true))

            assertEquals(listOf("elsewhere"), opened)
            assertEquals(emptyList<String>(), pictures.reads)
        }

    @Test
    fun `a picture with a thumbnail opens in the viewer at once, without a read`() =
        runTest {
            DocumentOpening(pictures, scope()).tap(document("image/png", hasThumbnail = true))

            assertEquals(listOf("viewer"), opened)
            assertEquals(emptyList<String>(), pictures.reads)
        }

    @Test
    fun `a picture without a thumbnail opens in the viewer once its file was read`() =
        runTest {
            DocumentOpening(pictures, scope()).tap(document("image/png"))
            assertEquals(emptyList<String>(), opened)
            runCurrent()

            assertEquals(listOf("viewer"), opened)
            assertEquals(listOf(PATH), pictures.reads)
        }

    @Test
    fun `a damaged picture file opens elsewhere`() =
        runTest {
            pictures.readable = false

            DocumentOpening(pictures, scope()).tap(document("image/jpeg"))
            runCurrent()

            assertEquals(listOf("elsewhere"), opened)
        }

    @Test
    fun `a tap on another file during the read opens nothing, and the picture then opens alone`() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
            val opening = DocumentOpening(pictures, scope())

            opening.tap(document("image/png"))
            runCurrent()
            opening.tap(document("application/pdf"))
            opening.tap(document("image/png", hasThumbnail = true))
            assertEquals(emptyList<String>(), opened)
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf("viewer"), opened)
        }

    @Test
    fun `a second tap during the read reads once and opens once`() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
            val opening = DocumentOpening(pictures, scope())

            opening.tap(document("image/png"))
            runCurrent()
            opening.tap(document("image/png"))
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(PATH), pictures.reads)
            assertEquals(listOf("viewer"), opened)
        }

    @Test
    fun `a tap after the read finished reads again`() =
        runTest {
            val opening = DocumentOpening(pictures, scope())

            opening.tap(document("image/png"))
            runCurrent()
            opening.tap(document("image/png"))
            runCurrent()

            assertEquals(listOf(PATH, PATH), pictures.reads)
            assertEquals(listOf("viewer", "viewer"), opened)
        }

    @Test
    fun `nothing opens once stopped during the read, and a later tap opens again`() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
            val opening = DocumentOpening(pictures, scope())
            opening.tap(document("image/png"))
            runCurrent()

            opening.stop()
            gate.complete(Unit)
            runCurrent()
            assertEquals(emptyList<String>(), opened)

            opening.tap(document("image/png"))
            runCurrent()
            assertEquals(listOf("viewer"), opened)
        }

    @Test
    fun `nothing opens once the scope is cancelled during the read`() =
        runTest {
            val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
            val scope = scope()
            DocumentOpening(pictures, scope).tap(document("image/png"))
            runCurrent()

            scope.cancel()
            gate.complete(Unit)
            runCurrent()

            assertEquals(emptyList<String>(), opened)
        }

    private companion object {
        const val PATH = "/files/documents/picture"
    }
}
