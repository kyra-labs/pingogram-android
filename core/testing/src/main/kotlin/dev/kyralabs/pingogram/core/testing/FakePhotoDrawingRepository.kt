package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.repository.PhotoDrawingRepository

/**
 * A [PhotoDrawingRepository] in memory: the drawings it [kept] by name, as a file would hold them, and what was
 * [discarded]. [failing] makes keeping and reading fail as a full or unreadable disk does; [beforeRead] runs before a
 * read answers, to hold it.
 */
class FakePhotoDrawingRepository : PhotoDrawingRepository {
    val kept = mutableMapOf<String, List<PhotoStroke>>()
    val discarded = mutableListOf<String>()
    var failing = false
    var beforeRead: suspend () -> Unit = {}

    override suspend fun keep(
        name: String,
        strokes: List<PhotoStroke>,
    ): Outcome<Unit> {
        if (failing) return Outcome.Failure(DomainError.FileUnavailable)
        kept.keys.retainAll { it == name }
        kept[name] = strokes.toList()
        return Outcome.Success(Unit)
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
