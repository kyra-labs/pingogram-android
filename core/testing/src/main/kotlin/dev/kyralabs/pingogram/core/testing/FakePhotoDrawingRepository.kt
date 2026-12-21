package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * A [PhotoDrawingRepository] in memory: the drawings it [kept] by name, as a file would hold them, and what was
 * [discarded]. [failing] makes keeping and reading fail as a full or unreadable disk does; [beforeRead] runs before a
 * read answers, to hold it. [beforeKeep] holds a write, which, as a file's, goes on when its caller is cancelled;
 * [mostWriters] is the most that were writing at once.
 */
class FakePhotoDrawingRepository : PhotoDrawingRepository {
    val kept = mutableMapOf<String, List<PhotoStroke>>()
    val discarded = mutableListOf<String>()
    var failing = false
    var beforeRead: suspend () -> Unit = {}
    var beforeKeep: suspend () -> Unit = {}
    var mostWriters = 0
        private set
    private var writers = 0

    override suspend fun keep(
        name: String,
        strokes: List<PhotoStroke>,
    ): Outcome<Unit> {
        writers++
        mostWriters = maxOf(mostWriters, writers)
        val written =
            try {
                withContext(NonCancellable) {
                    beforeKeep()
                    if (!failing) {
                        kept.keys.retainAll { it == name }
                        kept[name] = strokes.toList()
                    }
                    !failing
                }
            } finally {
                writers--
            }
        currentCoroutineContext().ensureActive()
        return if (written) Outcome.Success(Unit) else Outcome.Failure(DomainError.FileUnavailable)
    }

    override suspend fun read(name: String): Outcome<List<PhotoStroke>> {
        beforeRead()
        return kept[name]?.takeUnless { failing }?.let { Outcome.Success(it) }
            ?: Outcome.Failure(DomainError.FileUnavailable)
    }

    override fun discard(name: String) {
        discarded += name
        kept.remove(name)
    }
}
