package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * [make] on [io], for what writes a new file that only its result names. `withContext` throws a finished result away
 * when its caller is cancelled before it arrives, as when the user leaves a chat while a picked photo is prepared:
 * nothing would know the file any more, so what was made goes to [delete], on [io], before the cancellation goes on.
 * A result that arrived is the caller's, and never deleted here.
 */
internal suspend fun <T> withNewFile(
    io: CoroutineDispatcher,
    delete: (T) -> Unit,
    make: suspend () -> Outcome<T>,
): Outcome<T> {
    var made: Outcome<T>? = null
    try {
        return withContext(io) { make().also { made = it } }
    } catch (cancelled: CancellationException) {
        made?.getOrNull()?.let { lost -> withContext(NonCancellable + io) { delete(lost) } }
        throw cancelled
    }
}
