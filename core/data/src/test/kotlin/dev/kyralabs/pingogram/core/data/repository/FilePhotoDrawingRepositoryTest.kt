package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.DataOutputStream
import java.io.File

/** A photo editor's long drawing, kept in a file of its own across a process death (ADR 0054 §8). */
class FilePhotoDrawingRepositoryTest {
    @TempDir
    lateinit var root: File

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val directory get() = root.resolve("photo_drawings")
    private val drawings get() = FilePhotoDrawingRepository({ directory }, dispatcher, scope)

    private val strokes =
        listOf(
            PhotoStroke(StrokeTool.Pen, RED, 0.01f, floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)),
            PhotoStroke(StrokeTool.Marker, YELLOW, 0.05f, floatArrayOf(0.5f, 0.5f)),
        )

    @Test
    fun `reads back the strokes it kept, as they were`() =
        scope.runTest {
            val name = PhotoDrawingRepository.newName()

            assertEquals(Outcome.Success(Unit), drawings.keep(name, strokes))

            assertEquals(Outcome.Success(strokes), drawings.read(name))
        }

    @Test
    fun `keeping a drawing replaces it and deletes what other editors left behind`() =
        scope.runTest {
            val name = PhotoDrawingRepository.newName()
            val left = PhotoDrawingRepository.newName()
            drawings.keep(left, strokes)
            drawings.keep(name, strokes)

            drawings.keep(name, strokes.take(1))

            assertEquals(Outcome.Success(strokes.take(1)), drawings.read(name))
            assertEquals(listOf(name), directory.list()?.toList())
        }

    @Test
    fun `a drawing that is missing, damaged or in another version reads as none`() =
        scope.runTest {
            val name = PhotoDrawingRepository.newName()
            val none = Outcome.Failure(DomainError.FileUnavailable)
            assertEquals(none, drawings.read(name))

            drawings.keep(name, strokes)
            val file = directory.resolve(name)
            file.writeBytes(file.readBytes().copyOf(file.length().toInt() - 2))
            assertEquals(none, drawings.read(name))

            DataOutputStream(file.outputStream()).use {
                it.writeInt(2)
                it.writeInt(0)
            }
            assertEquals(none, drawings.read(name))

            DataOutputStream(file.outputStream()).use {
                it.writeInt(1)
                it.writeInt(1)
                it.writeUTF("Spray")
            }
            assertEquals(none, drawings.read(name))
        }

    @Test
    fun `a name it never gave is refused, so nothing is written outside its directory`() =
        scope.runTest {
            assertEquals(Outcome.Failure(DomainError.FileUnavailable), drawings.keep("../escape", strokes))

            assertFalse(root.resolve("escape").exists())
        }

    @Test
    fun `discarding deletes the drawing`() =
        scope.runTest {
            val name = PhotoDrawingRepository.newName()
            drawings.keep(name, strokes)

            drawings.discard(name)
            testScheduler.advanceUntilIdle()

            assertTrue(directory.list().isNullOrEmpty())
        }

    @Test
    fun `a write that fails leaves no temporary file, and discarding deletes one left`() =
        scope.runTest {
            val name = PhotoDrawingRepository.newName()
            // A folder where the drawing goes, with a file in it, cannot be replaced.
            directory.resolve(name).mkdirs()
            directory.resolve(name).resolve("in the way").writeText("")

            assertEquals(Outcome.Failure(DomainError.FileUnavailable), drawings.keep(name, strokes))
            assertFalse(directory.resolve("$name.tmp").exists())

            val other = PhotoDrawingRepository.newName()
            directory.resolve("$other.tmp").writeText("half")
            drawings.discard(other)
            testScheduler.advanceUntilIdle()
            assertFalse(directory.resolve("$other.tmp").exists())
        }

    private companion object {
        const val RED = 0xFFE53935.toInt()
        const val YELLOW = 0xFFFDD835.toInt()
    }
}
