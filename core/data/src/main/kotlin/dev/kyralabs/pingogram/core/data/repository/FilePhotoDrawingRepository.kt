package dev.kyralabs.pingogram.core.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PhotoDrawingRepository] in `noBackupFilesDir/photo_drawings`, a file a drawing, on [io]: a version, the number of
 * strokes, then each stroke's tool, colour, width and points. A file is replaced in one step, so a process death never
 * leaves half of one; one in another version, or damaged, reads as none. Discarding runs in the app's [scope].
 */
@Singleton
class FilePhotoDrawingRepository internal constructor(
    private val directory: () -> File,
    private val io: CoroutineDispatcher,
    private val scope: CoroutineScope,
) : PhotoDrawingRepository {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @Dispatcher(IO) io: CoroutineDispatcher,
        @ApplicationScope scope: CoroutineScope,
    ) : this({ context.noBackupFilesDir.resolve(DIRECTORY) }, io, scope)

    override suspend fun keep(
        name: String,
        strokes: List<PhotoStroke>,
    ): Outcome<Unit> =
        withContext(io) {
            val file = fileOf(name)
            try {
                file ?: throw IOException("Not a drawing's name")
                file.parentFile?.mkdirs()
                val temporary = File(file.path + TEMPORARY)
                DataOutputStream(BufferedOutputStream(temporary.outputStream())).use { write(it, strokes) }
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
                file.parentFile?.listFiles { other -> other.name != name }?.forEach(File::delete)
                Outcome.Success(Unit)
            } catch (ignored: IOException) {
                Outcome.Failure(DomainError.FileUnavailable)
            }
        }

    override suspend fun read(name: String): Outcome<List<PhotoStroke>> =
        withContext(io) {
            val file = fileOf(name)?.takeIf(File::isFile)
            try {
                file ?: throw IOException("No drawing")
                val strokes = DataInputStream(BufferedInputStream(file.inputStream())).use { read(it, file.length()) }
                Outcome.Success(strokes)
            } catch (ignored: IOException) {
                Outcome.Failure(DomainError.FileUnavailable)
            } catch (ignored: IllegalArgumentException) {
                Outcome.Failure(DomainError.FileUnavailable)
            }
        }

    override fun discard(name: String) {
        scope.launch(io) { fileOf(name)?.delete() }
    }

    /** The file [name] names; null for a name that is not one [PhotoDrawingRepository.newName] gives. */
    private fun fileOf(name: String): File? = name.takeIf { NAME.matches(it) }?.let { File(directory(), it) }

    private fun write(
        output: DataOutputStream,
        strokes: List<PhotoStroke>,
    ) {
        output.writeInt(VERSION)
        output.writeInt(strokes.size)
        strokes.forEach { stroke ->
            output.writeUTF(stroke.tool.name)
            output.writeInt(stroke.color)
            output.writeFloat(stroke.width)
            output.writeInt(stroke.points.size)
            stroke.points.forEach(output::writeFloat)
        }
    }

    /** The strokes in [input], [length] bytes long; throws for another version or anything damaged. */
    private fun read(
        input: DataInputStream,
        length: Long,
    ): List<PhotoStroke> {
        require(input.readInt() == VERSION) { "Another version" }
        val count = input.readInt()
        require(count in 0..length / Float.SIZE_BYTES) { "Not a stroke count" }
        return List(count) {
            val tool = StrokeTool.valueOf(input.readUTF())
            val color = input.readInt()
            val width = input.readFloat()
            val size = input.readInt()
            require(size in 0..length / Float.SIZE_BYTES) { "Not a point count" }
            PhotoStroke(tool, color, width, FloatArray(size) { input.readFloat() })
        }
    }

    private companion object {
        const val DIRECTORY = "photo_drawings"
        const val TEMPORARY = ".tmp"
        const val VERSION = 1
        val NAME = Regex("[A-Za-z0-9-]{1,64}")
    }
}
