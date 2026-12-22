package dev.kyralabs.pingogram.core.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.attachment.readStrokes
import dev.kyralabs.pingogram.core.data.attachment.writeStrokes
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * [PhotoDrawingRepository] in `noBackupFilesDir/photo_drawings`, a file a drawing, on [io]: a version, then the
 * strokes ([writeStrokes]). A file is replaced in one step, so a process death never leaves half of one; one in
 * another version, or damaged, reads as none. Discarding runs in the app's [scope]. Writes and deletions take turns,
 * so a deletion waits for the write under way and none is left behind, its temporary file included.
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

    /** Held while a file is written or deleted. */
    private val turn = Mutex()

    override suspend fun keep(
        name: String,
        strokes: List<PhotoStroke>,
    ): Outcome<Unit> {
        val file = fileOf(name) ?: return Outcome.Failure(DomainError.FileUnavailable)
        val temporary = temporaryOf(file)
        return withContext(io) {
            turn.withLock {
                // A write cancelled while it waited (its editor closed) must not follow the deletion.
                ensureActive()
                try {
                    file.parentFile?.mkdirs()
                    DataOutputStream(BufferedOutputStream(temporary.outputStream())).use {
                        it.writeInt(VERSION)
                        it.writeStrokes(strokes)
                    }
                    Files.move(
                        temporary.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                    file.parentFile?.listFiles { other -> other.name != name }?.forEach(File::delete)
                    Outcome.Success(Unit)
                } catch (ignored: IOException) {
                    temporary.delete()
                    Outcome.Failure(DomainError.FileUnavailable)
                }
            }
        }
    }

    override suspend fun read(name: String): Outcome<List<PhotoStroke>> =
        withContext(io) {
            val file = fileOf(name)?.takeIf(File::isFile)
            try {
                file ?: throw IOException("No drawing")
                DataInputStream(BufferedInputStream(file.inputStream())).use {
                    require(it.readInt() == VERSION) { "Another version" }
                    Outcome.Success(it.readStrokes(file.length()))
                }
            } catch (ignored: IOException) {
                Outcome.Failure(DomainError.FileUnavailable)
            } catch (ignored: IllegalArgumentException) {
                Outcome.Failure(DomainError.FileUnavailable)
            }
        }

    override fun discard(name: String) {
        val file = fileOf(name) ?: return
        scope.launch(io) {
            turn.withLock {
                temporaryOf(file).delete()
                file.delete()
            }
        }
    }

    /** The file [name] names; null for a name that is not one [PhotoDrawingRepository.newName] gives. */
    private fun fileOf(name: String): File? = name.takeIf { NAME.matches(it) }?.let { File(directory(), it) }

    /** Where [file] is written before it replaces the one there. */
    private fun temporaryOf(file: File) = File(file.path + TEMPORARY)

    private companion object {
        const val DIRECTORY = "photo_drawings"
        const val TEMPORARY = ".tmp"
        const val VERSION = 1
        val NAME = Regex("[A-Za-z0-9-]{1,64}")
    }
}
