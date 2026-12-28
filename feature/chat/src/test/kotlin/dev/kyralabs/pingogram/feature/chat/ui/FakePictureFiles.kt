package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.repository.PictureFiles
import kotlinx.coroutines.CompletableDeferred

/** Answers [readable] for every file, once [gate] is completed if one is set; [reads] are the paths asked for. */
internal class FakePictureFiles : PictureFiles {
    val reads = mutableListOf<String>()
    var readable = true
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun isPicture(path: String): Boolean {
        reads += path
        gate?.await()
        return readable
    }
}
